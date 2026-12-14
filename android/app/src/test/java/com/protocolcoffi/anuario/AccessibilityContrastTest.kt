package com.protocolcoffi.anuario

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.protocolcoffi.anuario.ui.a11y.contrastRatio
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityContrastTest {
    @Test fun matchesWcagLuminanceExtremes() {
        assertEquals(21.0, contrastRatio(Color.White.toArgb(), Color.Black.toArgb()), 1e-10)
        assertEquals(1.0, contrastRatio(Color.Black.toArgb(), Color.Black.toArgb()), 1e-10)
    }

    @Test fun paletteMeetsContractContrastThresholds() = with(AnuarioColors) {
        checkContrast("Tinta/Pergamino", Tinta, Pergamino, 14.5)
        checkContrast("TintaSecundaria/Pergamino", TintaSecundaria, Pergamino, 7.0)
        checkContrast("TintaTerciaria/Pergamino", TintaTerciaria, Pergamino, 4.5)
        checkContrast("TintaTerciaria/TarjetaElevada", TintaTerciaria, TarjetaElevada, 4.5)
        checkContrast("Pergamino/Verde", Pergamino, Verde, 10.0)
        checkContrast("Dorado oscuro/Pergamino", DoradoOscuro, Pergamino, 4.5)
        checkContrast("Dorado oscuro/TarjetaElevada", DoradoOscuro, TarjetaElevada, 4.5)
        checkContrast("Dorado oscuro/AvisoFondo", DoradoOscuro, AvisoFondo, 4.5)
        checkContrast("Verde/VerdeFondo", Verde, VerdeFondo, 7.0)
        checkContrast("Error/ErrorFondo", Error, ErrorFondo, 7.0)
        checkContrast("SinCasa/Tinta", casaFondo(null), casaTexto(null), 10.0)
        checkContrast("Hufflepuff/Tinta", casaFondo("Hufflepuff"), casaTexto("Hufflepuff"), 9.0)
        for (casa in listOf("Gryffindor", "Slytherin", "Ravenclaw")) {
            checkContrast(casa, casaFondo(casa), casaTexto(casa), 9.0)
        }
    }

    @Test fun unknownHouseUsesLegibleNeutralPalette() = with(AnuarioColors) {
        checkContrast("Unknown house", casaTexto("Other"), casaFondo("Other"), 4.5)
    }

    private fun checkContrast(pair: String, foreground: Color, background: Color, minimum: Double) {
        val ratio = contrastRatio(foreground.toArgb(), background.toArgb())
        assertTrue("$pair: $ratio < $minimum", ratio >= minimum)
    }
}
