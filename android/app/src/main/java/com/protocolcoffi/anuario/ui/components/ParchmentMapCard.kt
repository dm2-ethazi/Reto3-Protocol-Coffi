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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.ui.a11y.accessibleFieldSemantics
import com.protocolcoffi.anuario.ui.a11y.anuarioFocusBorder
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
    reducedMotion: Boolean = false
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

    val largeText = LocalDensity.current.fontScale >= 1.5f
    val mapHeight = if (largeText) maxOf(height, 260.dp) else height
    val displayName = placeName.ifBlank { stringResource(R.string.gps_waiting) }
    val unavailable = stringResource(R.string.gps_waiting)
    val status = stringResource(
        when {
            followGps -> R.string.gps_live_short
            locationGranted -> R.string.gps_inactive_cd
            else -> R.string.permission_location_title
        }
    )
    val mapSummary = stringResource(
        R.string.gps_map_cd, displayName, latText.ifBlank { unavailable },
        lonText.ifBlank { unavailable }, status
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(mapHeight),
        shape = RoundedCornerShape(AnuarioRadius.lg),
        color = AnuarioColors.TarjetaAlt,
        border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.BordeFuerte),
        shadowElevation = AnuarioElevation.card
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            AnuarioColors.TarjetaElevada,
                            AnuarioColors.Pergamino,
                            AnuarioColors.TarjetaAlt
                        )
                    )
                )
        ) {
            CartographicCanvas(
                followGps = followGps,
                pulse = pulse,
                modifier = Modifier.fillMaxSize()
            )

            // Cabecera sutil de datum y estado GPS
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .clearAndSetSemantics {}
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (followGps) AnuarioColors.VerdeFondo else AnuarioColors.Tarjeta.copy(alpha = 0.9f),
                    border = BorderStroke(
                        AnuarioStroke.hairline,
                        if (followGps) AnuarioColors.Verde.copy(alpha = 0.4f) else AnuarioColors.BordeTarjeta
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (followGps) AnuarioColors.Verde else AnuarioColors.Dorado
                                )
                        )
                        Text(
                            text = if (followGps) {
                                stringResource(R.string.gps_live_short)
                            } else {
                                stringResource(R.string.gps_datum)
                            },
                            color = if (followGps) AnuarioColors.Verde else AnuarioColors.DoradoOscuro,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.gps_datum),
                    style = AnuarioTextStyles.Eyebrow,
                    color = AnuarioColors.DoradoOscuro
                )
            }

            // Chincheta central y coordenadas tabulares
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clearAndSetSemantics { contentDescription = mapSummary }
                    .padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = AnuarioColors.Verde,
                    border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.Dorado.copy(alpha = 0.7f)),
                    shadowElevation = AnuarioElevation.raised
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
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = if (largeText) 2 else 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(AnuarioRadius.sm),
                    color = AnuarioColors.Tarjeta.copy(alpha = 0.92f),
                    border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.BordeTarjeta)
                ) {
                    Text(
                        text = "${latText.ifBlank { "—" }}  ·  ${lonText.ifBlank { "—" }}",
                        style = AnuarioTextStyles.TabularMeta,
                        color = AnuarioColors.Tinta,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Control GPS en directo con área táctil >= 48 dp
            if (locationGranted) {
                Surface(
                    onClick = onToggleFollowGps,
                    shape = RoundedCornerShape(AnuarioRadius.sm),
                    color = if (followGps) AnuarioColors.Verde else AnuarioColors.Tarjeta,
                    border = BorderStroke(
                        if (followGps) AnuarioStroke.accent else AnuarioStroke.hairline,
                        if (followGps) AnuarioColors.Dorado else AnuarioColors.BordeFuerte
                    ),
                    shadowElevation = AnuarioElevation.card,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .heightIn(min = 48.dp)
                        .anuarioFocusBorder(RoundedCornerShape(AnuarioRadius.sm))
                        .accessibleFieldSemantics(
                            label = stringResource(if (followGps) R.string.gps_stop_cd else R.string.gps_start_cd),
                            stateDescription = status
                        )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MyLocation,
                            contentDescription = null,
                            tint = if (followGps) AnuarioColors.Dorado else AnuarioColors.Verde,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (followGps) {
                                stringResource(R.string.gps_live_short)
                            } else {
                                stringResource(R.string.tab_gps)
                            },
                            color = if (followGps) AnuarioColors.Pergamino else AnuarioColors.Verde,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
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
                .height(92.dp)
        ) {
            CartographicCanvas(
                followGps = false,
                pulse = 0f,
                modifier = Modifier.fillMaxSize()
            )
            Row(
                modifier = Modifier
                    .fillMaxSize()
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
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = coordinatesLine,
                        style = AnuarioTextStyles.TabularMeta,
                        color = AnuarioColors.TintaSecundaria,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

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
