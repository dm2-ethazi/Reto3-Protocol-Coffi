package com.protocolcoffi.anuario.data

import android.content.Context
import com.protocolcoffi.anuario.BuildConfig
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URI
import java.util.Locale

/**
 * Ajustes de conexión del cliente Android.
 *
 * La URL y el token llegan en Ajustes o desde `local.properties` en tiempo de compilación
 * (nunca escritos en el repositorio). El token se persiste **cifrado** con [TokenVault]; si
 * el Keystore no está disponible se guarda en claro como último recurso para no dejar la app
 * sin sesión, y la pantalla de Ajustes lo indica.
 */
class SettingsStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("anuario_settings", Context.MODE_PRIVATE)

    var apiUrl: String
        get() = prefs.getString(KEY_API_URL, null) ?: BuildConfig.DEFAULT_API_URL
        set(value) {
            prefs.edit().putString(KEY_API_URL, normalizeBaseUrl(value)).apply()
        }

    var token: String
        get() {
            prefs.getString(KEY_TOKEN, null)?.let { envelope ->
                TokenVault.decrypt(envelope)?.let { return it }
            }
            // Migración desde la versión anterior, que guardaba el token en claro.
            prefs.getString(KEY_TOKEN_LEGACY, null)?.let { legacy ->
                val clean = legacy.trim()
                token = clean
                return clean
            }
            return BuildConfig.DEFAULT_API_TOKEN
        }
        set(value) {
            val clean = value.trim()
            val envelope = TokenVault.encrypt(clean)
            prefs.edit().apply {
                if (envelope != null) {
                    putString(KEY_TOKEN, envelope)
                    remove(KEY_TOKEN_LEGACY)
                } else if (clean.isEmpty()) {
                    remove(KEY_TOKEN)
                    putString(KEY_TOKEN_LEGACY, "")
                } else {
                    remove(KEY_TOKEN)
                    // Keystore caído: se conserva la sesión aunque sea sin cifrar.
                    putString(KEY_TOKEN_LEGACY, clean)
                }
            }.apply()
            ApiHttp.token = clean
        }

    /** `true` si el token está guardado cifrado con una clave no exportable del Keystore. */
    val isTokenEncrypted: Boolean
        get() = prefs.getString(KEY_TOKEN, null)?.let(TokenVault::decrypt) != null

    var language: String
        get() = prefs.getString(KEY_LANGUAGE, defaultLanguage()) ?: defaultLanguage()
        set(value) {
            prefs.edit().putString(KEY_LANGUAGE, value).apply()
        }

    fun loadIntoSession() {
        ApiHttp.token = token
    }

    companion object {
        /** Despliegue real del reto; se puede sobreescribir en Ajustes o en local.properties. */
        const val DEFAULT_API_URL = "https://coffi-relay.coffi-anuario.workers.dev/api/v1"

        private const val KEY_API_URL = "api_url"
        private const val KEY_TOKEN = "token_cifrado"
        private const val KEY_TOKEN_LEGACY = "token"
        private const val KEY_LANGUAGE = "language"

        /**
         * Acepta "https://host/api/v1", "host:8000" y le añade esquema y ruta si faltan.
         *
         * El esquema por defecto es HTTPS; para direcciones de red local (Docker Compose en
         * el PC, emulador, `localhost`) se usa HTTP, que es lo que expone ese backend.
         */
        fun normalizeBaseUrl(raw: String): String {
            var value = raw.trim()
            if (value.isEmpty()) return DEFAULT_API_URL
            if (!value.contains("://")) {
                val host = value.substringBefore('/').substringBefore(':')
                value = if (isLocalHost(host)) "http://$value" else "https://$value"
            }
            value = value.trimEnd('/')
            return if (value.endsWith("/api/v1")) value else "$value/api/v1"
        }

        fun isValidBaseUrl(raw: String): Boolean {
            val value = raw.trim()
            if (value.isEmpty() || value.any(Char::isWhitespace)) return false
            val normalized = normalizeBaseUrl(value)
            val uri = runCatching { URI(normalized) }.getOrNull() ?: return false
            if (uri.rawAuthority.isNullOrEmpty() || uri.rawAuthority.endsWith(':') || uri.rawUserInfo != null ||
                uri.rawQuery != null || uri.rawFragment != null
            ) return false
            val url = normalized.toHttpUrlOrNull() ?: return false
            return url.host.isNotBlank() && (url.scheme == "http" || url.scheme == "https")
        }

        /** GET /health vive fuera de /api/v1 (contrato §3). */
        fun healthUrl(baseUrl: String): String {
            val normalized = normalizeBaseUrl(baseUrl)
            val root = normalized.removeSuffix("/api/v1")
            return root.trimEnd('/') + "/health"
        }

        /** Hosts de red local o de desarrollo que no sirven TLS. */
        private fun isLocalHost(host: String): Boolean {
            val h = host.lowercase()
            if (h == "localhost" || h == "127.0.0.1" || h.endsWith(".local")) return true
            if (h.startsWith("10.") || h.startsWith("192.168.")) return true
            if (h.startsWith("172.")) {
                val second = h.removePrefix("172.").substringBefore('.').toIntOrNull() ?: return false
                return second in 16..31
            }
            return false
        }

        private fun defaultLanguage(): String {
            val tag = Locale.getDefault().language.lowercase()
            return if (tag == "en") "en" else "es"
        }
    }
}
