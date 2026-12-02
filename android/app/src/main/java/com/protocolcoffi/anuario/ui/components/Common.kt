package com.protocolcoffi.anuario.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.data.Personaje
import com.protocolcoffi.anuario.ui.AppError
import com.protocolcoffi.anuario.ui.theme.AnuarioColors

enum class TabId { ANUARIO, RETRATO, VIDEO, GPS }

@Composable
fun AnuarioTopBar(
    title: String,
    languageTag: String,
    onBack: (() -> Unit)? = null,
    onSettings: (() -> Unit)? = null,
    onToggleLanguage: () -> Unit
) {
    Surface(color = AnuarioColors.Verde) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .heightIn(min = 56.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = AnuarioColors.Pergamino,
                        modifier = Modifier.size(22.dp)
                    )
                }
            } else {
                Box(Modifier.width(8.dp))
            }

            Text(
                text = title,
                color = AnuarioColors.Pergamino,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.2).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = if (onBack != null) 4.dp else 6.dp)
            )

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .border(1.dp, AnuarioColors.Dorado, RoundedCornerShape(6.dp))
                    .clickable(onClick = onToggleLanguage)
                    .padding(horizontal = 9.dp, vertical = 3.dp)
            ) {
                Text(
                    text = languageTag.uppercase(),
                    color = AnuarioColors.Pergamino,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp
                )
            }

            if (onSettings != null) {
                IconButton(onClick = onSettings) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = stringResource(R.string.action_settings),
                        tint = AnuarioColors.Pergamino,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun BottomNav(current: TabId, onSelect: (TabId) -> Unit) {
    Surface(color = AnuarioColors.Tarjeta) {
        Column {
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 1.dp)
                    .background(AnuarioColors.Dorado.copy(alpha = 0.45f))
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(vertical = 4.dp)
            ) {
                BottomItem(
                    tab = TabId.ANUARIO,
                    label = stringResource(R.string.tab_anuario),
                    icon = Icons.Filled.MenuBook,
                    iconOutline = Icons.Outlined.MenuBook,
                    current = current,
                    onSelect = onSelect
                )
                BottomItem(
                    tab = TabId.RETRATO,
                    label = stringResource(R.string.tab_retrato),
                    icon = Icons.Filled.PhotoCamera,
                    iconOutline = Icons.Outlined.PhotoCamera,
                    current = current,
                    onSelect = onSelect
                )
                BottomItem(
                    tab = TabId.VIDEO,
                    label = stringResource(R.string.tab_video),
                    icon = Icons.Filled.Videocam,
                    iconOutline = Icons.Outlined.Videocam,
                    current = current,
                    onSelect = onSelect
                )
                BottomItem(
                    tab = TabId.GPS,
                    label = stringResource(R.string.tab_gps),
                    icon = Icons.Filled.Place,
                    iconOutline = Icons.Outlined.Place,
                    current = current,
                    onSelect = onSelect
                )
            }
        }
    }
}

@Composable
private fun RowScope.BottomItem(
    tab: TabId,
    label: String,
    icon: ImageVector,
    iconOutline: ImageVector,
    current: TabId,
    onSelect: (TabId) -> Unit
) {
    val active = tab == current
    Column(
        modifier = Modifier
            .weight(1f)
            .clickable { onSelect(tab) }
            .padding(top = 5.dp, bottom = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(if (active) AnuarioColors.Verde else Color.Transparent)
                .padding(horizontal = 17.dp, vertical = 4.dp)
        ) {
            Icon(
                imageVector = if (active) icon else iconOutline,
                contentDescription = null,
                tint = if (active) AnuarioColors.Pergamino else AnuarioColors.Tinta.copy(alpha = 0.72f),
                modifier = Modifier.size(20.dp)
            )
        }
        Text(
            text = label,
            color = if (active) AnuarioColors.Verde else AnuarioColors.Tinta.copy(alpha = 0.72f),
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@Composable
fun HouseBadge(casa: String?, modifier: Modifier = Modifier) {
    val label = casa ?: stringResource(R.string.house_none)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(AnuarioColors.casaFondo(casa))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            text = label,
            color = AnuarioColors.casaTexto(casa),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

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
        border = androidx.compose.foundation.BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

@Composable
fun FieldLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = AnuarioColors.Verde,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier
    )
}

@Composable
fun AnuarioTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String = "",
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = AnuarioColors.Tarjeta,
        border = androidx.compose.foundation.BorderStroke(1.dp, AnuarioColors.Dorado.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1f)) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = AnuarioColors.Tinta.copy(alpha = 0.45f),
                        fontSize = 14.sp
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = enabled,
                    singleLine = singleLine,
                    textStyle = TextStyle(
                        color = AnuarioColors.Tinta,
                        fontSize = 14.sp
                    ),
                    cursorBrush = SolidColor(AnuarioColors.Verde),
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                    visualTransformation = visualTransformation,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (trailing != null) trailing()
        }
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    Surface(
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(10.dp),
        color = if (enabled) AnuarioColors.Verde else AnuarioColors.Verde.copy(alpha = 0.4f),
        onClick = onClick,
        enabled = enabled
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = AnuarioColors.Dorado,
                    modifier = Modifier
                        .size(17.dp)
                        .padding(end = 0.dp)
                )
                Box(Modifier.width(6.dp))
            }
            Text(
                text = text,
                color = AnuarioColors.Pergamino,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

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
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(10.dp),
        color = AnuarioColors.Tarjeta,
        border = androidx.compose.foundation.BorderStroke(1.dp, AnuarioColors.Dorado),
        onClick = onClick,
        enabled = enabled
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(17.dp)
                )
                Box(Modifier.width(6.dp))
            }
            Text(
                text = text,
                color = AnuarioColors.Verde,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun CharacterPicker(
    characters: List<Personaje>,
    selectedSlug: String?,
    onSelect: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = characters.firstOrNull { it.slug == selectedSlug } ?: characters.firstOrNull()
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FieldLabel(label)
        Box {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = AnuarioColors.Tarjeta,
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    AnuarioColors.Dorado.copy(alpha = 0.6f)
                ),
                onClick = { expanded = true }
            ) {
                Row(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = selected?.let { personaje ->
                            "${personaje.nombre} (${personaje.casa ?: stringResource(R.string.house_none)})"
                        } ?: "—",
                        color = AnuarioColors.Tinta,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = AnuarioColors.Dorado,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                characters.forEach { personaje ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                "${personaje.nombre} (${personaje.casa ?: stringResource(R.string.house_none)})",
                                fontSize = 14.sp
                            )
                        },
                        onClick = {
                            expanded = false
                            onSelect(personaje.slug)
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun ErrorPanel(
    error: AppError,
    onRetry: () -> Unit,
    onOpenSettings: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isToken = error.code == "UNAUTHORIZED" || error.httpStatus == 401
    val isNetwork = error.code == "NETWORK_UNAVAILABLE" || error.httpStatus == 0
    val title = when {
        isToken -> stringResource(R.string.error_token_title)
        isNetwork -> stringResource(R.string.error_network_title)
        else -> stringResource(R.string.error_generic_title)
    }
    val body = when {
        isToken -> stringResource(R.string.error_token_body)
        isNetwork -> stringResource(R.string.error_network_body)
        else -> stringResource(R.string.error_generic_body)
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = AnuarioColors.Tarjeta,
        border = androidx.compose.foundation.BorderStroke(2.dp, AnuarioColors.Error)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = AnuarioColors.Error,
                    modifier = Modifier.size(20.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(body, fontSize = 13.sp, color = AnuarioColors.Tinta.copy(alpha = 0.8f))
                    Text(
                        text = stringResource(
                            R.string.error_code_line,
                            error.code,
                            error.requestId ?: "sin request_id"
                        ),
                        fontSize = 11.sp,
                        color = AnuarioColors.Error
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isToken && onOpenSettings != null) {
                    PrimaryButton(
                        text = stringResource(R.string.open_settings),
                        icon = Icons.Filled.Settings,
                        onClick = onOpenSettings
                    )
                } else {
                    PrimaryButton(
                        text = stringResource(R.string.retry),
                        icon = Icons.Filled.Refresh,
                        onClick = onRetry
                    )
                }
            }
        }
    }
}

@Composable
fun PermissionPanel(
    title: String,
    body: String,
    primaryLabel: String,
    onPrimary: () -> Unit,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = AnuarioColors.Tarjeta,
        border = androidx.compose.foundation.BorderStroke(2.dp, AnuarioColors.Dorado)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(
                    imageVector = Icons.Filled.Warning,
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
                PrimaryButton(text = primaryLabel, onClick = onPrimary)
                if (secondaryLabel != null && onSecondary != null) {
                    SecondaryButton(text = secondaryLabel, onClick = onSecondary)
                }
            }
        }
    }
}

/** Borde discontinuo dorado del recorte 1:1. */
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

@Composable
fun ClearIconButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier.size(40.dp)) {
        Icon(
            imageVector = Icons.Filled.Close,
            contentDescription = stringResource(R.string.search_clear),
            tint = AnuarioColors.Tinta.copy(alpha = 0.7f),
            modifier = Modifier.size(16.dp)
        )
    }
}
