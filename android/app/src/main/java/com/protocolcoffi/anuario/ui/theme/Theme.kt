package com.protocolcoffi.anuario.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Paleta del contrato técnico v3.5 (§6.2): un color por papel, nunca solo el tono. */
object AnuarioColors {
    val Pergamino = Color(0xFFF5EFE1)
    val Tarjeta = Color(0xFFFAF6EC)
    val TarjetaAlt = Color(0xFFEDE4D1)
    val Tinta = Color(0xFF1B1B1B)
    val Verde = Color(0xFF1E3B2F)
    val VerdeOscuro = Color(0xFF162C23)
    val Dorado = Color(0xFFB08D57)
    val Gryffindor = Color(0xFF7F0909)
    val Slytherin = Color(0xFF1A472A)
    val Ravenclaw = Color(0xFF0E1A40)
    val Hufflepuff = Color(0xFFECB939)
    val SinCasa = Color(0xFFE5DEC9)
    val SinCasaBorde = Color(0xFF9C9482)
    val Error = Color(0xFF7F0909)
    val Tenue = Color(0xB31B1B1B)
    val MuyTenue = Color(0x801B1B1B)

    fun casaFondo(casa: String?): Color = when (casa) {
        "Gryffindor" -> Gryffindor
        "Slytherin" -> Slytherin
        "Ravenclaw" -> Ravenclaw
        "Hufflepuff" -> Hufflepuff
        else -> SinCasa
    }

    fun casaTexto(casa: String?): Color = when (casa) {
        "Hufflepuff" -> Tinta
        null -> Tinta
        else -> Pergamino
    }

    fun casaBorde(casa: String?): Color = when (casa) {
        "Hufflepuff" -> Dorado
        null -> SinCasaBorde
        else -> casaFondo(casa)
    }
}

private val AnuarioColorScheme = lightColorScheme(
    primary = AnuarioColors.Verde,
    onPrimary = AnuarioColors.Pergamino,
    secondary = AnuarioColors.Dorado,
    onSecondary = AnuarioColors.Tinta,
    background = AnuarioColors.Pergamino,
    onBackground = AnuarioColors.Tinta,
    surface = AnuarioColors.Tarjeta,
    onSurface = AnuarioColors.Tinta,
    error = AnuarioColors.Error,
    outline = AnuarioColors.Dorado
)

@Composable
fun AnuarioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AnuarioColorScheme,
        typography = Typography(),
        content = content
    )
}
