package com.protocolcoffi.anuario.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.data.Personaje
import com.protocolcoffi.anuario.ui.AppState
import com.protocolcoffi.anuario.ui.HouseFilter
import com.protocolcoffi.anuario.ui.components.ClearIconButton
import com.protocolcoffi.anuario.ui.components.ErrorPanel
import com.protocolcoffi.anuario.ui.components.HouseBadge
import com.protocolcoffi.anuario.ui.theme.AnuarioColors

@Composable
fun AnuarioScreen(
    state: AppState,
    onQueryChange: (String) -> Unit,
    onHouseChange: (String?) -> Unit,
    onSelect: (String) -> Unit,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize().background(AnuarioColors.Pergamino)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                SearchField(
                    value = state.query,
                    onValueChange = onQueryChange
                )
            }

            item {
                HouseFilterRow(
                    selected = state.house,
                    onSelect = onHouseChange
                )
            }

            item {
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
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }

            if (state.error != null) {
                item {
                    ErrorPanel(
                        error = state.error,
                        onRetry = onRetry,
                        onOpenSettings = onOpenSettings
                    )
                }
            }

            if (state.loading && state.error == null) {
                item {
                    Text(
                        text = stringResource(R.string.loading_label),
                        fontSize = 12.sp,
                        color = AnuarioColors.Verde,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 2.dp)
                    )
                }
                items(3) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 88.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(AnuarioColors.TarjetaAlt)
                            .border(1.dp, AnuarioColors.Dorado.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    )
                }
            }

            if (!state.loading && state.error == null && state.characters.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = AnuarioColors.Tarjeta,
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            AnuarioColors.Dorado.copy(alpha = 0.5f)
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.empty_title),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.empty_body),
                                fontSize = 13.sp,
                                color = AnuarioColors.Tinta.copy(alpha = 0.75f)
                            )
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = AnuarioColors.Verde,
                                onClick = {
                                    onQueryChange("")
                                    onHouseChange(null)
                                }
                            ) {
                                Text(
                                    text = stringResource(R.string.clear_filters),
                                    color = AnuarioColors.Pergamino,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (!state.loading && state.error == null && state.characters.isNotEmpty()) {
                items(state.characters, key = { it.slug }) { personaje ->
                    CharacterCard(
                        personaje = personaje,
                        onSelect = { onSelect(personaje.slug) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchField(value: String, onValueChange: (String) -> Unit) {
    val description = stringResource(R.string.search_hint)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = AnuarioColors.Tarjeta,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            AnuarioColors.Dorado.copy(alpha = 0.6f)
        )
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
                    .semantics { contentDescription = description }
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = stringResource(R.string.search_hint),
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

@Composable
private fun HouseFilterRow(selected: String?, onSelect: (String?) -> Unit) {
    val description = stringResource(R.string.filter_houses)
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.semantics { contentDescription = description }
    ) {
        items(HouseFilter.all) { filter ->
            val active = if (filter.value == null) selected == null else selected == filter.value
            val label = when (filter.value) {
                null -> stringResource(R.string.house_all)
                HouseFilter.NONE -> stringResource(R.string.house_none)
                else -> filter.value
            }
            val houseCd = stringResource(R.string.house_filter_cd, label)
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (active) AnuarioColors.Verde else AnuarioColors.Tarjeta,
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    if (active) AnuarioColors.Verde else AnuarioColors.Dorado.copy(alpha = 0.45f)
                ),
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .semantics { contentDescription = houseCd },
                onClick = {
                    onSelect(if (filter.value == HouseFilter.NONE) HouseFilter.NONE else filter.value)
                }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (filter.value != null && filter.value != HouseFilter.NONE) {
                        Box(
                            Modifier
                                .size(9.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(AnuarioColors.casaFondo(filter.value))
                                .border(
                                    0.5.dp,
                                    AnuarioColors.Tinta.copy(alpha = 0.2f),
                                    RoundedCornerShape(2.dp)
                                )
                        )
                    }
                    Text(
                        text = label,
                        color = if (active) AnuarioColors.Pergamino else AnuarioColors.Tinta,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun CharacterCard(personaje: Personaje, onSelect: () -> Unit) {
    val openDescription = stringResource(R.string.character_open_cd, personaje.nombre)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 88.dp)
            .semantics { contentDescription = openDescription },
        shape = RoundedCornerShape(12.dp),
        color = AnuarioColors.Tarjeta,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            AnuarioColors.Dorado.copy(alpha = 0.55f)
        ),
        onClick = onSelect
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
                        text = personaje.rol ?: "—",
                        color = AnuarioColors.Tinta.copy(alpha = 0.75f),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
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
                        text = if (personaje.tieneRetrato) stringResource(R.string.meta_portrait)
                        else stringResource(R.string.meta_no_data),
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
                    Text("·", fontSize = 11.sp, color = AnuarioColors.Tinta.copy(alpha = 0.5f))
                    Icon(
                        Icons.Filled.Place,
                        contentDescription = null,
                        tint = AnuarioColors.Tinta.copy(alpha = 0.7f),
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = personaje.ubicacion?.nombreLugar ?: stringResource(R.string.meta_no_data),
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

@Composable
fun PortraitThumb(personaje: Personaje, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(64.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(AnuarioColors.casaFondo(personaje.casa).copy(alpha = 0.35f))
            .border(
                1.dp,
                AnuarioColors.Dorado.copy(alpha = 0.35f),
                RoundedCornerShape(10.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = personaje.nombre.take(1).uppercase(),
            color = AnuarioColors.Verde,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )
        if (personaje.tieneRetrato) {
            AsyncImage(
                model = com.protocolcoffi.anuario.ui.mediaUrlFor(personaje.slug, "portrait"),
                contentDescription = stringResource(R.string.character_portrait_cd, personaje.nombre),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
