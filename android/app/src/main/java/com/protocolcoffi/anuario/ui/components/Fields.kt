package com.protocolcoffi.anuario.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.data.Personaje
import com.protocolcoffi.anuario.ui.a11y.accessibleFieldSemantics
import com.protocolcoffi.anuario.ui.a11y.anuarioFocusBorder
import com.protocolcoffi.anuario.ui.a11y.rememberReducedMotion
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import com.protocolcoffi.anuario.ui.theme.AnuarioElevation
import com.protocolcoffi.anuario.ui.theme.AnuarioRadius
import com.protocolcoffi.anuario.ui.theme.AnuarioStroke
import com.protocolcoffi.anuario.ui.theme.InterFontFamily

/** Etiqueta de campo editorial: verde profundo, 13 sp SemiBold, con dato auxiliar opcional. */
@Composable
fun FieldLabel(
    text: String,
    modifier: Modifier = Modifier,
    trailingText: String? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            color = AnuarioColors.Verde,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = if (LocalDensity.current.fontScale >= 1.5f) Int.MAX_VALUE else 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        if (!trailingText.isNullOrBlank()) {
            Text(
                text = trailingText,
                color = AnuarioColors.TintaTerciaria,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

/**
 * Campo de texto editorial con borde de foco animado en dorado (2 dp), contraste AA en
 * placeholder/texto y soporte semántico de etiqueta y error para TalkBack.
 */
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
    imeAction: ImeAction = ImeAction.Done,
    isError: Boolean = false,
    contentDescriptionLabel: String? = null,
    errorDescription: String? = null,
    tabularDigits: Boolean = false,
    onImeAction: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val focusManager = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }

    val borderColor by animateColorAsState(
        targetValue = when {
            isError -> AnuarioColors.Error
            focused -> AnuarioColors.Dorado
            else -> AnuarioColors.BordeFuerte
        },
        animationSpec = if (rememberReducedMotion()) snap<Color>() else spring<Color>(),
        label = "fieldBorderColor"
    )
    val borderWidth = if (focused || isError) AnuarioStroke.focus else AnuarioStroke.hairline

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AnuarioRadius.md),
        color = if (enabled) AnuarioColors.TarjetaElevada else AnuarioColors.TarjetaAlt,
        border = BorderStroke(borderWidth, borderColor)
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 52.dp)
                .padding(start = 14.dp, end = if (trailing != null) 4.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1f)) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(
                        text = placeholder,
                        modifier = Modifier.clearAndSetSemantics {},
                        color = AnuarioColors.TintaTerciaria,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = enabled,
                    singleLine = singleLine,
                    textStyle = TextStyle(
                        fontFamily = InterFontFamily,
                        color = AnuarioColors.Tinta,
                        fontSize = 15.sp,
                        fontFeatureSettings = if (tabularDigits) "tnum" else null
                    ),
                    cursorBrush = SolidColor(AnuarioColors.Verde),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = keyboardType,
                        imeAction = imeAction
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { onImeAction?.invoke() ?: focusManager.clearFocus() },
                        onNext = { onImeAction?.invoke() ?: focusManager.clearFocus() },
                        onSearch = { onImeAction?.invoke() ?: focusManager.clearFocus() },
                        onGo = { onImeAction?.invoke() ?: focusManager.clearFocus() }
                    ),
                    visualTransformation = visualTransformation,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focused = it.isFocused }
                        .accessibleFieldSemantics(
                            label = contentDescriptionLabel ?: placeholder,
                            error = errorDescription?.takeIf { isError }
                        )
                )
            }
            if (trailing != null) trailing()
        }
    }
}

/** Barra de búsqueda elevada del anuario con borde de foco dorado y borrado rápido. */
@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val hint = stringResource(R.string.search_hint)
    val focusManager = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }

    val borderColor by animateColorAsState(
        targetValue = if (focused) AnuarioColors.Dorado else AnuarioColors.BordeFuerte,
        animationSpec = if (rememberReducedMotion()) snap<Color>() else spring<Color>(),
        label = "searchBorderColor"
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AnuarioRadius.lg),
        color = AnuarioColors.TarjetaElevada,
        border = BorderStroke(
            if (focused) AnuarioStroke.focus else AnuarioStroke.hairline,
            borderColor
        ),
        shadowElevation = AnuarioElevation.card
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 52.dp)
                .padding(start = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = null,
                tint = if (focused) AnuarioColors.Verde else AnuarioColors.DoradoOscuro,
                modifier = Modifier.size(20.dp)
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 10.dp)
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = hint,
                        modifier = Modifier.clearAndSetSemantics {},
                        fontSize = 15.sp,
                        color = AnuarioColors.TintaTerciaria,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        fontFamily = InterFontFamily,
                        color = AnuarioColors.Tinta,
                        fontSize = 15.sp
                    ),
                    cursorBrush = SolidColor(AnuarioColors.Verde),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = { focusManager.clearFocus() }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focused = it.isFocused }
                        .accessibleFieldSemantics(hint)
                )
            }
            if (value.isNotEmpty()) {
                ClearIconButton(onClick = { onValueChange("") })
            } else {
                Box(Modifier.width(10.dp))
            }
        }
    }
}

/**
 * Selector de personaje destino. Delega en [CharacterPickerSheet] manteniendo la firma
 * retrocompatible para todas las pantallas de captura.
 */
@Composable
fun CharacterPicker(
    characters: List<Personaje>,
    selectedSlug: String?,
    onSelect: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    onSearchQueryChange: ((String) -> Unit)? = null,
    loading: Boolean = false
) {
    CharacterPickerSheet(
        characters = characters,
        selectedSlug = selectedSlug,
        onSelect = onSelect,
        label = label,
        modifier = modifier,
        onSearchQueryChange = onSearchQueryChange,
        loading = loading
    )
}

/** Botón de borrar búsqueda, con área táctil garantizada de 48 dp. */
@Composable
fun ClearIconButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(
        onClick = onClick,
        modifier = modifier.anuarioFocusBorder(CircleShape, AnuarioColors.DoradoOscuro)
            .accessibleFieldSemantics(stringResource(R.string.search_clear))
    ) {
        Icon(
            imageVector = Icons.Filled.Close,
            contentDescription = null,
            tint = AnuarioColors.TintaSecundaria,
            modifier = Modifier.size(18.dp)
        )
    }
}

/** Indicador geométrico de color de una casa. */
@Composable
fun HouseDot(casa: String?, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(10.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(AnuarioColors.casaFondo(casa))
            .border(0.75.dp, AnuarioColors.casaBorde(casa), RoundedCornerShape(3.dp))
    )
}
