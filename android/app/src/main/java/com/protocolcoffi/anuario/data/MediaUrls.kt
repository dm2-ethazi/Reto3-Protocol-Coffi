package com.protocolcoffi.anuario.data

/**
 * URL de los medios servidos por la API (`GET /characters/{slug}/media/{tipo}`).
 *
 * Es la única fuente de verdad para retratos y vídeos: la comparte el listado, la ficha,
 * Coil y `VideoView`. El `tipo` es el enum del contrato (`retrato`/`video`), no un nombre
 * libre. El token no se compone aquí; lo añade el interceptor de [ApiHttp].
 */
object MediaUrls {

    /** Enum `tipo` del contrato para el retrato. */
    const val RETRATO = "retrato"

    /** Enum `tipo` del contrato para el vídeo de presentación. */
    const val VIDEO = "video"

    @Volatile
    var baseUrl: String = SettingsStore.DEFAULT_API_URL

    fun of(slug: String, tipo: String): String =
        SettingsStore.normalizeBaseUrl(baseUrl) + "/characters/$slug/media/$tipo"
}

/** Atajo para las pantallas: `mediaUrl(slug, MediaUrls.RETRATO)`. */
fun mediaUrl(slug: String, tipo: String): String = MediaUrls.of(slug, tipo)
