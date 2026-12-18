package com.protocolcoffi.anuario.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protocolcoffi.anuario.ui.a11y.rememberReducedMotion
import com.protocolcoffi.anuario.ui.theme.AnuarioColors

/**
 * Espera con rueda y texto que dice qué se está haciendo. TalkBack lo anuncia al aparecer y, con
 * las animaciones del sistema desactivadas, la rueda se cambia por un reloj de arena fijo.
 *
 * @param stacked rueda encima del texto (huecos grandes) o al lado (avisos en línea)
 * @param onDark sobre vídeo, cámara u otro fondo oscuro
 */
@Composable
fun LoadingIndicator(
    text: String,
    modifier: Modifier = Modifier,
    stacked: Boolean = false,
    onDark: Boolean = false
) {
    val accent = if (onDark) AnuarioColors.Dorado else AnuarioColors.Verde
    val ink = if (onDark) AnuarioColors.Pergamino else AnuarioColors.Verde
    val semantics = modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
    val label: @Composable () -> Unit = {
        Text(
            text = text,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Medium,
            textAlign = if (stacked) TextAlign.Center else TextAlign.Start,
            color = ink
        )
    }
    if (stacked) {
        Column(
            modifier = semantics.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Spinner(36.dp, accent)
            label()
        }
    } else {
        Row(
            modifier = semantics.padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Spinner(20.dp, accent)
            label()
        }
    }
}

/** Espera a pantalla completa, centrada. */
@Composable
fun LoadingScreen(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        LoadingIndicator(text, stacked = true)
    }
}

/** Indicador giratorio, o un icono fijo si se pide reducir el movimiento. */
@Composable
private fun Spinner(size: Dp, color: androidx.compose.ui.graphics.Color) {
    if (rememberReducedMotion()) {
        Icon(Icons.Filled.HourglassTop, contentDescription = null, tint = color, modifier = Modifier.size(size))
    } else {
        CircularProgressIndicator(
            color = color,
            strokeWidth = if (size > 24.dp) 3.dp else 2.dp,
            modifier = Modifier.size(size)
        )
    }
}
