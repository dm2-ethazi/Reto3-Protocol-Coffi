package com.protocolcoffi.anuario.data

import android.content.Context
import java.util.Locale

/**
 * Ajustes de conexión del cliente Android. La URL y el token se reciben en Ajustes,
 * nunca se compilan en el APK (contrato §3.3).
 */
class SettingsStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("anuario_settings", Context.MODE_PRIVATE)

    var apiUrl: String
        get() = prefs.getString(KEY_API_URL, DEFAULT_API_URL) ?: DEFAULT_API_URL
        set(value) {
            prefs.edit().putString(KEY_API_URL, normalizeBaseUrl(value)).apply()
        }

    var token: String
        get() = prefs.getString(KEY_TOKEN, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_TOKEN, value.trim()).apply()
            ApiHttp.token = value.trim()
        }

    var language: String
        get() = prefs.getString(KEY_LANGUAGE, defaultLanguage()) ?: defaultLanguage()
        set(value) {
            prefs.edit().putString(KEY_LANGUAGE, value).apply()
        }

    fun loadIntoSession() {
        ApiHttp.token = token
    }

    companion object {
        const val DEFAULT_API_URL = "http://192.168.1.42:8000/api/v1"
        private const val KEY_API_URL = "api_url"
        private const val KEY_TOKEN = "token"
        private const val KEY_LANGUAGE = "language"

        /** Acepta "192.168.1.42:8000/api/v1" y le añade el esquema si falta. */
        fun normalizeBaseUrl(raw: String): String {
            var value = raw.trim()
            if (value.isEmpty()) return DEFAULT_API_URL
            if (!value.startsWith("http://") && !value.startsWith("https://")) {
                value = "http://$value"
            }
            if (!value.contains("/api/v1")) {
                value = value.trimEnd('/') + "/api/v1"
            }
            return value.trimEnd('/')
        }

        /** GET /health vive fuera de /api/v1 (contrato §3). */
        fun healthUrl(baseUrl: String): String {
            val normalized = normalizeBaseUrl(baseUrl)
            val root = normalized.substringBefore("/api/v1")
            return root.trimEnd('/') + "/health"
        }

        private fun defaultLanguage(): String {
            val tag = Locale.getDefault().language.lowercase()
            return if (tag == "en") "en" else "es"
        }
    }
}
