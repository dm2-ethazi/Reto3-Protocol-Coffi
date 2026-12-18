package com.protocolcoffi.anuario.data

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * URL de los medios servidos por la API (`GET /characters/{slug}/media/{tipo}`).
 *
 * Usa `HttpUrl.Builder.addPathSegment` y valida `slug` y `tipo` para evitar inyección de rutas.
 */
object MediaUrls {

    /** Enum `tipo` del contrato para el retrato. */
    const val RETRATO = "retrato"

    /** Enum `tipo` del contrato para el vídeo de presentación. */
    const val VIDEO = "video"

    @Volatile
    var baseUrl: String = SettingsStore.DEFAULT_API_URL

    /** Construye la URL autenticada de un recurso `retrato` o `video` para [slug]. */
    fun of(slug: String, tipo: String): String {
        val safeTipo = if (tipo == RETRATO || tipo == VIDEO) tipo else RETRATO
        val safeSlug = slug.trim()
        if (!AnuarioApi.isValidPathSegment(safeSlug)) return ""
        val parsed = SettingsStore.normalizeBaseUrl(baseUrl).toHttpUrlOrNull() ?: return ""
        return parsed.newBuilder()
            .addPathSegment("characters")
            .addPathSegment(safeSlug)
            .addPathSegment("media")
            .addPathSegment(safeTipo)
            .build()
            .toString()
    }
}

/** Atajo para las pantallas: `mediaUrl(slug, MediaUrls.RETRATO)`. */
fun mediaUrl(slug: String, tipo: String): String = MediaUrls.of(slug, tipo)
