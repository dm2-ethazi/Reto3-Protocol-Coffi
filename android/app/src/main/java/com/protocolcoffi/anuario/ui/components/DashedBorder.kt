package com.protocolcoffi.anuario.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke

/**
 * Borde discontinuo dorado del recorte 1:1.
 *
 * Es una guía visual, no una máscara: el recorte real lo hace `PortraitProcessor` y este
 * marco solo indica al usuario qué parte de la imagen se va a enviar.
 */
fun Modifier.dashedBorder(
    color: Color,
    strokeWidth: Float = 2f,
    cornerRadius: Float = 14f
): Modifier = drawBehind {
    drawRoundRect(
        color = color,
        topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f),
        size = Size(size.width - strokeWidth, size.height - strokeWidth),
        cornerRadius = CornerRadius(cornerRadius, cornerRadius),
        style = Stroke(
            width = strokeWidth,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 9f), 0f)
        )
    )
}
