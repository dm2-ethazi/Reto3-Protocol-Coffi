package com.protocolcoffi.anuario.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.ui.a11y.accessibleFieldSemantics
import com.protocolcoffi.anuario.ui.a11y.anuarioFocusBorder
import com.protocolcoffi.anuario.ui.i18n.AppLanguage
import com.protocolcoffi.anuario.ui.i18n.AppLanguages
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import com.protocolcoffi.anuario.ui.theme.AnuarioElevation
import com.protocolcoffi.anuario.ui.theme.AnuarioRadius
import com.protocolcoffi.anuario.ui.theme.AnuarioStroke

/**
 * Desplegable universal de idiomas para la cabecera superior.
 *
 * Muestra el icono universal de traducción ([Icons.Filled.Translate]), el código ISO activo
 * y la flecha desplegable con objetivo táctil ≥ 48 dp y soporte completo de TalkBack y foco.
 */
@Composable
fun TopBarLanguageDropdown(
    selectedTag: String,
    onSelectLanguage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val current = AppLanguages.byTag(selectedTag)
    val actionLabel = stringResource(R.string.language_dropdown_cd)

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(AnuarioRadius.sm))
                .background(AnuarioColors.VerdeOscuro.copy(alpha = 0.65f))
                .border(
                    AnuarioStroke.hairline,
                    AnuarioColors.Dorado.copy(alpha = 0.85f),
                    RoundedCornerShape(AnuarioRadius.sm)
                )
                .anuarioFocusBorder(RoundedCornerShape(AnuarioRadius.sm))
                .clickable(
                    role = Role.DropdownList,
                    onClickLabel = actionLabel,
                    onClick = { expanded = true }
                )
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .accessibleFieldSemantics(
                    label = actionLabel,
                    stateDescription = current.nativeName
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Translate,
                contentDescription = null,
                tint = AnuarioColors.Dorado,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = current.shortCode,
                modifier = Modifier.clearAndSetSemantics {},
                color = AnuarioColors.Pergamino,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp
            )
            Icon(
                imageVector = Icons.Filled.ArrowDropDown,
                contentDescription = null,
                tint = AnuarioColors.Pergamino,
                modifier = Modifier.size(18.dp)
            )
        }

        LanguageOptionsMenu(
            expanded = expanded,
            selected = current,
            onDismiss = { expanded = false },
            onSelect = { lang ->
                expanded = false
                onSelectLanguage(lang.tag)
            }
        )
    }
}

/**
 * Selector desplegable de ancho completo para la pantalla de Ajustes con icono universal
 * de idiomas, nombre nativo visible y accesibilidad WCAG 2.1 AA.
 */
@Composable
fun SettingsLanguageDropdown(
    selectedTag: String,
    onSelectLanguage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val current = AppLanguages.byTag(selectedTag)
    val actionLabel = stringResource(R.string.language_dropdown_cd)
    val largeText = LocalDensity.current.fontScale >= 1.5f

    Box(modifier = modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .clip(RoundedCornerShape(AnuarioRadius.md))
                .anuarioFocusBorder(RoundedCornerShape(AnuarioRadius.md))
                .clickable(
                    role = Role.DropdownList,
                    onClickLabel = actionLabel,
                    onClick = { expanded = true }
                )
                .accessibleFieldSemantics(
                    label = actionLabel,
                    stateDescription = current.nativeName
                ),
            shape = RoundedCornerShape(AnuarioRadius.md),
            color = AnuarioColors.TarjetaAlt,
            border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.BordeFuerte),
            shadowElevation = AnuarioElevation.none
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Translate,
                    contentDescription = null,
                    tint = AnuarioColors.Verde,
                    modifier = Modifier.size(20.dp)
                )
                Surface(
                    shape = RoundedCornerShape(AnuarioRadius.xs),
                    color = AnuarioColors.Verde
                ) {
                    Text(
                        text = current.shortCode,
                        color = AnuarioColors.Pergamino,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clearAndSetSemantics {}
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Text(
                    text = current.nativeName,
                    color = AnuarioColors.Tinta,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = if (largeText) Int.MAX_VALUE else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .clearAndSetSemantics {}
                )
                Icon(
                    imageVector = Icons.Filled.ArrowDropDown,
                    contentDescription = null,
                    tint = AnuarioColors.Verde,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        LanguageOptionsMenu(
            expanded = expanded,
            selected = current,
            onDismiss = { expanded = false },
            onSelect = { lang ->
                expanded = false
                onSelectLanguage(lang.tag)
            }
        )
    }
}

/** Lista desplegable con los idiomas disponibles. */
@Composable
private fun LanguageOptionsMenu(
    expanded: Boolean,
    selected: AppLanguage,
    onDismiss: () -> Unit,
    onSelect: (AppLanguage) -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier
            .widthIn(min = 230.dp, max = 300.dp)
            .heightIn(max = 380.dp)
            .background(AnuarioColors.TarjetaElevada)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup()
                .padding(vertical = 4.dp)
        ) {
            AppLanguages.all.forEach { lang ->
                val isSelected = lang.tag == selected.tag
                val selectedDesc = stringResource(R.string.language_selected_cd, lang.nativeName)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .background(if (isSelected) AnuarioColors.VerdeFondo else AnuarioColors.TarjetaElevada)
                        .anuarioFocusBorder(RoundedCornerShape(AnuarioRadius.xs))
                        .selectable(
                            selected = isSelected,
                            role = Role.RadioButton,
                            onClick = { onSelect(lang) }
                        )
                        .semantics(mergeDescendants = true) {
                            if (isSelected) stateDescription = selectedDesc
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(AnuarioRadius.xs),
                        color = if (isSelected) AnuarioColors.Verde else AnuarioColors.TarjetaAlt,
                        border = BorderStroke(
                            AnuarioStroke.hairline,
                            if (isSelected) AnuarioColors.Verde else AnuarioColors.BordeTarjeta
                        )
                    ) {
                        Text(
                            text = lang.shortCode,
                            color = if (isSelected) AnuarioColors.Pergamino else AnuarioColors.TintaSecundaria,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clearAndSetSemantics {}
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = lang.nativeName,
                        color = if (isSelected) AnuarioColors.Verde else AnuarioColors.Tinta,
                        fontSize = 14.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = AnuarioColors.Verde,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
