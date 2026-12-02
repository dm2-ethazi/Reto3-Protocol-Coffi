package com.protocolcoffi.anuario.ui

import com.protocolcoffi.anuario.data.SettingsStore

/** Filtros del anuario: todas, las cuatro casas y «Sin casa» (casa NULL). */
object HouseFilter {
    const val NONE = "NONE"

    data class Option(val value: String?)

    val all: List<Option> = listOf(
        Option(null),
        Option("Gryffindor"),
        Option("Slytherin"),
        Option("Ravenclaw"),
        Option("Hufflepuff"),
        Option(NONE)
    )
}

/** URL de los medios servidos por la API con Range/ETag. */
object MediaUrls {
    @Volatile
    var baseUrl: String = SettingsStore.DEFAULT_API_URL

    fun of(slug: String, tipo: String): String =
        SettingsStore.normalizeBaseUrl(baseUrl) + "/characters/$slug/media/$tipo"
}

fun mediaUrlFor(slug: String, tipo: String): String = MediaUrls.of(slug, tipo)
