package com.protocolcoffi.anuario.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.ui.a11y.accessibleFieldSemantics
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import com.protocolcoffi.anuario.ui.theme.AnuarioElevation
import com.protocolcoffi.anuario.ui.theme.AnuarioRadius
import com.protocolcoffi.anuario.ui.theme.AnuarioStroke
import com.protocolcoffi.anuario.ui.theme.AnuarioTextStyles
import kotlin.math.cos
import kotlin.math.sin

/**
 * Tarjeta cartográfica editorial en pergamino para la geolocalización muggle.
 *
 * Dibuja curvas topográficas, retícula de meridianos, rosa de los vientos en marca de agua
 * y un pulso de radar verde/dorado cuando el GPS en directo está activo.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ParchmentMapCard(
    placeName: String,
    latText: String,
    lonText: String,
    locationGranted: Boolean,
    followGps: Boolean,
    onToggleFollowGps: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 196.dp,
    reducedMotion: Boolean = false,
    waitingForFix: Boolean = false
) {
    val pulse = if (followGps && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "gpsPulse")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "gpsPulseRadius"
        )
        value
    } else {
        0f
    }

    val displayName = placeName.ifBlank { stringResource(R.string.gps_waiting) }
    val startStop = stringResource(if (followGps) R.string.gps_stop_cd else R.string.gps_start_cd)
    val status = stringResource(
        when {
            waitingForFix -> R.string.gps_waiting
            followGps -> R.string.gps_live_short
            locationGranted -> R.string.gps_inactive_cd
            else -> R.string.gps_manual_cd
        }
    )
    val unavailable = stringResource(R.string.gps_waiting)
    val mapSummary = stringResource(
        R.string.gps_map_cd, displayName, latText.ifBlank { unavailable },
        lonText.ifBlank { unavailable }, status
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AnuarioRadius.lg),
        color = AnuarioColors.TarjetaAlt,
        border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.BordeTarjeta),
        shadowElevation = AnuarioElevation.card
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.radialGradient(
                        colors = listOf(AnuarioColors.TarjetaElevada, AnuarioColors.Pergamino, AnuarioColors.TarjetaAlt)
                    )
                )
        ) {
            CartographicCanvas(
                followGps = followGps,
                pulse = pulse,
                modifier = Modifier.matchParentSize()
            )
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(min = height).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = status,
                        modifier = Modifier.weight(1f),
                        style = AnuarioTextStyles.TabularMeta,
                        fontWeight = FontWeight.SemiBold,
                        color = if (followGps) AnuarioColors.Verde else AnuarioColors.TintaSecundaria
                    )
                    Text(
                        text = stringResource(R.string.gps_source),
                        style = AnuarioTextStyles.Eyebrow
                    )
                }

                Column(
                    modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = mapSummary },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(AnuarioRadius.md),
                        color = AnuarioColors.Verde,
                        shadowElevation = AnuarioElevation.card
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Place,
                                contentDescription = null,
                                tint = AnuarioColors.Dorado,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = displayName,
                                color = AnuarioColors.Pergamino,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(
                            stringResource(R.string.latitude_label) to latText,
                            stringResource(R.string.longitude_label) to lonText
                        ).forEach { (label, coordinate) ->
                            Text(
                                text = "$label ${coordinate.ifBlank { "—" }}",
                                style = AnuarioTextStyles.TabularMeta,
                                color = AnuarioColors.Tinta,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.background(
                                    AnuarioColors.Tarjeta, RoundedCornerShape(AnuarioRadius.xs)
                                ).padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                if (locationGranted) {
                    SecondaryButton(
                        text = startStop,
                        icon = Icons.Filled.MyLocation,
                        onClick = onToggleFollowGps,
                        modifier = Modifier.align(Alignment.End)
                            .accessibleFieldSemantics(startStop, stateDescription = status)
                    )
                }
            }
        }
    }
}

/** Mini tarjeta cartográfica de solo lectura para la Ficha del personaje. */
@Composable
fun MiniLocationCard(
    placeName: String,
    coordinatesLine: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        shape = RoundedCornerShape(AnuarioRadius.md),
        color = AnuarioColors.TarjetaAlt,
        border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.BordeTarjeta)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 92.dp)
        ) {
            CartographicCanvas(
                followGps = false,
                pulse = 0f,
                modifier = Modifier.matchParentSize()
            )
            Row(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(AnuarioColors.Verde),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Place,
                        contentDescription = null,
                        tint = AnuarioColors.Dorado,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = placeName,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AnuarioColors.Tinta,
                    )
                    Text(
                        text = coordinatesLine,
                        style = AnuarioTextStyles.TabularMeta,
                        color = AnuarioColors.TintaSecundaria,
                    )
                }
            }
        }
    }
}

/** Dibuja el mapa esquemático y el pulso de la ubicación. */
@Composable
private fun CartographicCanvas(
    followGps: Boolean,
    pulse: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val gridColor = AnuarioColors.Dorado.copy(alpha = 0.22f)
        val topoColor = AnuarioColors.Verde.copy(alpha = 0.08f)
        val step = 28.dp.toPx()

        // Retícula de coordenadas
        var x = step
        while (x < size.width) {
            drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
            x += step
        }
        var y = step
        while (y < size.height) {
            drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
            y += step
        }

        // Anillos topográficos alrededor del centro
        val center = Offset(size.width / 2f, size.height / 2f)
        listOf(0.24f, 0.42f, 0.62f).forEach { factor ->
            drawCircle(
                color = topoColor,
                radius = size.minDimension * factor,
                center = center,
                style = Stroke(width = 1.2.dp.toPx())
            )
        }

        // Rosa de los vientos en marca de agua (abajo a la izquierda)
        val compassCenter = Offset(28.dp.toPx(), size.height - 28.dp.toPx())
        val compassR = 14.dp.toPx()
        val compassColor = AnuarioColors.Dorado.copy(alpha = 0.45f)
        drawCircle(compassColor, radius = compassR, center = compassCenter, style = Stroke(1.dp.toPx()))
        for (i in 0 until 4) {
            val angle = i * (Math.PI / 2.0)
            val end = Offset(
                compassCenter.x + (cos(angle) * compassR * 1.15f).toFloat(),
                compassCenter.y + (sin(angle) * compassR * 1.15f).toFloat()
            )
            drawLine(compassColor, compassCenter, end, strokeWidth = 1.2.dp.toPx())
        }
        val northArrow = Path().apply {
            moveTo(compassCenter.x, compassCenter.y - compassR * 0.9f)
            lineTo(compassCenter.x - 3.dp.toPx(), compassCenter.y - 2.dp.toPx())
            lineTo(compassCenter.x + 3.dp.toPx(), compassCenter.y - 2.dp.toPx())
            close()
        }
        drawPath(northArrow, color = AnuarioColors.Verde.copy(alpha = 0.45f))

        // Pulso radar cuando el GPS en directo sigue al dispositivo
        if (followGps) {
            val maxR = size.minDimension * 0.44f
            val r = (18.dp.toPx() + pulse * maxR)
            val alpha = (1f - pulse).coerceIn(0f, 1f) * 0.35f
            drawCircle(
                color = AnuarioColors.Verde.copy(alpha = alpha),
                radius = r,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )
        }
    }
}
