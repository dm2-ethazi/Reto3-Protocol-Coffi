package com.protocolcoffi.anuario.data

import android.content.Context
import com.protocolcoffi.anuario.BuildConfig
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URI
import java.util.Locale

/** Credencial de un único origen y ajustes de conexión. El texto plano solo vive en memoria. */
class SettingsStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("anuario_settings", Context.MODE_PRIVATE)

    val apiUrl: String
        get() = prefs.getString(KEY_API_URL, null)
            ?.takeIf(::isValidBaseUrl)
            ?.let(::normalizeBaseUrl)
            ?: normalizeBaseUrl(BuildConfig.DEFAULT_API_URL.takeIf(::isValidBaseUrl) ?: DEFAULT_API_URL)

    data class SessionStatus(val hasToken: Boolean, val encrypted: Boolean)

    var language: String
        get() = prefs.getString(KEY_LANGUAGE, defaultLanguage()) ?: defaultLanguage()
        set(value) {
            prefs.edit().putString(KEY_LANGUAGE, if (value == "en") "en" else "es").apply()
        }

    fun saveConnection(url: String, newToken: String?): SessionStatus = synchronized(credentialLock) {
        require(isValidBaseUrl(url))
        val normalized = normalizeBaseUrl(url)
        val origin = checkNotNull(credentialOrigin(normalized))
        val clean = newToken?.trim()
        require(clean == null || clean.isEmpty() || sanitizeToken(clean) == clean)
        if (clean != null) {
            val envelope = clean.takeIf { it.isNotEmpty() }?.let { TokenVault.encrypt(it, origin) }
            val change = prefs.edit().putString(KEY_API_URL, normalized)
                .putBoolean(KEY_MANAGED, true)
                .remove(KEY_TOKEN_LEGACY)
            if (envelope != null) {
                change.putString(KEY_TOKEN, envelope).putString(KEY_TOKEN_ORIGIN, origin)
            } else {
                change.remove(KEY_TOKEN).remove(KEY_TOKEN_ORIGIN)
            }
            memoryFallback = if (envelope == null && clean.isNotEmpty()) MemoryCredential(origin, clean) else null
            change.apply()
            activate(normalized, clean, encrypted = envelope != null)
        } else {
            // Asociar o retirar un sobre antiguo antes de mutar la URL evita trasladarlo a otro origen.
            loadIntoSession()
            prefs.edit().putString(KEY_API_URL, normalized).apply()
            loadIntoSession()
        }
    }

    /** Migra los estados anteriores sin reenviar una credencial a un origen distinto. */
    fun loadIntoSession(): SessionStatus = synchronized(credentialLock) {
        val url = apiUrl
        val origin = checkNotNull(credentialOrigin(url))
        val officialOrigin = credentialOrigin(DEFAULT_API_URL)
        val storedOrigin = prefs.getString(KEY_TOKEN_ORIGIN, null)
        val envelope = prefs.getString(KEY_TOKEN, null)
        val legacy = prefs.getString(KEY_TOKEN_LEGACY, null)
        if (legacy != null) prefs.edit().remove(KEY_TOKEN_LEGACY).apply()

        memoryFallback?.takeIf { it.origin == origin }?.let {
            return@synchronized activate(url, it.token, encrypted = false)
        }
        if (envelope != null) {
            val plaintext = when {
                storedOrigin == origin -> TokenVault.decrypt(envelope, origin)
                storedOrigin == null && origin == officialOrigin -> TokenVault.decrypt(envelope)
                else -> null
            }
            val active = plaintext?.let(::sanitizeToken).orEmpty()
            return@synchronized when {
                active.isEmpty() -> activate(url, "", encrypted = false)
                storedOrigin == origin -> activate(url, active, encrypted = true)
                else -> migrate(url, origin, active)
            }
        }
        if (legacy != null) {
            val active = sanitizeToken(legacy)
            return@synchronized if (origin == officialOrigin && active.isNotEmpty()) {
                migrate(url, origin, active)
            } else {
                prefs.edit().putBoolean(KEY_MANAGED, true).apply()
                activate(url, "", encrypted = false)
            }
        }
        if (BuildConfig.DEBUG && !prefs.getBoolean(KEY_MANAGED, false) &&
            origin == credentialOrigin(BuildConfig.DEFAULT_API_URL)
        ) {
            val active = sanitizeToken(BootstrapVault.unseal(appContext.packageName))
            if (active.isNotEmpty()) return@synchronized migrate(url, origin, active)
        }
        activate(url, "", encrypted = false)
    }

    private fun migrate(url: String, origin: String, token: String): SessionStatus {
        val sealed = TokenVault.encrypt(token, origin)
        val edit = prefs.edit().putBoolean(KEY_MANAGED, true)
        if (sealed != null) {
            edit.putString(KEY_TOKEN, sealed).putString(KEY_TOKEN_ORIGIN, origin)
            memoryFallback = null
        } else {
            // Conservar un sobre anterior cifrado ante un fallo transitorio del Keystore.
            memoryFallback = MemoryCredential(origin, token)
        }
        edit.apply()
        return activate(url, token, encrypted = sealed != null)
    }

    private fun activate(url: String, token: String, encrypted: Boolean): SessionStatus {
        ApiHttp.configureSession(url, token)
        MediaUrls.baseUrl = url
        return SessionStatus(token.isNotEmpty(), encrypted)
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
        private const val KEY_TOKEN_ORIGIN = "token_origin"
        private const val KEY_MANAGED = "token_provisioned"
        private val credentialLock = Any()
        private data class MemoryCredential(val origin: String, val token: String) {
            override fun toString() = "MemoryCredential"
        }
        private var memoryFallback: MemoryCredential? = null

        internal fun sanitizeToken(raw: String): String =
            raw.trim().takeIf { candidate ->
                candidate.length in 1..MAX_TOKEN_LENGTH && candidate.all { it.code in 0x21..0x7E }
            }.orEmpty()

        internal fun credentialOrigin(raw: String): String? =
            raw.takeIf(::isValidBaseUrl)?.let(::normalizeBaseUrl)?.toHttpUrlOrNull()?.let(::credentialOrigin)

        internal fun credentialOrigin(url: okhttp3.HttpUrl): String =
            url.newBuilder().username("").password("").encodedPath("/").query(null).fragment(null)
                .build().toString()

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
                "http" -> BuildConfig.DEBUG && url.host in setOf("localhost", "127.0.0.1", "10.0.2.2")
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
