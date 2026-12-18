package com.protocolcoffi.anuario.ui.i18n

import java.util.Locale

/** Idioma soportado por el cliente Android con su etiqueta BCP-47, código corto y nombre nativo. */
data class AppLanguage(
    val tag: String,
    val shortCode: String,
    val nativeName: String
)

/** Catálogo de los 12 idiomas soportados por la interfaz y utilidades de normalización. */
object AppLanguages {
    const val DEFAULT_TAG = "es"

    val all: List<AppLanguage> = listOf(
        AppLanguage("es", "ES", "Español"),
        AppLanguage("en", "EN", "English"),
        AppLanguage("eu", "EU", "Euskara"),
        AppLanguage("ca", "CA", "Català"),
        AppLanguage("gl", "GL", "Galego"),
        AppLanguage("fr", "FR", "Français"),
        AppLanguage("de", "DE", "Deutsch"),
        AppLanguage("it", "IT", "Italiano"),
        AppLanguage("pt", "PT", "Português"),
        AppLanguage("ja", "JA", "日本語"),
        AppLanguage("ru", "RU", "Русский"),
        AppLanguage("zh", "ZH", "中文")
    )

    private val byCode: Map<String, AppLanguage> = all.associateBy { it.tag }

    val supportedTags: Set<String> = byCode.keys

    /** Normaliza una etiqueta de idioma a uno de los 12 códigos soportados o `es`. */
    fun normalize(raw: String?): String {
        val primary = raw.orEmpty()
            .trim()
            .lowercase(Locale.ROOT)
            .substringBefore('-')
            .substringBefore('_')
        return if (primary in supportedTags) primary else DEFAULT_TAG
    }

    /** Devuelve los metadatos del idioma para [tag], cayendo en español si no se reconoce. */
    fun byTag(tag: String?): AppLanguage = byCode[normalize(tag)] ?: all.first()

    /** Detecta el idioma inicial a partir de la configuración regional del sistema. */
    fun systemDefault(): String = normalize(Locale.getDefault().language)
}
