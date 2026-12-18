package com.protocolcoffi.anuario.ui.components

import android.view.OrientationEventListener
import android.view.Surface as DisplaySurface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.protocolcoffi.anuario.ui.a11y.accessibleFieldSemantics
import com.protocolcoffi.anuario.ui.a11y.anuarioFocusBorder
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import com.protocolcoffi.anuario.ui.theme.AnuarioElevation

/**
 * Giro físico del móvil como `Surface.ROTATION_*`. La pantalla está bloqueada en vertical, pero
 * la foto y el vídeo deben quedar derechos con el móvil tumbado, así que se pasa a `targetRotation`.
 */
@Composable
fun rememberDeviceRotation(): State<Int> {
    val context = LocalContext.current
    val rotation = remember { mutableIntStateOf(DisplaySurface.ROTATION_0) }
    DisposableEffect(context) {
        val listener = object : OrientationEventListener(context) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == ORIENTATION_UNKNOWN) return
                rotation.intValue = when (orientation) {
                    in 45..134 -> DisplaySurface.ROTATION_270
                    in 135..224 -> DisplaySurface.ROTATION_180
                    in 225..314 -> DisplaySurface.ROTATION_90
                    else -> DisplaySurface.ROTATION_0
                }
            }
        }
        if (listener.canDetectOrientation()) listener.enable()
        onDispose { listener.disable() }
    }
    return rotation
}

/** Disparador grande (72 dp) pegado al visor: hacer foto, grabar o parar. */
@Composable
fun CaptureButton(
    icon: ImageVector,
    tint: Color,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Surface(
        modifier = modifier
            .size(72.dp)
            .anuarioFocusBorder(CircleShape)
            .accessibleFieldSemantics(contentDescription),
        shape = CircleShape,
        color = if (enabled) AnuarioColors.Pergamino else AnuarioColors.Pergamino.copy(alpha = 0.55f),
        border = BorderStroke(3.dp, AnuarioColors.Dorado),
        shadowElevation = AnuarioElevation.raised,
        onClick = onClick,
        enabled = enabled
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) tint else tint.copy(alpha = 0.45f),
                modifier = Modifier.size(36.dp)
            )
        }
    }
}

/** Velo oscuro con rueda y texto sobre un visor mientras se abre la cámara o se prepara el archivo. */
@Composable
fun ViewerBusy(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AnuarioColors.Scrim),
        contentAlignment = Alignment.Center
    ) {
        LoadingIndicator(text = text, stacked = true, onDark = true)
    }
}

/**
 * Dos botones en fila aunque la letra sea muy grande (el texto se parte en líneas): apilarlos
 * quitaría al visor el alto que necesita en un móvil pequeño.
 */
@Composable
fun CaptureActionRow(content: @Composable (Modifier) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        content(Modifier.weight(1f).fillMaxHeight())
    }
}

/**
 * Limita la letra a 1,25× solo dentro de [content]. Se usa para el aviso de permiso en un móvil
 * pequeño con la letra al 200 %: sin esto no cabría entero en pantalla (y no se puede desplazar).
 */
@Composable
fun CappedFontScale(enabled: Boolean, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    if (enabled && density.fontScale > 1.25f) {
        CompositionLocalProvider(LocalDensity provides Density(density.density, 1.25f)) { content() }
    } else {
        content()
    }
}
