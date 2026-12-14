package com.protocolcoffi.anuario.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.ui.state.AppError
import com.protocolcoffi.anuario.ui.theme.AnuarioColors

/** Tarjeta base de contenido: fondo pergamino claro, borde dorado tenue y 12 dp de radio. */
@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    borderColor: Color = AnuarioColors.Dorado.copy(alpha = 0.45f),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = AnuarioColors.Tarjeta,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

/** Insignia de casa: fondo y texto con contraste comprobado en las cinco variantes. */
@Composable
fun HouseBadge(casa: String?, modifier: Modifier = Modifier) {
    val label = casa ?: stringResource(R.string.house_none)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(4.dp),
        color = AnuarioColors.casaFondo(casa)
    ) {
        Text(
            text = label,
            color = AnuarioColors.casaTexto(casa),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

/**
 * Panel de error con la traza del contrato (`code` + `request_id`).
 *
 * Si el error es de token ofrece ir directo a Ajustes; si es de red, permite reintentar
 * o revisar la URL. Nunca deja al usuario sin una acción posible.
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
        shape = RoundedCornerShape(12.dp),
        color = AnuarioColors.Tarjeta,
        border = BorderStroke(2.dp, AnuarioColors.Error)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = AnuarioColors.Error,
                    modifier = Modifier.size(20.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(body, fontSize = 13.sp, color = AnuarioColors.Tinta.copy(alpha = 0.8f))
                    Text(trace, fontSize = 11.sp, color = AnuarioColors.Error)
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

/** Panel de permiso denegado o pendiente, con acción primaria y salida alternativa. */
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
        shape = RoundedCornerShape(12.dp),
        color = AnuarioColors.Tarjeta,
        border = BorderStroke(2.dp, AnuarioColors.Dorado)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = null,
                    tint = AnuarioColors.Verde,
                    modifier = Modifier.size(20.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(body, fontSize = 12.sp, color = AnuarioColors.Tinta.copy(alpha = 0.8f))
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

/** Estado vacío reutilizable (sin datos, sin resultados, sin conexión). */
@Composable
fun EmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    SectionCard(modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = body,
                fontSize = 13.sp,
                color = AnuarioColors.Tinta.copy(alpha = 0.75f)
            )
            if (actionLabel != null && onAction != null) {
                PrimaryButton(text = actionLabel, onClick = onAction)
            }
        }
    }
}
