package com.protocolcoffi.anuario.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UnfoldMore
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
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
import com.protocolcoffi.anuario.ui.theme.AnuarioColors

/** Etiqueta de campo: verde, 12 sp y semibold, igual en todas las pantallas. */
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

/**
 * Campo de texto base de la app.
 *
 * Envuelve `BasicTextField` para mantener el estilo del prototipo y añade lo que faltaba:
 * acción de teclado que cierra el teclado, alto mínimo de 48 dp y estado deshabilitado.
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
    trailing: (@Composable () -> Unit)? = null
) {
    val focusManager = LocalFocusManager.current

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = if (enabled) AnuarioColors.Tarjeta else AnuarioColors.TarjetaAlt,
        border = BorderStroke(1.dp, AnuarioColors.Dorado.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1f)) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(
                        text = placeholder,
                        color = AnuarioColors.Tinta.copy(alpha = 0.45f),
                        fontSize = 14.sp,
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
                        color = AnuarioColors.Tinta,
                        fontSize = 14.sp
                    ),
                    cursorBrush = SolidColor(AnuarioColors.Verde),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = keyboardType,
                        imeAction = imeAction
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { focusManager.clearFocus() },
                        onSearch = { focusManager.clearFocus() },
                        onGo = { focusManager.clearFocus() }
                    ),
                    visualTransformation = visualTransformation,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (trailing != null) trailing()
        }
    }
}

/** Campo de búsqueda del anuario, con lupa y borrado contextual. */
@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val hint = stringResource(R.string.search_hint)
    val focusManager = LocalFocusManager.current

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = AnuarioColors.Tarjeta,
        border = BorderStroke(1.dp, AnuarioColors.Dorado.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = null,
                tint = AnuarioColors.Tinta.copy(alpha = 0.6f),
                modifier = Modifier.size(17.dp)
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 9.dp)
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = hint,
                        fontSize = 15.sp,
                        color = AnuarioColors.Tinta.copy(alpha = 0.5f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = TextStyle(color = AnuarioColors.Tinta, fontSize = 15.sp),
                    cursorBrush = SolidColor(AnuarioColors.Dorado),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = { focusManager.clearFocus() }
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (value.isNotEmpty()) {
                ClearIconButton(onClick = { onValueChange("") })
            } else {
                Box(Modifier.width(6.dp))
            }
        }
    }
}

/**
 * Selector de personaje destino.
 *
 * Compartido por autorretrato, vídeo y GPS. Usa un desplegable Material para que la lista
 * completa sea navegable con TalkBack (antes era una lista larga cortada a una línea).
 */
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
    val emptyLabel = stringResource(R.string.meta_no_data)
    val noneLabel = stringResource(R.string.house_none)

    fun displayName(personaje: Personaje) =
        "${personaje.nombre} (${personaje.casa ?: noneLabel})"

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FieldLabel(label)
        Box {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = AnuarioColors.Tarjeta,
                border = BorderStroke(1.dp, AnuarioColors.Dorado.copy(alpha = 0.6f)),
                onClick = { if (characters.isNotEmpty()) expanded = true },
                enabled = characters.isNotEmpty()
            ) {
                Row(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = selected?.let(::displayName) ?: emptyLabel,
                        color = AnuarioColors.Tinta,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Filled.UnfoldMore,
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
                            Text(displayName(personaje), fontSize = 14.sp)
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

/** Botón de borrar búsqueda, con área táctil táctil de 48 dp. */
@Composable
fun ClearIconButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier) {
        Icon(
            imageVector = Icons.Filled.Close,
            contentDescription = stringResource(R.string.search_clear),
            tint = AnuarioColors.Tinta.copy(alpha = 0.7f),
            modifier = Modifier.size(16.dp)
        )
    }
}

/** Círculo de color de una casa, reutilizado por los filtros. */
@Composable
fun HouseDot(casa: String?, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(9.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(AnuarioColors.casaFondo(casa))
            .border(0.5.dp, AnuarioColors.Tinta.copy(alpha = 0.2f), RoundedCornerShape(2.dp))
    )
}
