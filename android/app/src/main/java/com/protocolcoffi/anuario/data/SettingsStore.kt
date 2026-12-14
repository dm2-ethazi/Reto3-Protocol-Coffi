package com.protocolcoffi.anuario.data

import android.content.Context
import com.protocolcoffi.anuario.BuildConfig
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URI
import java.util.Locale

/**
 * Ajustes de conexión y credencial protegida del cliente Android.
 *
 * El token nunca se escribe en claro en disco ni en preferencias: se sella automáticamente en
 * Android Keystore ([TokenVault]) al primer arranque o al guardar una nueva clave, y cualquier
 * entrada heredada en claro (`KEY_TOKEN_LEGACY`) se migra y elimina de inmediato.
 */
class SettingsStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("anuario_settings", Context.MODE_PRIVATE)

    @Volatile
    private var memoryFallbackToken: String = ""

    var apiUrl: String
        get() = prefs.getString(KEY_API_URL, null)
            ?.takeIf(::isValidBaseUrl)
            ?.let(::normalizeBaseUrl)
            ?: normalizeBaseUrl(BuildConfig.DEFAULT_API_URL)
        set(value) {
            val normalized = normalizeBaseUrl(value)
            prefs.edit().putString(KEY_API_URL, normalized).apply()
            MediaUrls.baseUrl = normalized
            ApiHttp.setAuthorizedBaseUrl(normalized)
        }

    /**
     * Recupera el token de acceso activo y garantiza que esté sellado en Android Keystore.
     * Nunca se expone en el estado de la UI ni se guarda en texto plano en preferencias.
     */
    var token: String
        get() {
            // 1. Sobre cifrado vigente en Android Keystore.
            prefs.getString(KEY_TOKEN, null)?.let { envelope ->
                val decrypted = TokenVault.decrypt(envelope)
                if (decrypted != null) {
                    if (TokenVault.needsUpgrade(envelope)) {
                        sealIntoVault(decrypted)
                    }
                    purgeLegacyPlaintext()
                    return decrypted
                }
            }

            // 2. Migración desde una instalación antigua en claro: cifrar y borrar en claro.
            prefs.getString(KEY_TOKEN_LEGACY, null)?.let { legacy ->
                val clean = sanitizeToken(legacy)
                purgeLegacyPlaintext()
                if (clean.isNotEmpty()) {
                    sealIntoVault(clean)
                    return clean
                }
            }

            // 3. Provisión inicial sellada desde BootstrapVault al primer arranque.
            val provisioned = sanitizeToken(BootstrapVault.unseal(appContext.packageName))
            if (provisioned.isNotEmpty()) {
                sealIntoVault(provisioned)
                return provisioned
            }

            return memoryFallbackToken
        }
        set(value) {
            val clean = sanitizeToken(value)
            purgeLegacyPlaintext()
            if (clean.isEmpty()) {
                memoryFallbackToken = ""
                prefs.edit().remove(KEY_TOKEN).apply()
            } else {
                sealIntoVault(clean)
            }
            ApiHttp.configureSession(apiUrl, clean)
        }

    /** `true` si hay una clave de acceso configurada y disponible para la sesión. */
    val hasToken: Boolean
        get() = token.isNotEmpty()

    /** `true` si el token está persistido cifrado con una clave no exportable del Keystore. */
    val isTokenEncrypted: Boolean
        get() {
            // Asegura la migración/sellado inicial antes de consultar el estado.
            val active = token
            if (active.isEmpty()) return false
            return prefs.getString(KEY_TOKEN, null)?.let(TokenVault::decrypt) != null
        }

    var language: String
        get() = prefs.getString(KEY_LANGUAGE, defaultLanguage()) ?: defaultLanguage()
        set(value) {
            val normalized = if (value == "en") "en" else "es"
            prefs.edit().putString(KEY_LANGUAGE, normalized).apply()
        }

    /** Carga URL autorizada y token sellado antes de que se componga la primera pantalla. */
    fun loadIntoSession() {
        val url = apiUrl
        val activeToken = token
        MediaUrls.baseUrl = url
        ApiHttp.configureSession(url, activeToken)
    }

    private fun sealIntoVault(cleanToken: String) {
        val envelope = TokenVault.encrypt(cleanToken)
        if (envelope != null) {
            memoryFallbackToken = ""
            prefs.edit()
                .putString(KEY_TOKEN, envelope)
                .remove(KEY_TOKEN_LEGACY)
                .apply()
        } else {
            // Política estricta: nunca escribir el token en claro en disco.
            memoryFallbackToken = cleanToken
            prefs.edit()
                .remove(KEY_TOKEN)
                .remove(KEY_TOKEN_LEGACY)
                .apply()
        }
    }

    private fun purgeLegacyPlaintext() {
        if (prefs.contains(KEY_TOKEN_LEGACY)) {
            prefs.edit().remove(KEY_TOKEN_LEGACY).apply()
        }
    }

    companion object {
        /** Despliegue real del reto; se puede sobreescribir en Ajustes o en local.properties. */
        const val DEFAULT_API_URL = "https://coffi-relay.coffi-anuario.workers.dev/api/v1"
        const val MAX_URL_LENGTH = 256
        const val MAX_TOKEN_LENGTH = 256

        private const val KEY_API_URL = "api_url"
        private const val KEY_TOKEN = "token_cifrado"
        private const val KEY_TOKEN_LEGACY = "token"
        private const val KEY_LANGUAGE = "language"

        internal fun sanitizeToken(raw: String): String =
            raw.trim()
                .filter { ch -> ch.code in 0x21..0x7E }
                .take(MAX_TOKEN_LENGTH)

        /**
         * Acepta "https://host/api/v1", "host:8000" y le añade esquema y ruta si faltan.
         *
         * El esquema por defecto es HTTPS; solo se permite HTTP en hosts locales de desarrollo.
         */
        fun normalizeBaseUrl(raw: String): String {
            var value = raw.trim()
            if (value.isEmpty()) return DEFAULT_API_URL
            if (!value.contains("://")) {
                val host = extractHostCandidate(value)
                value = if (isLocalHost(host)) "http://$value" else "https://$value"
            }
            value = value.trimEnd('/')
            return if (value.endsWith("/api/v1")) value else "$value/api/v1"
        }

        fun isValidBaseUrl(raw: String): Boolean {
            val value = raw.trim()
            if (value.isEmpty() || value.length > MAX_URL_LENGTH ||
                value.any { it.isWhitespace() || it.isISOControl() }
            ) return false
            val normalized = normalizeBaseUrl(value)
            val uri = runCatching { URI(normalized) }.getOrNull() ?: return false
            if (uri.rawAuthority.isNullOrEmpty() || uri.rawAuthority.endsWith(':') ||
                uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null
            ) return false
            val url = normalized.toHttpUrlOrNull() ?: return false
            if (url.host.isBlank()) return false
            return when (url.scheme) {
                "https" -> true
                "http" -> isLocalHost(url.host)
                else -> false
            }
        }

        /** GET /health vive fuera de /api/v1 (contrato §3). */
        fun healthUrl(baseUrl: String): String {
            val normalized = normalizeBaseUrl(baseUrl)
            val root = normalized.removeSuffix("/api/v1")
            return root.trimEnd('/') + "/health"
        }

        /** Hosts de red local o de desarrollo que no sirven TLS. */
        internal fun isLocalHost(host: String): Boolean {
            val h = host.lowercase(Locale.ROOT).trim('[', ']')
            if (h == "localhost" || h == "127.0.0.1" || h == "::1" || h.endsWith(".local")) return true
            if (h.startsWith("10.") || h.startsWith("192.168.")) return true
            if (h.startsWith("172.")) {
                val second = h.removePrefix("172.").substringBefore('.').toIntOrNull() ?: return false
                return second in 16..31
            }
            return false
        }

        private fun extractHostCandidate(rawNoScheme: String): String {
            val authority = rawNoScheme.substringBefore('/')
            return if (authority.startsWith("[")) {
                authority.substringBefore(']') + "]"
            } else {
                authority.substringBefore(':')
            }
        }

        private fun defaultLanguage(): String {
            val tag = Locale.getDefault().language.lowercase(Locale.ROOT)
            return if (tag == "en") "en" else "es"
        }
    }
}
