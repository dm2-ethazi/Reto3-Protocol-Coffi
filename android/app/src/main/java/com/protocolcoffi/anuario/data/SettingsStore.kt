package com.protocolcoffi.anuario.data

import android.content.Context
import android.content.SharedPreferences
import com.protocolcoffi.anuario.BuildConfig
import com.protocolcoffi.anuario.ui.i18n.AppLanguages
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.net.URI
import java.util.Locale

/**
 * Almacén de sesión cifrada e idioma de interfaz.
 *
 * La dirección del servidor se fija al compilar mediante la propiedad de Gradle `anuario.api.url`
 * y no se guarda ni se edita en el dispositivo. La sesión activa se cifra siempre con
 * [TokenVault] (Android Keystore) y nunca se persiste en claro; las credenciales heredadas se
 * eliminan al arrancar.
 */
class SettingsStore internal constructor(
    private val prefs: SharedPreferences,
    private val compiledApiUrl: String,
    private val encryptor: (String, String) -> String?,
    private val decryptor: (String, String) -> String?,
    private val legacyKeyCleaner: () -> Unit
) {
    /** Crea el almacén con las preferencias privadas de la app y [TokenVault]. */
    constructor(context: Context) : this(
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
        compiledApiUrl = BuildConfig.API_URL,
        encryptor = TokenVault::encrypt,
        decryptor = TokenVault::decrypt,
        legacyKeyCleaner = TokenVault::deleteLegacyKeys
    )

    /** Dirección base compilada de `/api/v1`, validada frente a la política de transporte. */
    val apiUrl: String
        get() = normalizeBaseUrl(compiledApiUrl.takeIf(::isValidBaseUrl) ?: DEFAULT_API_URL)

    /** Estado resultante de cargar, guardar o cerrar la sesión activa. */
    data class SessionStatus(
        val isAuthenticated: Boolean,
        val encrypted: Boolean,
        val account: String? = null,
        val role: String? = null,
        val expiresAt: String? = null
    ) {
        override fun toString(): String =
            "SessionStatus(isAuthenticated=$isAuthenticated, encrypted=$encrypted, account=$account)"
    }

    /** Idioma seleccionado para la interfaz (etiqueta BCP-47 soportada por [AppLanguages]). */
    var language: String
        get() = AppLanguages.normalize(prefs.getString(KEY_LANGUAGE, null) ?: defaultLanguage())
        set(value) {
            prefs.edit().putString(KEY_LANGUAGE, AppLanguages.normalize(value)).apply()
        }

    /** Elimina cualquier credencial o dirección guardada por versiones anteriores. */
    fun purgeLegacyCredentials() = synchronized(credentialLock) {
        val hasLegacy = LEGACY_KEYS.any(prefs::contains)
        if (hasLegacy) {
            val editor = prefs.edit()
            LEGACY_KEYS.forEach(editor::remove)
            editor.apply()
        }
        legacyKeyCleaner()
    }

    /**
     * Cifra la sesión devuelta por `POST /auth/token` con Keystore y la activa en memoria.
     *
     * Nunca guarda la contraseña ni escribe el token en claro en disco.
     */
    fun saveSession(session: AuthSession): SessionStatus = synchronized(credentialLock) {
        purgeLegacyCredentials()
        val url = apiUrl
        val origin = checkNotNull(credentialOrigin(url))
        val cleanToken = sanitizeToken(session.token)
        require(cleanToken.isNotEmpty()) { "Token de sesión inválido" }
        val cleanAccount = session.cliente.trim()
        require(cleanAccount.isNotEmpty()) { "Cuenta vacía" }

        val payload = JSONObject()
            .put("token", cleanToken)
            .put("cliente", cleanAccount)
            .apply {
                session.rol?.takeIf { it.isNotBlank() }?.let { put("rol", it.trim()) }
                session.caducaEn?.takeIf { it.isNotBlank() }?.let { put("caduca_en", it.trim()) }
            }
            .toString()

        val envelope = encryptor(payload, origin)
        val editor = prefs.edit()
        if (envelope != null) {
            editor.putString(KEY_SESSION_CIPHER, envelope)
                .putString(KEY_SESSION_ORIGIN, origin)
            memoryFallback = null
        } else {
            // Nunca se escribe el token en claro: si el Keystore falla, solo vive en memoria.
            editor.remove(KEY_SESSION_CIPHER).remove(KEY_SESSION_ORIGIN)
            memoryFallback = MemorySession(
                origin = origin,
                token = cleanToken,
                account = cleanAccount,
                role = session.rol?.takeIf { it.isNotBlank() }?.trim(),
                expiresAt = session.caducaEn?.takeIf { it.isNotBlank() }?.trim()
            )
        }
        editor.apply()

        activate(
            url = url,
            token = cleanToken,
            encrypted = envelope != null,
            account = cleanAccount,
            role = session.rol?.takeIf { it.isNotBlank() }?.trim(),
            expiresAt = session.caducaEn?.takeIf { it.isNotBlank() }?.trim()
        )
    }

    /**
     * Borra credenciales heredadas y carga en memoria la sesión cifrada del origen compilado.
     */
    fun loadIntoSession(): SessionStatus = synchronized(credentialLock) {
        purgeLegacyCredentials()
        val url = apiUrl
        val origin = checkNotNull(credentialOrigin(url))

        memoryFallback?.takeIf { it.origin == origin }?.let { cached ->
            return@synchronized activate(
                url = url,
                token = cached.token,
                encrypted = false,
                account = cached.account,
                role = cached.role,
                expiresAt = cached.expiresAt
            )
        }

        val storedOrigin = prefs.getString(KEY_SESSION_ORIGIN, null)
        val envelope = prefs.getString(KEY_SESSION_CIPHER, null)
        if (envelope == null || storedOrigin != origin) {
            if (envelope != null || storedOrigin != null) {
                prefs.edit().remove(KEY_SESSION_CIPHER).remove(KEY_SESSION_ORIGIN).apply()
            }
            return@synchronized activate(url, "", encrypted = false)
        }

        val decrypted = decryptor(envelope, origin)
        val parsed = decrypted?.let { raw -> runCatching { JSONObject(raw) }.getOrNull() }
        val activeToken = parsed?.text("token")?.let(::sanitizeToken).orEmpty()
        val account = parsed?.text("cliente")
        if (activeToken.isEmpty() || account.isNullOrBlank()) {
            prefs.edit().remove(KEY_SESSION_CIPHER).remove(KEY_SESSION_ORIGIN).apply()
            return@synchronized activate(url, "", encrypted = false)
        }

        activate(
            url = url,
            token = activeToken,
            encrypted = true,
            account = account,
            role = parsed.text("rol"),
            expiresAt = parsed.text("caduca_en")
        )
    }

    /** Borra la sesión persistida y desactiva la credencial en memoria. */
    fun clearSession(): SessionStatus = synchronized(credentialLock) {
        memoryFallback = null
        val editor = prefs.edit()
            .remove(KEY_SESSION_CIPHER)
            .remove(KEY_SESSION_ORIGIN)
        LEGACY_KEYS.forEach(editor::remove)
        editor.apply()
        activate(apiUrl, "", encrypted = false)
    }

    /** Configura el cliente con la sesión y devuelve su estado. */
    private fun activate(
        url: String,
        token: String,
        encrypted: Boolean,
        account: String? = null,
        role: String? = null,
        expiresAt: String? = null
    ): SessionStatus {
        ApiHttp.configureSession(url, token)
        MediaUrls.baseUrl = url
        return SessionStatus(
            isAuthenticated = token.isNotEmpty() && !account.isNullOrBlank(),
            encrypted = encrypted && token.isNotEmpty(),
            account = account.takeIf { token.isNotEmpty() },
            role = role.takeIf { token.isNotEmpty() },
            expiresAt = expiresAt.takeIf { token.isNotEmpty() }
        )
    }

    companion object {
        /** Relevo por defecto cuando no se pasa `anuario.api.url` al compilar. */
        const val DEFAULT_API_URL = "https://coffi-relay.coffi-anuario.workers.dev/api/v1"

        /** Longitud máxima aceptada para la URL base. */
        const val MAX_URL_LENGTH = 256

        /** Longitud máxima aceptada para un token Bearer de sesión. */
        const val MAX_TOKEN_LENGTH = 256

        private const val PREFS_NAME = "anuario_settings"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_SESSION_CIPHER = "session_cifrada"
        private const val KEY_SESSION_ORIGIN = "session_origin"

        // Claves heredadas del antiguo flujo de token fijo y dirección editable.
        private val LEGACY_KEYS = listOf(
            "api_url",
            "token",
            "token_cifrado",
            "token_origin",
            "token_provisioned"
        )

        private val credentialLock = Any()

        /** Copia en memoria de la sesión; su texto nunca muestra el token. */
        private data class MemorySession(
            val origin: String,
            val token: String,
            val account: String,
            val role: String?,
            val expiresAt: String?
        ) {
            override fun toString() = "MemorySession"
        }

        private var memoryFallback: MemorySession? = null

        /** Vacía los valores en memoria entre pruebas. */
        internal fun resetMemoryFallbackForTest() = synchronized(credentialLock) {
            memoryFallback = null
        }

        /** Valida que el token contenga solo caracteres ASCII imprimibles sin espacios ni controles. */
        internal fun sanitizeToken(raw: String): String =
            raw.trim().takeIf { candidate ->
                candidate.length in 1..MAX_TOKEN_LENGTH && candidate.all { it.code in 0x21..0x7E }
            }.orEmpty()

        /** Extrae el origen (esquema, host y puerto efectivo) de una URL base válida. */
        internal fun credentialOrigin(raw: String): String? =
            raw.takeIf(::isValidBaseUrl)?.let(::normalizeBaseUrl)?.toHttpUrlOrNull()?.let(::credentialOrigin)

        /** Extrae el origen canónico de una [HttpUrl] sin ruta ni credenciales embebidas. */
        internal fun credentialOrigin(url: HttpUrl): String =
            url.newBuilder().username("").password("").encodedPath("/").query(null).fragment(null)
                .build().toString()

        /**
         * Normaliza una dirección base añadiendo esquema y sufijo `/api/v1` si faltan.
         *
         * El esquema por defecto es HTTPS; solo se aplica HTTP a hosts locales de pruebas.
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

        /**
         * Comprueba si [raw] es una URL base válida.
         *
         * En compilaciones `release` solo se permite HTTPS; en `debug` se admite HTTP únicamente
         * para `localhost`, `127.0.0.1` y `10.0.2.2`.
         */
        fun isValidBaseUrl(raw: String, allowDebugCleartext: Boolean = BuildConfig.DEBUG): Boolean {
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
                "http" -> allowDebugCleartext && url.host in setOf("localhost", "127.0.0.1", "10.0.2.2")
                else -> false
            }
        }

        /** Construye `GET /health` en la raíz del backend (fuera de `/api/v1`). */
        fun healthUrl(baseUrl: String): String {
            val normalized = normalizeBaseUrl(baseUrl)
            val root = normalized.removeSuffix("/api/v1")
            return root.trimEnd('/') + "/health"
        }

        /** Indica si un host sin esquema corresponde a una dirección local. */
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

        /** Extrae el host de una dirección sin esquema, también si es IPv6. */
        private fun extractHostCandidate(rawNoScheme: String): String {
            val authority = rawNoScheme.substringBefore('/')
            return if (authority.startsWith("[")) {
                authority.substringBefore(']') + "]"
            } else {
                authority.substringBefore(':')
            }
        }

        /** Idioma del sistema si está disponible; si no, el predeterminado. */
        private fun defaultLanguage(): String = AppLanguages.systemDefault()
    }
}
