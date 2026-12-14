package com.protocolcoffi.anuario.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.protocolcoffi.anuario.ui.components.CharacterCardSkeleton
import com.protocolcoffi.anuario.ui.components.EmptyState
import com.protocolcoffi.anuario.ui.components.ErrorPanel
import com.protocolcoffi.anuario.ui.components.HouseBadge
import com.protocolcoffi.anuario.ui.components.HouseCrest
import com.protocolcoffi.anuario.ui.components.PortraitThumb
import com.protocolcoffi.anuario.ui.components.SearchField
import com.protocolcoffi.anuario.ui.components.SecondaryButton
import com.protocolcoffi.anuario.ui.state.AppState
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import com.protocolcoffi.anuario.ui.theme.AnuarioElevation
import com.protocolcoffi.anuario.ui.theme.AnuarioRadius
import com.protocolcoffi.anuario.ui.theme.AnuarioStroke
import com.protocolcoffi.anuario.ui.theme.AnuarioTextStyles

/**
 * Anuario: directorio editorial con búsqueda, filtro heráldico por casa y tarjetas táctiles.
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
    val showInitialSkeleton = state.loading && !state.loadingMore && state.error == null

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(AnuarioColors.Pergamino),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "search") {
            SearchField(value = state.query, onValueChange = onQueryChange)
        }

        item(key = "houses") {
            HouseFilterRow(selected = state.house, onSelect = onHouseChange)
        }

        item(key = "count") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(
                        R.string.results_count,
                        state.characters.size,
                        state.total,
                        state.page,
                        state.size
                    ),
                    style = AnuarioTextStyles.TabularMeta,
                    color = AnuarioColors.TintaSecundaria
                )
                if (state.loading && !state.loadingMore) {
                    CircularProgressIndicator(
                        color = AnuarioColors.Verde,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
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

        if (showInitialSkeleton) {
            item(key = "loading") {
                Text(
                    text = stringResource(R.string.loading_label),
                    fontSize = 13.sp,
                    color = AnuarioColors.Verde,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }
            items(4, key = { "skeleton-$it" }) {
                CharacterCardSkeleton()
            }
        }

        if (!showInitialSkeleton && state.error == null && state.characters.isEmpty()) {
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

        if (!showInitialSkeleton && state.error == null && state.characters.isNotEmpty()) {
            items(state.characters, key = { it.slug }) { personaje ->
                CharacterCard(
                    personaje = personaje,
                    onSelect = { onSelect(personaje.slug) }
                )
            }

            if (state.hasMore) {
                item(key = "more") {
                    Column(
                        modifier = Modifier.padding(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SecondaryButton(
                            text = stringResource(
                                R.string.load_more,
                                (state.total - state.characters.size).coerceAtLeast(0)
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

/** Fila de filtros de casa con escudos heráldicos, acento por casa y altura ≥ 48 dp. */
@Composable
private fun HouseFilterRow(selected: String?, onSelect: (String?) -> Unit) {
    val groupDescription = stringResource(R.string.filter_houses)
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .selectableGroup()
            .semantics { contentDescription = groupDescription }
    ) {
        items(HouseFilter.all, key = { it.value ?: "ALL" }) { filter ->
            val active = if (filter.value == null) selected == null else selected == filter.value
            val label = when (filter.value) {
                null -> stringResource(R.string.house_all)
                HouseFilter.NONE -> stringResource(R.string.house_none)
                else -> filter.value
            }
            val activeBg = when (filter.value) {
                null -> AnuarioColors.Verde
                HouseFilter.NONE -> AnuarioColors.Verde
                else -> AnuarioColors.casaFondo(filter.value)
            }
            val activeFg = when (filter.value) {
                "Hufflepuff" -> AnuarioColors.Tinta
                else -> AnuarioColors.Pergamino
            }
            val background by animateColorAsState(
                targetValue = if (active) activeBg else AnuarioColors.TarjetaElevada,
                label = "houseChipBg"
            )
            val contentColor by animateColorAsState(
                targetValue = if (active) activeFg else AnuarioColors.Tinta,
                label = "houseChipFg"
            )
            val borderColor by animateColorAsState(
                targetValue = when {
                    active && filter.value == "Hufflepuff" -> AnuarioColors.DoradoOscuro
                    active -> AnuarioColors.Dorado
                    else -> AnuarioColors.BordeTarjeta
                },
                label = "houseChipBorder"
            )

            Surface(
                shape = RoundedCornerShape(AnuarioRadius.md),
                color = background,
                border = BorderStroke(
                    if (active) AnuarioStroke.accent else AnuarioStroke.hairline,
                    borderColor
                ),
                shadowElevation = if (active) AnuarioElevation.card else AnuarioElevation.none,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(AnuarioRadius.md))
                    .selectable(
                        selected = active,
                        role = Role.RadioButton,
                        onClick = { onSelect(filter.value) }
                    )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    if (filter.value != null) {
                        HouseCrest(
                            casa = filter.value.takeIf { it != HouseFilter.NONE },
                            size = 15.dp
                        )
                    }
                    Text(
                        text = label,
                        color = contentColor,
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Tarjeta editorial de personaje con banda lateral de casa, retrato enmarcado de 72 dp
 * y píldoras de disponibilidad de retrato, vídeo y lugar muggle.
 */
@Composable
private fun CharacterCard(personaje: Personaje, onSelect: () -> Unit) {
    val openLabel = stringResource(R.string.character_open_cd, personaje.nombre)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .clip(RoundedCornerShape(AnuarioRadius.md))
            .clickable(
                role = Role.Button,
                onClickLabel = openLabel,
                onClick = onSelect
            ),
        shape = RoundedCornerShape(AnuarioRadius.md),
        color = AnuarioColors.TarjetaElevada,
        border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.BordeTarjeta),
        shadowElevation = AnuarioElevation.card
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            // Banda heráldica lateral de la casa
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(AnuarioColors.casaFondo(personaje.casa))
            )

            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                PortraitThumb(
                    personaje = personaje,
                    size = 72.dp,
                    cornerRadius = AnuarioRadius.sm
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = personaje.nombre,
                        color = AnuarioColors.Tinta,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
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
                            color = AnuarioColors.TintaSecundaria,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusMicroPill(
                            icon = Icons.Filled.PhotoCamera,
                            text = if (personaje.tieneRetrato) {
                                stringResource(R.string.meta_portrait)
                            } else {
                                stringResource(R.string.meta_no_data)
                            },
                            active = personaje.tieneRetrato
                        )
                        StatusMicroPill(
                            icon = Icons.Filled.Videocam,
                            text = personaje.videoDuracionS?.let {
                                stringResource(R.string.meta_video_seconds, it)
                            } ?: stringResource(R.string.meta_no_data),
                            active = personaje.tieneVideo
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Place,
                            contentDescription = null,
                            tint = if (personaje.ubicacion != null) {
                                AnuarioColors.DoradoOscuro
                            } else {
                                AnuarioColors.TintaTerciaria
                            },
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = personaje.ubicacion?.nombreLugar
                                ?: stringResource(R.string.meta_no_data),
                            fontSize = 12.sp,
                            color = if (personaje.ubicacion != null) {
                                AnuarioColors.TintaSecundaria
                            } else {
                                AnuarioColors.TintaTerciaria
                            },
                            fontWeight = if (personaje.ubicacion != null) {
                                FontWeight.Medium
                            } else {
                                FontWeight.Normal
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = AnuarioColors.DoradoOscuro,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun StatusMicroPill(
    icon: ImageVector,
    text: String,
    active: Boolean
) {
    Surface(
        shape = RoundedCornerShape(AnuarioRadius.xs),
        color = if (active) AnuarioColors.VerdeFondo else Color.Transparent
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (active) 6.dp else 2.dp,
                vertical = 2.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) AnuarioColors.Verde else AnuarioColors.TintaTerciaria,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = text,
                style = AnuarioTextStyles.TabularMeta,
                fontSize = 11.sp,
                color = if (active) AnuarioColors.Verde else AnuarioColors.TintaTerciaria,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
            )
        }
    }
}
