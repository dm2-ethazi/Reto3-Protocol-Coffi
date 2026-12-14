package com.protocolcoffi.anuario

import com.protocolcoffi.anuario.data.SettingsStore
import org.junit.Assert.*
import org.junit.Test

class SettingsStoreTest {
    @Test fun normalizesLocalAndRemoteUrls() {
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

    @Test fun constructsHealthUrl() {
        assertEquals("http://localhost:8000/health", SettingsStore.healthUrl("localhost:8000/api/v1/"))
        assertEquals("https://example.com/health", SettingsStore.healthUrl("example.com"))
    }

    @Test fun validatesBaseUrls() {
        listOf("localhost:8000", "10.0.2.2:8080", " HTTPS://example.org/api/v1 ",
            "https://dev.trycloudflare.com", "http://[::1]:8000", "https://example.com/prefix")
            .forEach { assertTrue(it, SettingsStore.isValidBaseUrl(it)) }
        listOf("", "https://", "https:///example.org", "ftp://example.org", "http://:8080",
            "https://exa mple.org", "http://example.org/a b", "http://example.org:70000",
            "https://user@example.org", "https://example.org?a=b", "https://example.org/#path",
            "https://example.org/%invalid", "https://example.org/<invalid>")
            .forEach { assertFalse(it, SettingsStore.isValidBaseUrl(it)) }
    }
}
