package com.protocolcoffi.anuario.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import com.protocolcoffi.anuario.ui.a11y.LocalReducedMotion
import com.protocolcoffi.anuario.ui.a11y.rememberReducedMotion

/**
 * Paleta oficial del contrato técnico v3.5 (§7.1).
 *
 * Todos los pares de texto sobre fondo están calibrados para cumplir WCAG 2.1 AA (≥ 4,5:1).
 * El dorado `#B08D57` se reserva a marcos, filetes e iconos; para texto pequeño dorado se
 * usa `DoradoOscuro` (`#856538`, 4,68:1 sobre pergamino).
 */
object AnuarioColors {
    // --- Superficies de pergamino ---
    val Pergamino = Color(0xFFF5EFE1)
    val Tarjeta = Color(0xFFFAF6EC)
    val TarjetaAlt = Color(0xFFEDE4D1)
    val TarjetaElevada = Color(0xFFFDFBF5)

    // --- Tinta calibrada (siempre AA sobre Pergamino y Tarjeta) ---
    val Tinta = Color(0xFF1B1B1B)           // 15,0:1 sobre #F5EFE1
    val TintaSecundaria = Color(0xFF47433C) // ~8,8:1 sobre #F5EFE1
    val TintaTerciaria = Color(0xFF5D584F)  // ~6,3:1 sobre #F5EFE1

    // --- Cabeceras, primario y acento dorado ---
    val Verde = Color(0xFF1E3B2F)           // 10,6:1 con Pergamino
    val VerdeClaro = Color(0xFF284D3E)      // Gradiente sutil en cabeceras/hero
    val VerdeOscuro = Color(0xFF162C23)
    val Dorado = Color(0xFFB08D57)          // Solo marcos, filetes e iconos (2,7:1)
    val DoradoOscuro = Color(0xFF856538)    // Texto dorado AA (4,68:1 sobre Pergamino)
    val DoradoSuave = Color(0xFFD9C7A6)     // Filetes delicados y pistas de slider

    // --- Acentos de las casas de Hogwarts ---
    val Gryffindor = Color(0xFF7F0909)      // 9,4:1 con Pergamino
    val Slytherin = Color(0xFF1A472A)       // 9,3:1 con Pergamino
    val Ravenclaw = Color(0xFF0E1A40)       // 14,8:1 con Pergamino
    val Hufflepuff = Color(0xFFECB939)      // 9,5:1 con Tinta (nunca texto blanco)
    val SinCasa = Color(0xFFE5DEC9)
    val SinCasaBorde = Color(0xFF9C9482)

    // --- Estados semánticos dentro de la paleta ---
    val Error = Color(0xFF7F0909)
    val VerdeFondo = Color(0xFFE7EFEA)
    val ErrorFondo = Color(0xFFF8EAEA)
    val AvisoFondo = Color(0xFFF6EED9)

    // --- Bordes y velos ---
    val BordeTarjeta = Color(0x52B08D57)    // 32 % dorado
    val BordeFuerte = Color(0x8FB08D57)     // 56 % dorado
    val Divisor = Color(0x36B08D57)         // 21 % dorado
    val Scrim = Color(0xBD1B1B1B)           // 74 % tinta para HUD sobre cámara/vídeo
    val ScrimSuave = Color(0x8A1B1B1B)

    // --- Alias retrocompatibles recalibrados a AA ---
    val Tenue = TintaSecundaria
    val MuyTenue = TintaTerciaria

    /** Color de fondo de la casa. */
    fun casaFondo(casa: String?): Color = when (casa) {
        "Gryffindor" -> Gryffindor
        "Slytherin" -> Slytherin
        "Ravenclaw" -> Ravenclaw
        "Hufflepuff" -> Hufflepuff
        else -> SinCasa
    }

    /** Color de texto sobre el fondo de la casa. */
    fun casaTexto(casa: String?): Color = when (casa) {
        "Gryffindor", "Slytherin", "Ravenclaw" -> Pergamino
        else -> Tinta
    }

    /** Color del borde de la casa. */
    fun casaBorde(casa: String?): Color = when (casa) {
        "Hufflepuff" -> DoradoOscuro
        "Gryffindor", "Slytherin", "Ravenclaw" -> casaFondo(casa)
        else -> SinCasaBorde
    }

    /** Tinte ultra sutil de casa para fondos de miniatura y cabeceras editoriales. */
    fun casaTinte(casa: String?): Color = when (casa) {
        "Gryffindor" -> Gryffindor.copy(alpha = 0.11f)
        "Slytherin" -> Slytherin.copy(alpha = 0.11f)
        "Ravenclaw" -> Ravenclaw.copy(alpha = 0.11f)
        "Hufflepuff" -> Hufflepuff.copy(alpha = 0.20f)
        else -> SinCasa.copy(alpha = 0.65f)
    }
}

private val AnuarioColorScheme = lightColorScheme(
    primary = AnuarioColors.Verde,
    onPrimary = AnuarioColors.Pergamino,
    primaryContainer = AnuarioColors.VerdeFondo,
    onPrimaryContainer = AnuarioColors.VerdeOscuro,
    secondary = AnuarioColors.DoradoOscuro,
    onSecondary = AnuarioColors.Pergamino,
    secondaryContainer = AnuarioColors.AvisoFondo,
    onSecondaryContainer = AnuarioColors.Tinta,
    background = AnuarioColors.Pergamino,
    onBackground = AnuarioColors.Tinta,
    surface = AnuarioColors.Tarjeta,
    onSurface = AnuarioColors.Tinta,
    surfaceVariant = AnuarioColors.TarjetaAlt,
    onSurfaceVariant = AnuarioColors.TintaSecundaria,
    error = AnuarioColors.Error,
    onError = AnuarioColors.Pergamino,
    errorContainer = AnuarioColors.ErrorFondo,
    onErrorContainer = AnuarioColors.Error,
    outline = AnuarioColors.Dorado,
    outlineVariant = AnuarioColors.BordeTarjeta
)

/** Colores, letra y formas de la app. */
@Composable
fun AnuarioTheme(content: @Composable () -> Unit) {
    val reducedMotion = rememberReducedMotion()
    CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
        MaterialTheme(
            colorScheme = AnuarioColorScheme,
            typography = AnuarioTypography,
            shapes = AnuarioShapes,
            content = content
        )
    }
}
