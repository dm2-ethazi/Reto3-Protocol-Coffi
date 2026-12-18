package com.protocolcoffi.anuario

import android.content.SharedPreferences
import com.protocolcoffi.anuario.data.ApiHttp
import com.protocolcoffi.anuario.data.AuthSession
import com.protocolcoffi.anuario.data.SettingsStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pruebas unitarias de URL compilada, saneo y almacenamiento cifrado de sesión en [SettingsStore]. */
class SettingsStoreTest {

    @After
    fun tearDown() {
        SettingsStore.resetMemoryFallbackForTest()
        ApiHttp.configureSession("", "")
    }

    @Test
    fun normalizesLocalAndRemoteUrls() {
        val cases = mapOf(
            "  localhost:8000/  " to "http://localhost:8000/api/v1",
            "10.0.2.2:8080" to "http://10.0.2.2:8080/api/v1",
            "192.168.1.10" to "http://192.168.1.10/api/v1",
            "dev.trycloudflare.com" to "https://dev.trycloudflare.com/api/v1",
            "https://coffi-relay.coffi-anuario.workers.dev/api/v1/" to SettingsStore.DEFAULT_API_URL,
            "https://example.com/prefix" to "https://example.com/prefix/api/v1",
            "" to SettingsStore.DEFAULT_API_URL
        )
        cases.forEach { (raw, expected) ->
            assertEquals(expected, SettingsStore.normalizeBaseUrl(raw))
            assertEquals(expected, SettingsStore.normalizeBaseUrl(expected))
        }
    }

    @Test
    fun constructsHealthUrl() {
        assertEquals("http://localhost:8000/health", SettingsStore.healthUrl("localhost:8000/api/v1/"))
        assertEquals("https://example.com/health", SettingsStore.healthUrl("example.com"))
    }

    @Test
    fun validatesBaseUrlsAndBlocksCleartextInRelease() {
        listOf(
            "localhost:8000", "10.0.2.2:8080", " HTTPS://example.org/api/v1 ",
            "https://dev.trycloudflare.com", "https://example.com/prefix"
        ).forEach { assertTrue(it, SettingsStore.isValidBaseUrl(it, allowDebugCleartext = true)) }

        // En release se bloquea todo HTTP sin cifrar, incluso localhost y 10.0.2.2.
        assertFalse(SettingsStore.isValidBaseUrl("http://localhost:8000/api/v1", allowDebugCleartext = false))
        assertFalse(SettingsStore.isValidBaseUrl("http://10.0.2.2:8000/api/v1", allowDebugCleartext = false))
        assertTrue(SettingsStore.isValidBaseUrl("https://coffi-relay.coffi-anuario.workers.dev/api/v1", allowDebugCleartext = false))

        listOf(
            "", "https://", "https:///example.org", "ftp://example.org", "http://:8080",
            "http://example.org/api/v1", "http://10.example.org", "http://attacker.local",
            "http://192.168.1.10:8080", "http://[::1]:8000",
            "https://exa mple.org", "http://example.org/a b", "http://example.org:70000",
            "https://user@example.org", "https://example.org?a=b", "https://example.org/#path",
            "https://example.org/%invalid", "https://example.org/<invalid>",
            "https://" + "a".repeat(300) + ".com"
        ).forEach { assertFalse(it, SettingsStore.isValidBaseUrl(it, allowDebugCleartext = true)) }
    }

    @Test
    fun sanitizesTokensStrippingControlCharactersAndSpaces() {
        assertEquals("", SettingsStore.sanitizeToken("  abc\n123\r\t\u0000  "))
        assertEquals("abc123", SettingsStore.sanitizeToken("  abc123  "))
        assertEquals("", SettingsStore.sanitizeToken("x".repeat(400)))
    }

    @Test
    fun credentialOriginIgnoresPathButKeepsSchemeAndEffectivePort() {
        assertEquals("https://example.org/", SettingsStore.credentialOrigin("https://example.org:443/prefix"))
        assertEquals("https://example.org:8443/", SettingsStore.credentialOrigin("https://example.org:8443"))
        assertEquals(null, SettingsStore.credentialOrigin("http://10.example.org"))
    }

    @Test
    fun purgesLegacyCredentialsOnStartupAndIgnoresOldUrl() {
        val prefs = InMemorySharedPreferences().apply {
            edit()
                .putString("api_url", "https://old.example/api/v1")
                .putString("token", "cfat_legacy_plain")
                .putString("token_cifrado", "v2:legacy_blob")
                .putString("token_origin", "https://old.example/")
                .putBoolean("token_provisioned", true)
                .apply()
        }
        var legacyKeysCleaned = false
        val store = SettingsStore(
            prefs = prefs,
            compiledApiUrl = "https://compiled.example/api/v1",
            encryptor = { plain, origin -> "enc:$origin:${plain.reversed()}" },
            decryptor = { env, origin -> env.removePrefix("enc:$origin:").reversed() },
            legacyKeyCleaner = { legacyKeysCleaned = true }
        )

        val status = store.loadIntoSession()
        assertFalse(status.isAuthenticated)
        assertEquals("https://compiled.example/api/v1", store.apiUrl)
        assertTrue(legacyKeysCleaned)
        assertFalse(prefs.contains("api_url"))
        assertFalse(prefs.contains("token"))
        assertFalse(prefs.contains("token_cifrado"))
        assertFalse(prefs.contains("token_origin"))
        assertFalse(prefs.contains("token_provisioned"))
    }

    @Test
    fun savesAndReloadsEncryptedSessionNeverInPlaintext() {
        val prefs = InMemorySharedPreferences()
        val store = SettingsStore(
            prefs = prefs,
            compiledApiUrl = "https://compiled.example/api/v1",
            encryptor = { plain, origin -> "enc:$origin:${plain.reversed()}" },
            decryptor = { env, origin ->
                val prefix = "enc:$origin:"
                if (env.startsWith(prefix)) env.removePrefix(prefix).reversed() else null
            },
            legacyKeyCleaner = {}
        )

        val saved = store.saveSession(
            AuthSession(
                token = "session_tok_secret_999",
                cliente = "mcgonagall",
                scopes = listOf("read", "write"),
                rol = "admin",
                caducaEn = "2027-01-17T00:00:00Z"
            )
        )
        assertTrue(saved.isAuthenticated)
        assertTrue(saved.encrypted)
        assertEquals("mcgonagall", saved.account)
        assertEquals("admin", saved.role)
        assertEquals("session_tok_secret_999", ApiHttp.token)

        // Ningún valor en SharedPreferences contiene el token en claro.
        prefs.all.values.forEach { value ->
            assertFalse(value.toString().contains("session_tok_secret_999"))
        }

        // Al recargar en un nuevo arranque se recupera cuenta y token descifrado.
        ApiHttp.configureSession("", "")
        val reloaded = store.loadIntoSession()
        assertTrue(reloaded.isAuthenticated)
        assertTrue(reloaded.encrypted)
        assertEquals("mcgonagall", reloaded.account)
        assertEquals("admin", reloaded.role)
        assertEquals("session_tok_secret_999", ApiHttp.token)

        // Al cerrar sesión se borra todo.
        val cleared = store.clearSession()
        assertFalse(cleared.isAuthenticated)
        assertNull(cleared.account)
        assertEquals("", ApiHttp.token)
        assertFalse(prefs.contains("session_cifrada"))
    }

    @Test
    fun keystoreFailureNeverWritesPlaintextTokenToDisk() {
        val prefs = InMemorySharedPreferences()
        val store = SettingsStore(
            prefs = prefs,
            compiledApiUrl = "https://compiled.example/api/v1",
            encryptor = { _, _ -> null },
            decryptor = { _, _ -> null },
            legacyKeyCleaner = {}
        )

        val status = store.saveSession(
            AuthSession("mem_only_token_77", "hagrid", emptyList(), "basico", null)
        )
        assertTrue(status.isAuthenticated)
        assertFalse(status.encrypted)
        assertEquals("mem_only_token_77", ApiHttp.token)
        assertTrue(prefs.all.isEmpty())
    }
}

/** Implementación en memoria de [SharedPreferences] para pruebas unitarias JVM. */
internal class InMemorySharedPreferences : SharedPreferences {
    private val map = linkedMapOf<String, Any?>()

    override fun getAll(): MutableMap<String, *> = map.toMutableMap()
    override fun getString(key: String?, defValue: String?): String? = (map[key] as? String) ?: defValue
    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
    override fun getInt(key: String?, defValue: Int): Int = (map[key] as? Int) ?: defValue
    override fun getLong(key: String?, defValue: Long): Long = (map[key] as? Long) ?: defValue
    override fun getFloat(key: String?, defValue: Float): Float = (map[key] as? Float) ?: defValue
    override fun getBoolean(key: String?, defValue: Boolean): Boolean = (map[key] as? Boolean) ?: defValue
    override fun contains(key: String?): Boolean = map.containsKey(key)
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private val pending = linkedMapOf<String, Any?>()
        private val removed = linkedSetOf<String>()
        private var clearAll = false

        override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
        override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) pending[key] = values }
        override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
        override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
        override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
        override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
        override fun remove(key: String?) = apply { if (key != null) removed.add(key) }
        override fun clear() = apply { clearAll = true }
        override fun commit(): Boolean {
            apply()
            return true
        }

        override fun apply() {
            if (clearAll) map.clear()
            removed.forEach(map::remove)
            pending.forEach { (k, v) -> if (v == null) map.remove(k) else map[k] = v }
        }
    }
}
