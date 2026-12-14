package com.protocolcoffi.anuario.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protocolcoffi.anuario.ui.a11y.accessibleFieldSemantics
import com.protocolcoffi.anuario.ui.a11y.anuarioFocusBorder
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import com.protocolcoffi.anuario.ui.theme.AnuarioRadius
import com.protocolcoffi.anuario.ui.theme.AnuarioStroke
import com.protocolcoffi.anuario.ui.theme.AnuarioTextStyles
import java.util.Locale

/**
 * Guía de encuadre de estudio 1:1 con escuadras doradas en esquinas y regla de tercios sutil.
 */
@Composable
fun StudioCropOverlay(
    modifier: Modifier = Modifier,
    showThirdsGrid: Boolean = true
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val inset = 18.dp.toPx()
        val left = inset
        val top = inset
        val right = size.width - inset
        val bottom = size.height - inset
        val bracketLen = 22.dp.toPx()
        val stroke = 2.5.dp.toPx()
        val bracketColor = AnuarioColors.Dorado

        if (showThirdsGrid) {
            val gridColor = AnuarioColors.Pergamino.copy(alpha = 0.28f)
            val gridStroke = 1.dp.toPx()
            val thirdW = (right - left) / 3f
            val thirdH = (bottom - top) / 3f
            drawLine(gridColor, Offset(left + thirdW, top), Offset(left + thirdW, bottom), gridStroke)
            drawLine(gridColor, Offset(left + thirdW * 2, top), Offset(left + thirdW * 2, bottom), gridStroke)
            drawLine(gridColor, Offset(left, top + thirdH), Offset(right, top + thirdH), gridStroke)
            drawLine(gridColor, Offset(left, top + thirdH * 2), Offset(right, top + thirdH * 2), gridStroke)
        }

        // 4 escuadras doradas (esquinas superior izq., superior der., inferior izq., inferior der.)
        drawLine(bracketColor, Offset(left, top), Offset(left + bracketLen, top), stroke, StrokeCap.Round)
        drawLine(bracketColor, Offset(left, top), Offset(left, top + bracketLen), stroke, StrokeCap.Round)

        drawLine(bracketColor, Offset(right - bracketLen, top), Offset(right, top), stroke, StrokeCap.Round)
        drawLine(bracketColor, Offset(right, top), Offset(right, top + bracketLen), stroke, StrokeCap.Round)

        drawLine(bracketColor, Offset(left, bottom), Offset(left + bracketLen, bottom), stroke, StrokeCap.Round)
        drawLine(bracketColor, Offset(left, bottom - bracketLen), Offset(left, bottom), stroke, StrokeCap.Round)

        drawLine(bracketColor, Offset(right - bracketLen, bottom), Offset(right, bottom), stroke, StrokeCap.Round)
        drawLine(bracketColor, Offset(right, bottom - bracketLen), Offset(right, bottom), stroke, StrokeCap.Round)
    }
}

/**
 * Marco de recorte WYSIWYG 1:1 con máscara oscura exterior, borde dorado nítido,
 * escuadras en las esquinas y cuadrícula de tercios que se resalta al mover/hacer zoom.
 */
@Composable
fun CropWindowOverlay(
    inset: Dp,
    interacting: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val m = inset.toPx().coerceIn(0f, size.minDimension / 4f)
        val left = m
        val top = m
        val right = size.width - m
        val bottom = size.height - m
        val frameW = (right - left).coerceAtLeast(0f)
        val frameH = (bottom - top).coerceAtLeast(0f)

        // Máscara oscura exterior al encuadre 1:1 exacto que se va a guardar
        val maskColor = Color(0x9E0E130F)
        drawRect(maskColor, Offset(0f, 0f), Size(size.width, top))
        drawRect(maskColor, Offset(0f, bottom), Size(size.width, size.height - bottom))
        drawRect(maskColor, Offset(0f, top), Size(left, frameH))
        drawRect(maskColor, Offset(right, top), Size(size.width - right, frameH))

        // Cuadrícula de tercios dentro del recorte 1:1
        val gridAlpha = if (interacting) 0.55f else 0.24f
        val gridColor = AnuarioColors.Pergamino.copy(alpha = gridAlpha)
        val gridStroke = 1.dp.toPx()
        val thirdW = frameW / 3f
        val thirdH = frameH / 3f
        drawLine(gridColor, Offset(left + thirdW, top), Offset(left + thirdW, bottom), gridStroke)
        drawLine(gridColor, Offset(left + thirdW * 2f, top), Offset(left + thirdW * 2f, bottom), gridStroke)
        drawLine(gridColor, Offset(left, top + thirdH), Offset(right, top + thirdH), gridStroke)
        drawLine(gridColor, Offset(left, top + thirdH * 2f), Offset(right, top + thirdH * 2f), gridStroke)

        // Borde dorado del cuadrado exacto 1:1
        drawRect(
            color = AnuarioColors.Dorado.copy(alpha = if (interacting) 0.95f else 0.78f),
            topLeft = Offset(left, top),
            size = Size(frameW, frameH),
            style = Stroke(width = 1.5.dp.toPx())
        )

        // Escuadras reforzadas en las 4 esquinas
        val bracketLen = 22.dp.toPx()
        val stroke = 3.dp.toPx()
        val bracketColor = AnuarioColors.Dorado
        drawLine(bracketColor, Offset(left, top), Offset(left + bracketLen, top), stroke, StrokeCap.Round)
        drawLine(bracketColor, Offset(left, top), Offset(left, top + bracketLen), stroke, StrokeCap.Round)

        drawLine(bracketColor, Offset(right - bracketLen, top), Offset(right, top), stroke, StrokeCap.Round)
        drawLine(bracketColor, Offset(right, top), Offset(right, top + bracketLen), stroke, StrokeCap.Round)

        drawLine(bracketColor, Offset(left, bottom), Offset(left + bracketLen, bottom), stroke, StrokeCap.Round)
        drawLine(bracketColor, Offset(left, bottom - bracketLen), Offset(left, bottom), stroke, StrokeCap.Round)

        drawLine(bracketColor, Offset(right - bracketLen, bottom), Offset(right, bottom), stroke, StrokeCap.Round)
        drawLine(bracketColor, Offset(right, bottom - bracketLen), Offset(right, bottom), stroke, StrokeCap.Round)
    }
}

/** Botón circular flotante de 48 dp sobre visores de cámara/vídeo (cambiar lente, repetir…). */
@Composable
fun OverlayCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Surface(
        modifier = modifier.size(48.dp),
        shape = CircleShape,
        color = AnuarioColors.Scrim,
        border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.Dorado.copy(alpha = 0.55f))
    ) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.anuarioFocusBorder(CircleShape).accessibleFieldSemantics(contentDescription)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) AnuarioColors.Pergamino else AnuarioColors.Pergamino.copy(alpha = 0.45f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/** Píldora compacta de requisito/validación (ej. JPEG/PNG, ≥ 512 px, ≤ 8 MB, 1:1). */
@Composable
fun SpecCheckPill(
    label: String,
    verified: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = if (verified) AnuarioColors.VerdeFondo else AnuarioColors.TarjetaAlt,
        border = BorderStroke(
            AnuarioStroke.hairline,
            if (verified) AnuarioColors.Verde.copy(alpha = 0.45f) else AnuarioColors.BordeTarjeta
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (verified) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = AnuarioColors.Verde,
                    modifier = Modifier.size(13.dp)
                )
            }
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = if (verified) FontWeight.SemiBold else FontWeight.Medium,
                color = if (verified) AnuarioColors.Verde else AnuarioColors.TintaSecundaria,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * HUD superior e inferior del visor de vídeo mágico: temporizador tabular, indicador REC
 * pulsante y barra de progreso que avisa en los últimos 10 segundos.
 */
@Composable
fun VideoTimerBadge(
    shownSeconds: Int,
    totalSeconds: Int,
    recordingActive: Boolean,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = false
) {
    val nearLimit = recordingActive && shownSeconds >= (totalSeconds - 10)
    val dotAlpha = if (recordingActive && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "recBlink")
        val a by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.25f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 650),
                repeatMode = RepeatMode.Reverse
            ),
            label = "recAlpha"
        )
        a
    } else {
        1f
    }

    val badgeBg by animateColorAsState(
        targetValue = if (nearLimit) AnuarioColors.Error else AnuarioColors.Scrim,
        label = "timerBadgeBg"
    )

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(AnuarioRadius.sm),
        color = badgeBg,
        border = BorderStroke(
            AnuarioStroke.hairline,
            if (recordingActive) AnuarioColors.Dorado.copy(alpha = 0.65f) else Color.Transparent
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (recordingActive) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            if (nearLimit) AnuarioColors.Pergamino.copy(alpha = dotAlpha)
                            else Color(0xFFD93838).copy(alpha = dotAlpha)
                        )
                )
            }
            Text(
                text = String.format(
                    Locale.US,
                    "%02d:%02d / %02d:%02d",
                    shownSeconds / 60,
                    shownSeconds % 60,
                    totalSeconds / 60,
                    totalSeconds % 60
                ),
                style = AnuarioTextStyles.TabularTimer,
                color = AnuarioColors.Pergamino
            )
        }
    }
}

/** Barra de progreso de grabación en el borde inferior del visor de vídeo. */
@Composable
fun VideoProgressTrack(
    shownSeconds: Int,
    totalSeconds: Int,
    recordingActive: Boolean,
    modifier: Modifier = Modifier
) {
    val nearLimit = recordingActive && shownSeconds >= (totalSeconds - 10)
    val fill by animateColorAsState(
        targetValue = if (nearLimit) AnuarioColors.Error else AnuarioColors.Dorado,
        label = "videoTrackFill"
    )
    val fraction = if (totalSeconds > 0) {
        (shownSeconds.toFloat() / totalSeconds.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50))
                .background(AnuarioColors.Pergamino.copy(alpha = 0.30f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(fill)
            )
        }
    }
}
