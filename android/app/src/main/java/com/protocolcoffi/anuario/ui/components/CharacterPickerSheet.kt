package com.protocolcoffi.anuario.ui.components

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.data.AnuarioApi
import com.protocolcoffi.anuario.data.Personaje
import com.protocolcoffi.anuario.ui.a11y.accessibleFieldSemantics
import com.protocolcoffi.anuario.ui.a11y.anuarioFocusBorder
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import com.protocolcoffi.anuario.ui.theme.AnuarioElevation
import com.protocolcoffi.anuario.ui.theme.AnuarioRadius
import com.protocolcoffi.anuario.ui.theme.AnuarioStroke

/**
 * Selector de personaje destino con `ModalBottomSheet` y buscador integrado.
 *
 * Sustituye el `DropdownMenu` clásico por una experiencia de producto capaz de manejar
 * cientos de personajes de PotterDB con miniatura, escudo de casa y navegación táctil ≥ 48 dp.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CharacterPickerSheet(
    characters: List<Personaje>,
    selectedSlug: String?,
    onSelect: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    onSearchQueryChange: ((String) -> Unit)? = null,
    loading: Boolean = false
) {
    var open by remember { mutableStateOf(false) }
    var localQuery by remember { mutableStateOf("") }
    val matching = characters.firstOrNull { it.slug == selectedSlug }
    var lastSelected by remember(selectedSlug) { mutableStateOf(matching) }
    LaunchedEffect(matching) {
        if (matching != null) lastSelected = matching
    }
    val selected = matching ?: lastSelected ?: characters.firstOrNull()?.takeIf { selectedSlug == null }
    val emptyLabel = stringResource(R.string.meta_no_data)
    val noneLabel = stringResource(R.string.house_none)
    val scale = LocalDensity.current.fontScale
    val currentSelection = selected?.let { "${it.nombre}, ${it.casa ?: noneLabel}" } ?: emptyLabel
    /** Cierra el selector con su animación. */
    fun closePicker() {
        open = false
        localQuery = ""
        onSearchQueryChange?.invoke("")
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        FieldLabel(label)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .anuarioFocusBorder(RoundedCornerShape(AnuarioRadius.md))
                .accessibleFieldSemantics(label, stateDescription = currentSelection),
            shape = RoundedCornerShape(AnuarioRadius.md),
            color = AnuarioColors.TarjetaElevada,
            border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.BordeFuerte),
            shadowElevation = AnuarioElevation.card,
            onClick = {
                localQuery = ""
                open = true
                onSearchQueryChange?.invoke("")
            },
            enabled = onSearchQueryChange != null || characters.isNotEmpty()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clearAndSetSemantics {}
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (selected != null) {
                    PortraitThumb(personaje = selected, size = 38.dp)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = selected.nombre,
                            color = AnuarioColors.Tinta,
                            fontSize = 15.sp,
                            lineHeight = 19.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = if (scale >= 1.5f) Int.MAX_VALUE else 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            HouseCrest(casa = selected.casa, size = 13.dp)
                            Text(
                                text = selected.casa ?: noneLabel,
                                color = AnuarioColors.TintaSecundaria,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                maxLines = if (scale >= 1.5f) Int.MAX_VALUE else 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else {
                    Text(
                        text = emptyLabel,
                        color = AnuarioColors.TintaTerciaria,
                        fontSize = 14.sp,
                        modifier = Modifier.weight(1f)
                    )
                }

                Icon(
                    imageVector = Icons.Filled.UnfoldMore,
                    contentDescription = null,
                    tint = AnuarioColors.DoradoOscuro,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }

    if (open) {
        val windowHeight = LocalConfiguration.current.screenHeightDp.dp
        val listMaxHeight = minOf(380.dp, windowHeight * 0.6f)
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val filtered = remember(characters, localQuery) {
            val needle = localQuery.trim()
            if (needle.isEmpty()) {
                characters
            } else {
                characters.filter { p ->
                    p.nombre.contains(needle, ignoreCase = true) ||
                        (p.casa?.contains(needle, ignoreCase = true) == true) ||
                        p.alias.any { it.contains(needle, ignoreCase = true) }
                }
            }
        }

        ModalBottomSheet(
            onDismissRequest = ::closePicker,
            sheetState = sheetState,
            containerColor = AnuarioColors.Pergamino,
            contentColor = AnuarioColors.Tinta
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = label,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = AnuarioColors.Verde,
                    modifier = Modifier.semantics { heading() }
                )

                SearchField(
                    value = localQuery,
                    onValueChange = { value ->
                        val clean = value.filter { !it.isISOControl() }
                            .take(AnuarioApi.MAX_QUERY_LENGTH)
                        localQuery = clean
                        onSearchQueryChange?.invoke(clean)
                    }
                )

                if (loading) {
                    LoadingIndicator(stringResource(R.string.loading_characters))
                } else if (filtered.isEmpty()) {
                    Text(
                        text = stringResource(R.string.empty_title),
                        color = AnuarioColors.TintaSecundaria,
                        modifier = Modifier.padding(vertical = 12.dp).semantics {
                            liveRegion = LiveRegionMode.Polite
                        }
                    )
                }

                val listState = rememberLazyListState()
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = listMaxHeight)
                        .verticalScrollbar(listState)
                        .selectableGroup(),
                    contentPadding = PaddingValues(end = 10.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { it.slug }) { personaje ->
                        val isSelected = personaje.slug == selected?.slug
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .anuarioFocusBorder(RoundedCornerShape(AnuarioRadius.md))
                                .selectable(selected = isSelected, role = Role.RadioButton) {
                                    onSelect(personaje.slug)
                                    closePicker()
                                },
                            shape = RoundedCornerShape(AnuarioRadius.md),
                            color = if (isSelected) AnuarioColors.VerdeFondo else AnuarioColors.Tarjeta,
                            border = BorderStroke(
                                if (isSelected) AnuarioStroke.accent else AnuarioStroke.hairline,
                                if (isSelected) AnuarioColors.Verde else AnuarioColors.BordeTarjeta
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                PortraitThumb(
                                    personaje = personaje,
                                    size = 40.dp,
                                    modifier = Modifier.clearAndSetSemantics {}
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = personaje.nombre,
                                        color = AnuarioColors.Tinta,
                                        fontSize = 15.sp,
                                        lineHeight = 19.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = if (scale >= 1.5f) Int.MAX_VALUE else 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        HouseCrest(casa = personaje.casa, size = 13.dp)
                                        Text(
                                            text = personaje.casa ?: noneLabel,
                                            color = AnuarioColors.TintaSecundaria,
                                            fontSize = 12.sp,
                                            lineHeight = 16.sp,
                                            maxLines = if (scale >= 1.5f) Int.MAX_VALUE else 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier.size(24.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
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
            }
        }
    }
}
