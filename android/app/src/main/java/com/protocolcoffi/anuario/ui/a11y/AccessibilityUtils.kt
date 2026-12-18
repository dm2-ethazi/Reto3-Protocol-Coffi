package com.protocolcoffi.anuario.ui.a11y

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.pow

internal val LocalReducedMotion = staticCompositionLocalOf<Boolean?> { null }

/** Observa la escala de animaciones del sistema para respetar la preferencia de movimiento reducido. */
@Composable
fun rememberReducedMotion(): Boolean {
    LocalReducedMotion.current?.let { return it }
    val resolver = LocalContext.current.contentResolver
    val scale = Settings.Global.ANIMATOR_DURATION_SCALE
    /** Lee el ajuste de animaciones del sistema. */
    fun readSetting() = runCatching {
        Settings.Global.getFloat(resolver, scale, 1f) == 0f
    }.getOrDefault(false)

    var reducedMotion by remember(resolver) { mutableStateOf(readSetting()) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reducedMotion = readSetting()
            }
        }
        val registered = runCatching {
            resolver.registerContentObserver(Settings.Global.getUriFor(scale), false, observer)
        }.isSuccess
        reducedMotion = readSetting()
        onDispose { if (registered) resolver.unregisterContentObserver(observer) }
    }
    return reducedMotion
}

/** Añade un borde de foco visible (teclado o lector de pantalla) al componente. */
fun Modifier.anuarioFocusBorder(
    shape: Shape,
    focusColor: Color = Color(0xFFB08D57),
    width: Dp = 2.dp
): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    onFocusChanged { focused = it.hasFocus }
        .then(if (focused) Modifier.border(width, focusColor, shape) else Modifier)
}

/** Aplica etiqueta, error y descripción de estado accesibles para TalkBack. */
fun Modifier.accessibleFieldSemantics(
    label: String,
    error: String? = null,
    stateDescription: String? = null
): Modifier = semantics {
    if (label.isNotBlank()) contentDescription = label
    error?.let { error(it) }
    stateDescription?.let { this.stateDescription = it }
}

/** Contraste WCAG 2.1 entre dos colores sRGB opacos. */
fun contrastRatio(foregroundArgb: Int, backgroundArgb: Int): Double {
    /** Luminancia del color, según WCAG. */
    fun luminance(argb: Int): Double {
        /** Valor lineal de un canal de color. */
        fun channel(shift: Int): Double {
            val encoded = ((argb ushr shift) and 0xFF) / 255.0
            return if (encoded <= 0.04045) encoded / 12.92 else ((encoded + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }
    val foreground = luminance(foregroundArgb)
    val background = luminance(backgroundArgb)
    return (maxOf(foreground, background) + 0.05) / (minOf(foreground, background) + 0.05)
}
