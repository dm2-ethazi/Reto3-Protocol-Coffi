package com.protocolcoffi.anuario.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.ui.a11y.accessibleFieldSemantics
import com.protocolcoffi.anuario.ui.a11y.anuarioFocusBorder
import com.protocolcoffi.anuario.ui.a11y.rememberReducedMotion
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import com.protocolcoffi.anuario.ui.theme.AnuarioElevation
import com.protocolcoffi.anuario.ui.theme.AnuarioRadius
import com.protocolcoffi.anuario.ui.theme.AnuarioStroke

/**
 * Botón principal de la app (acción dominante de cada pantalla).
 *
 * Alto mínimo de 50 dp, esquinas de 14 dp, sombra sutil en estado activo y texto
 * adaptable a 2 líneas para resistir fuentes grandes al 200 %.
 */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    Surface(
        modifier = modifier
            .heightIn(min = 50.dp)
            .anuarioFocusBorder(RoundedCornerShape(AnuarioRadius.md)),
        shape = RoundedCornerShape(AnuarioRadius.md),
        color = if (enabled) AnuarioColors.Verde else AnuarioColors.Verde.copy(alpha = 0.38f),
        border = if (enabled) {
            BorderStroke(AnuarioStroke.hairline, AnuarioColors.Dorado.copy(alpha = 0.40f))
        } else {
            null
        },
        shadowElevation = if (enabled) AnuarioElevation.card else AnuarioElevation.none,
        onClick = onClick,
        enabled = enabled
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (enabled) AnuarioColors.Dorado else AnuarioColors.Pergamino.copy(alpha = 0.7f),
                    modifier = Modifier.size(18.dp)
                )
                Box(Modifier.width(8.dp))
            }
            Text(
                text = text,
                color = AnuarioColors.Pergamino,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = if (LocalDensity.current.fontScale >= 1.5f) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Botón secundario: pergamino elevado con borde dorado nítido y texto verde profundo. */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    iconTint: Color = AnuarioColors.Verde
) {
    Surface(
        modifier = modifier
            .heightIn(min = 50.dp)
            .anuarioFocusBorder(RoundedCornerShape(AnuarioRadius.md)),
        shape = RoundedCornerShape(AnuarioRadius.md),
        color = if (enabled) AnuarioColors.TarjetaElevada else AnuarioColors.TarjetaAlt,
        border = BorderStroke(
            AnuarioStroke.hairline,
            if (enabled) AnuarioColors.Dorado else AnuarioColors.BordeTarjeta
        ),
        onClick = onClick,
        enabled = enabled
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (enabled) iconTint else iconTint.copy(alpha = 0.45f),
                    modifier = Modifier.size(18.dp)
                )
                Box(Modifier.width(8.dp))
            }
            Text(
                text = text,
                color = if (enabled) AnuarioColors.Verde else AnuarioColors.TintaTerciaria,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = if (LocalDensity.current.fontScale >= 1.5f) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Botón de acento granate (detener grabación / cancelar subida), contraste 9,4:1. */
@Composable
fun DangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    Surface(
        modifier = modifier
            .heightIn(min = 50.dp)
            .anuarioFocusBorder(RoundedCornerShape(AnuarioRadius.md)),
        shape = RoundedCornerShape(AnuarioRadius.md),
        color = if (enabled) AnuarioColors.Error else AnuarioColors.Error.copy(alpha = 0.38f),
        shadowElevation = if (enabled) AnuarioElevation.card else AnuarioElevation.none,
        onClick = onClick,
        enabled = enabled
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = AnuarioColors.Pergamino,
                    modifier = Modifier.size(18.dp)
                )
                Box(Modifier.width(8.dp))
            }
            Text(
                text = text,
                color = AnuarioColors.Pergamino,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = if (LocalDensity.current.fontScale >= 1.5f) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Baldosa de acción rápida en la Ficha (Autorretrato / Vídeo / GPS).
 *
 * Muestra opcionalmente una insignia discreta de completado si el personaje ya tiene ese
 * recurso registrado, dando lectura inmediata del estado de la ficha.
 */
@Composable
fun ActionTile(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    completed: Boolean = false
) {
    Surface(
        modifier = modifier
            .heightIn(min = 88.dp)
            .anuarioFocusBorder(RoundedCornerShape(AnuarioRadius.md), AnuarioColors.DoradoOscuro)
            .accessibleFieldSemantics(
                label = label,
                stateDescription = if (completed) stringResource(R.string.media_completed_cd) else null
            ),
        shape = RoundedCornerShape(AnuarioRadius.md),
        color = AnuarioColors.TarjetaElevada,
        border = BorderStroke(
            AnuarioStroke.hairline,
            if (completed) AnuarioColors.Verde.copy(alpha = 0.45f) else AnuarioColors.BordeFuerte
        ),
        shadowElevation = AnuarioElevation.card,
        onClick = onClick
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (completed) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(AnuarioColors.Verde),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = AnuarioColors.Pergamino,
                        modifier = Modifier.size(11.dp)
                    )
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(AnuarioRadius.sm))
                        .background(
                            if (completed) AnuarioColors.VerdeFondo
                            else AnuarioColors.Verde.copy(alpha = 0.08f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = AnuarioColors.Verde,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = label,
                    color = AnuarioColors.Tinta,
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = if (LocalDensity.current.fontScale >= 1.5f) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clearAndSetSemantics {}.padding(top = 8.dp)
                )
            }
        }
    }
}

/**
 * Control segmentado en pista de pergamino cálido con segmentos ≥ 48 dp y `selectableGroup`.
 */
data class SegmentOption<T>(
    val value: T,
    val label: String,
    val icon: ImageVector? = null
)

/** Selector de una opción entre varias. */
@Composable
fun <T> SegmentedControl(
    options: List<SegmentOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    role: Role = Role.Tab,
    enabled: Boolean = true
) {
    val colorAnimation = if (rememberReducedMotion()) snap<Color>() else spring<Color>()
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AnuarioRadius.md),
        color = AnuarioColors.TarjetaAlt,
        border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.BordeTarjeta)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEach { option ->
                val active = option.value == selected
                val bg by animateColorAsState(
                    targetValue = if (active) AnuarioColors.Verde else Color.Transparent,
                    animationSpec = colorAnimation,
                    label = "segmentBg"
                )
                val fg by animateColorAsState(
                    targetValue = if (active) AnuarioColors.Pergamino else AnuarioColors.Tinta,
                    animationSpec = colorAnimation,
                    label = "segmentFg"
                )
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(AnuarioRadius.sm))
                        .anuarioFocusBorder(RoundedCornerShape(AnuarioRadius.sm))
                        .selectable(
                            selected = active,
                            enabled = enabled,
                            role = role,
                            onClick = { onSelect(option.value) }
                        ),
                    shape = RoundedCornerShape(AnuarioRadius.sm),
                    color = bg,
                    shadowElevation = if (active) AnuarioElevation.card else AnuarioElevation.none
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (option.icon != null) {
                            Icon(
                                imageVector = option.icon,
                                contentDescription = null,
                                tint = if (active) AnuarioColors.Dorado else AnuarioColors.Verde,
                                modifier = Modifier.size(17.dp)
                            )
                            Box(Modifier.width(6.dp))
                        }
                        Text(
                            text = option.label,
                            color = fg,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = if (LocalDensity.current.fontScale >= 1.5f) Int.MAX_VALUE else 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/** Mantiene las acciones en una fila con texto normal y las apila con texto grande. */
@Composable
fun ActionButtonRow(
    spacing: Dp = 10.dp,
    content: @Composable (Modifier) -> Unit
) {
    if (LocalDensity.current.fontScale >= 1.5f) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing)) {
            content(Modifier.fillMaxWidth())
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
            content(Modifier.weight(1f))
        }
    }
}
