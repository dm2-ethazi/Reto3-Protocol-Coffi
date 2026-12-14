package com.protocolcoffi.anuario.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.ui.state.AppError
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import com.protocolcoffi.anuario.ui.theme.AnuarioElevation
import com.protocolcoffi.anuario.ui.theme.AnuarioRadius
import com.protocolcoffi.anuario.ui.theme.AnuarioStroke
import com.protocolcoffi.anuario.ui.theme.AnuarioTextStyles

/** Tarjeta editorial elevada sobre pergamino con filete dorado fino y radio de 14 dp. */
@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    borderColor: Color = AnuarioColors.BordeTarjeta,
    containerColor: Color = AnuarioColors.TarjetaElevada,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AnuarioRadius.md),
        color = containerColor,
        border = BorderStroke(AnuarioStroke.hairline, borderColor),
        shadowElevation = AnuarioElevation.card
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

/**
 * Insignia heráldica de casa: escudo geométrico + nombre siempre escrito con contraste AA.
 */
@Composable
fun HouseBadge(
    casa: String?,
    modifier: Modifier = Modifier,
    showCrest: Boolean = true
) {
    val label = casa ?: stringResource(R.string.house_none)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(AnuarioRadius.xs),
        color = AnuarioColors.casaFondo(casa),
        border = if (casa == null || casa == "Hufflepuff") {
            BorderStroke(AnuarioStroke.hairline, AnuarioColors.casaBorde(casa))
        } else {
            null
        }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (showCrest) {
                HouseCrest(
                    casa = casa,
                    size = 12.dp,
                    tintOverride = if (casa == "Hufflepuff" || casa == null) null else AnuarioColors.casaFondo(casa)
                )
            }
            Text(
                text = label,
                color = AnuarioColors.casaTexto(casa),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

/**
 * Panel de error editorial con la traza del contrato (`code` + `request_id`) y acciones claras.
 */
@Composable
fun ErrorPanel(
    error: AppError,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenSettings: (() -> Unit)? = null
) {
    val title = when {
        error.isAuthError -> stringResource(R.string.error_token_title)
        error.isNetworkError -> stringResource(R.string.error_network_title)
        else -> stringResource(R.string.error_generic_title)
    }
    val body = when {
        error.isAuthError -> stringResource(R.string.error_token_body)
        error.isNetworkError -> stringResource(R.string.error_network_body)
        else -> stringResource(R.string.error_generic_body)
    }
    val trace = buildString {
        append(error.code)
        append(" · ")
        append(error.requestId ?: stringResource(R.string.request_id_none))
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AnuarioRadius.md),
        color = AnuarioColors.ErrorFondo,
        border = BorderStroke(AnuarioStroke.accent, AnuarioColors.Error.copy(alpha = 0.75f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(AnuarioColors.Error.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = null,
                        tint = AnuarioColors.Error,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = AnuarioColors.Tinta,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        text = body,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = AnuarioColors.TintaSecundaria
                    )
                    Surface(
                        shape = RoundedCornerShape(AnuarioRadius.xs),
                        color = AnuarioColors.TarjetaElevada,
                        border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.Error.copy(alpha = 0.25f))
                    ) {
                        Text(
                            text = trace,
                            style = AnuarioTextStyles.TabularMeta,
                            color = AnuarioColors.Error,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (error.isAuthError && onOpenSettings != null) {
                    PrimaryButton(
                        text = stringResource(R.string.open_settings),
                        icon = Icons.Filled.Settings,
                        onClick = onOpenSettings,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    PrimaryButton(
                        text = stringResource(R.string.retry),
                        icon = Icons.Filled.Refresh,
                        onClick = onRetry,
                        modifier = Modifier.weight(1f)
                    )
                    if (onOpenSettings != null) {
                        SecondaryButton(
                            text = stringResource(R.string.open_settings),
                            icon = Icons.Filled.Settings,
                            onClick = onOpenSettings,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

/** Panel de permiso contextual con fondo dorado cálido y salida alternativa. */
@Composable
fun PermissionPanel(
    title: String,
    body: String,
    primaryLabel: String,
    onPrimary: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AnuarioRadius.md),
        color = AnuarioColors.AvisoFondo,
        border = BorderStroke(AnuarioStroke.accent, AnuarioColors.Dorado)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(AnuarioColors.Verde.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = null,
                        tint = AnuarioColors.Verde,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = AnuarioColors.Tinta,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        text = body,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = AnuarioColors.TintaSecundaria
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(
                    text = primaryLabel,
                    onClick = onPrimary,
                    modifier = Modifier.weight(1f)
                )
                if (secondaryLabel != null && onSecondary != null) {
                    SecondaryButton(
                        text = secondaryLabel,
                        onClick = onSecondary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/** Estado vacío editorial con emblema central y acción de recuperación. */
@Composable
fun EmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.AutoMirrored.Filled.MenuBook,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    SectionCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(AnuarioColors.VerdeFondo),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = AnuarioColors.Verde,
                    modifier = Modifier.size(26.dp)
                )
            }
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = AnuarioColors.Tinta,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = body,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = AnuarioColors.TintaSecundaria,
                textAlign = TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                PrimaryButton(
                    text = actionLabel,
                    onClick = onAction,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}
