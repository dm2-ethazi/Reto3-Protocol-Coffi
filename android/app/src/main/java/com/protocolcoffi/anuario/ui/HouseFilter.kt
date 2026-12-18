package com.protocolcoffi.anuario.ui

/** Filtros del anuario: todas, las cuatro casas y «Sin casa» (casa NULL). */
object HouseFilter {

    /** Valor especial que la UI envía para pedir los personajes sin casa. */
    const val NONE = "NONE"

    /** Una opción del filtro de casas. */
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
