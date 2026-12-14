package com.protocolcoffi.anuario.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.data.Personaje
import com.protocolcoffi.anuario.ui.HouseFilter
import com.protocolcoffi.anuario.ui.components.EmptyState
import com.protocolcoffi.anuario.ui.components.ErrorPanel
import com.protocolcoffi.anuario.ui.components.HouseBadge
import com.protocolcoffi.anuario.ui.components.HouseDot
import com.protocolcoffi.anuario.ui.components.PortraitThumb
import com.protocolcoffi.anuario.ui.components.SearchField
import com.protocolcoffi.anuario.ui.components.SecondaryButton
import com.protocolcoffi.anuario.ui.state.AppState
import com.protocolcoffi.anuario.ui.theme.AnuarioColors

/**
 * Anuario: búsqueda por nombre/alias, filtro por casa y tarjetas de personaje.
 *
 * El contador es una región viva (`liveRegion`) para que TalkBack anuncie cuántos
 * resultados han aparecido tras cada búsqueda, y el pie permite pedir la página siguiente
 * sin perder las tarjetas ya cargadas.
 */
@Composable
fun AnuarioScreen(
    state: AppState,
    onQueryChange: (String) -> Unit,
    onHouseChange: (String?) -> Unit,
    onLoadMore: () -> Unit,
    onSelect: (String) -> Unit,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(AnuarioColors.Pergamino),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "search") {
            SearchField(value = state.query, onValueChange = onQueryChange)
        }

        item(key = "houses") {
            HouseFilterRow(selected = state.house, onSelect = onHouseChange)
        }

        item(key = "count") {
            Text(
                text = stringResource(
                    R.string.results_count,
                    state.characters.size,
                    state.total,
                    state.page,
                    state.size
                ),
                fontSize = 12.sp,
                color = AnuarioColors.Tinta.copy(alpha = 0.7f),
                modifier = Modifier
                    .padding(horizontal = 2.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
        }

        state.error?.let { error ->
            item(key = "error") {
                ErrorPanel(
                    error = error,
                    onRetry = onRetry,
                    onOpenSettings = onOpenSettings
                )
            }
        }

        if (state.loading && state.error == null) {
            item(key = "loading") {
                Text(
                    text = stringResource(R.string.loading_label),
                    fontSize = 12.sp,
                    color = AnuarioColors.Verde,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }
            items(3, key = { "skeleton-$it" }) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 88.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AnuarioColors.TarjetaAlt)
                        .border(
                            1.dp,
                            AnuarioColors.Dorado.copy(alpha = 0.35f),
                            RoundedCornerShape(12.dp)
                        )
                )
            }
        }

        if (!state.loading && state.error == null && state.characters.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    title = stringResource(R.string.empty_title),
                    body = stringResource(R.string.empty_body),
                    actionLabel = stringResource(R.string.clear_filters),
                    onAction = {
                        onQueryChange("")
                        onHouseChange(null)
                    }
                )
            }
        }

        if (!state.loading && state.error == null && state.characters.isNotEmpty()) {
            items(state.characters, key = { it.slug }) { personaje ->
                CharacterCard(
                    personaje = personaje,
                    onSelect = { onSelect(personaje.slug) }
                )
            }

            if (state.hasMore) {
                item(key = "more") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryButton(
                            text = stringResource(
                                R.string.load_more,
                                state.total - state.characters.size
                            ),
                            onClick = onLoadMore,
                            enabled = !state.loadingMore,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (state.loadingMore) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    color = AnuarioColors.Verde,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Fila de chips de casa con estado de selección anunciado a TalkBack. */
@Composable
private fun HouseFilterRow(selected: String?, onSelect: (String?) -> Unit) {
    val groupDescription = stringResource(R.string.filter_houses)
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.semantics { contentDescription = groupDescription }
    ) {
        items(HouseFilter.all) { filter ->
            val active = if (filter.value == null) selected == null else selected == filter.value
            val label = when (filter.value) {
                null -> stringResource(R.string.house_all)
                HouseFilter.NONE -> stringResource(R.string.house_none)
                else -> filter.value
            }
            val background by animateColorAsState(
                targetValue = if (active) AnuarioColors.Verde else AnuarioColors.Tarjeta,
                label = "houseChipBackground"
            )
            val contentColor by animateColorAsState(
                targetValue = if (active) AnuarioColors.Pergamino else AnuarioColors.Tinta,
                label = "houseChipContent"
            )

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = background,
                border = BorderStroke(
                    1.dp,
                    if (active) AnuarioColors.Verde else AnuarioColors.Dorado.copy(alpha = 0.45f)
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 44.dp)
                    .selectable(
                        selected = active,
                        role = Role.RadioButton,
                        onClick = { onSelect(filter.value) }
                    )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (filter.value != null && filter.value != HouseFilter.NONE) {
                        HouseDot(casa = filter.value)
                    }
                    Text(
                        text = label,
                        color = contentColor,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Tarjeta de personaje.
 *
 * Mantiene todo el texto como descendiente semántico (TalkBack lee nombre, casa, rol y
 * medios) y añade la etiqueta de acción «abrir ficha» sin sustituir el contenido.
 */
@Composable
private fun CharacterCard(personaje: Personaje, onSelect: () -> Unit) {
    val openLabel = stringResource(R.string.character_open_cd, personaje.nombre)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 88.dp)
            .clickable(
                role = Role.Button,
                onClickLabel = openLabel,
                onClick = onSelect
            ),
        shape = RoundedCornerShape(12.dp),
        color = AnuarioColors.Tarjeta,
        border = BorderStroke(1.dp, AnuarioColors.Dorado.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier.padding(11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            PortraitThumb(personaje = personaje)

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = personaje.nombre,
                    color = AnuarioColors.Tinta,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    HouseBadge(casa = personaje.casa)
                    Text(
                        text = personaje.rol ?: stringResource(R.string.meta_no_data),
                        color = AnuarioColors.Tinta.copy(alpha = 0.75f),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        Icons.Filled.PhotoCamera,
                        contentDescription = null,
                        tint = AnuarioColors.Tinta.copy(alpha = 0.7f),
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = if (personaje.tieneRetrato) {
                            stringResource(R.string.meta_portrait)
                        } else {
                            stringResource(R.string.meta_no_data)
                        },
                        fontSize = 11.sp,
                        color = AnuarioColors.Tinta.copy(alpha = 0.7f)
                    )
                    Text("·", fontSize = 11.sp, color = AnuarioColors.Tinta.copy(alpha = 0.5f))
                    Icon(
                        Icons.Filled.Videocam,
                        contentDescription = null,
                        tint = AnuarioColors.Tinta.copy(alpha = 0.7f),
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = personaje.videoDuracionS?.let {
                            stringResource(R.string.meta_video_seconds, it)
                        } ?: stringResource(R.string.meta_no_data),
                        fontSize = 11.sp,
                        color = AnuarioColors.Tinta.copy(alpha = 0.7f)
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        Icons.Filled.Place,
                        contentDescription = null,
                        tint = AnuarioColors.Tinta.copy(alpha = 0.7f),
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = personaje.ubicacion?.nombreLugar
                            ?: stringResource(R.string.meta_no_data),
                        fontSize = 11.sp,
                        color = AnuarioColors.Tinta.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = AnuarioColors.Dorado,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
