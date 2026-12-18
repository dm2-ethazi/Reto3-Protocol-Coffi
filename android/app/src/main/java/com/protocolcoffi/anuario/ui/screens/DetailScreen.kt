package com.protocolcoffi.anuario.ui.screens

import androidx.compose.foundation.lazy.rememberLazyListState
import com.protocolcoffi.anuario.ui.components.DetailPlayback
import com.protocolcoffi.anuario.ui.components.DetailVideo
import com.protocolcoffi.anuario.ui.components.FullscreenDetailVideo
import com.protocolcoffi.anuario.ui.components.LoadingIndicator
import com.protocolcoffi.anuario.ui.components.Watermark
import com.protocolcoffi.anuario.ui.components.verticalScrollbar
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.data.MediaUrls
import com.protocolcoffi.anuario.data.Personaje
import com.protocolcoffi.anuario.data.mediaUrl
import com.protocolcoffi.anuario.ui.a11y.anuarioFocusBorder
import com.protocolcoffi.anuario.ui.i18n.CharacterFieldLocalizer
import com.protocolcoffi.anuario.ui.components.ActionTile
import com.protocolcoffi.anuario.ui.components.ErrorPanel
import com.protocolcoffi.anuario.ui.components.FieldLabel
import com.protocolcoffi.anuario.ui.components.HouseBadge
import com.protocolcoffi.anuario.ui.components.MediaImage
import com.protocolcoffi.anuario.ui.components.MiniLocationCard
import com.protocolcoffi.anuario.ui.components.PortraitLightboxDialog
import com.protocolcoffi.anuario.ui.components.SectionCard
import com.protocolcoffi.anuario.ui.state.AppState
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import com.protocolcoffi.anuario.ui.theme.AnuarioElevation
import com.protocolcoffi.anuario.ui.theme.AnuarioRadius
import com.protocolcoffi.anuario.ui.theme.AnuarioStroke
import com.protocolcoffi.anuario.ui.theme.AnuarioTextStyles
import java.util.Locale

/**
 * Ficha editorial del personaje: cabecera hero con retrato ampliable, acciones rápidas con
 * estado de captura, descripción en Open Sans, expediente con chips, vídeo y mapa muggle.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    state: AppState,
    personaje: Personaje?,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPortrait: (String) -> Unit,
    onOpenVideo: (String) -> Unit,
    onOpenGps: (String) -> Unit,
    modifier: Modifier = Modifier,
    playback: DetailPlayback? = null
) {
    if (personaje == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(AnuarioColors.Pergamino),
            contentAlignment = Alignment.Center
        ) {
            if (state.detailError != null) {
                ErrorPanel(
                    error = state.detailError,
                    onRetry = onRetry,
                    onOpenSettings = onOpenSettings,
                    modifier = Modifier.padding(16.dp)
                )
            } else {
                LoadingIndicator(stringResource(R.string.loading_profile), stacked = true)
            }
        }
        return
    }

    var showPortraitLightbox by rememberSaveable(personaje.slug) { mutableStateOf(false) }

    if (showPortraitLightbox && personaje.tieneRetrato) {
        PortraitLightboxDialog(
            personaje = personaje,
            onDismiss = { showPortraitLightbox = false }
        )
    }

    val listState = rememberLazyListState()
    var fullscreen by rememberSaveable(personaje.slug, personaje.videoRef) { mutableStateOf(false) }
    if (fullscreen && playback != null) {
        FullscreenDetailVideo(playback) { fullscreen = false }
    }

    Box(modifier.fillMaxSize().background(AnuarioColors.Pergamino)) {
        Watermark()
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().verticalScrollbar(listState),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (state.detailLoading) {
                item(key = "refresh-bar") {
                    LoadingIndicator(stringResource(R.string.loading_profile))
                }
            }

            state.detailError?.let { error ->
                item(key = "detail-error") {
                    ErrorPanel(
                        error = error,
                        onRetry = onRetry,
                        onOpenSettings = onOpenSettings
                    )
                }
            }

            item(key = "hero") {
                DetailHeroCard(
                    personaje = personaje,
                    onZoomPortrait = {
                        if (personaje.tieneRetrato) {
                            playback?.pause()
                            showPortraitLightbox = true
                        }
                    }
                )
            }

            item(key = "actions") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FieldLabel(
                        text = stringResource(R.string.quick_actions),
                        modifier = Modifier
                            .padding(start = 2.dp)
                            .semantics { heading() }
                    )
                    val largeText = LocalDensity.current.fontScale >= 1.5f
                    if (largeText) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ActionTile(
                                label = stringResource(R.string.update_portrait),
                                icon = Icons.Filled.PhotoCamera,
                                completed = personaje.tieneRetrato,
                                onClick = { onOpenPortrait(personaje.slug) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            ActionTile(
                                label = stringResource(R.string.record_video),
                                icon = Icons.Filled.Videocam,
                                completed = personaje.tieneVideo,
                                onClick = { onOpenVideo(personaje.slug) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            ActionTile(
                                label = stringResource(R.string.set_location),
                                icon = Icons.Filled.Place,
                                completed = personaje.ubicacion != null,
                                onClick = { onOpenGps(personaje.slug) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            ActionTile(
                                label = stringResource(R.string.update_portrait),
                                icon = Icons.Filled.PhotoCamera,
                                completed = personaje.tieneRetrato,
                                onClick = { onOpenPortrait(personaje.slug) },
                                modifier = Modifier.weight(1f)
                            )
                            ActionTile(
                                label = stringResource(R.string.record_video),
                                icon = Icons.Filled.Videocam,
                                completed = personaje.tieneVideo,
                                onClick = { onOpenVideo(personaje.slug) },
                                modifier = Modifier.weight(1f)
                            )
                            ActionTile(
                                label = stringResource(R.string.set_location),
                                icon = Icons.Filled.Place,
                                completed = personaje.ubicacion != null,
                                onClick = { onOpenGps(personaje.slug) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            item(key = "description") {
                SectionCard {
                    Text(
                        text = stringResource(R.string.description_label).uppercase(),
                        style = AnuarioTextStyles.Eyebrow,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        text = personaje.descripcion ?: stringResource(R.string.meta_no_data),
                        style = AnuarioTextStyles.EditorialBody
                    )
                }
            }

            item(key = "attributes") {
                SectionCard {
                    CardSectionHeader(
                        icon = Icons.Filled.AutoAwesome,
                        text = stringResource(R.string.dossier_label)
                    )

                    // Cuadrícula editorial de atributos clave (se apila con fuentes grandes)
                    val context = androidx.compose.ui.platform.LocalContext.current
                    val localizedGender = CharacterFieldLocalizer.localizeGender(context, personaje.genero)
                        ?: stringResource(R.string.meta_no_data)
                    val localizedPatronus = CharacterFieldLocalizer.localizePatronus(context, personaje.patronus)
                        ?: stringResource(R.string.meta_no_data)
                    val localizedWand = CharacterFieldLocalizer.formatWand(context, personaje.varita)
                        ?: stringResource(R.string.no_wand)
                    if (LocalDensity.current.fontScale >= 1.5f) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            AttributePillCell(
                                label = stringResource(R.string.species_label),
                                value = personaje.especie ?: stringResource(R.string.meta_no_data),
                                modifier = Modifier.fillMaxWidth()
                            )
                            AttributePillCell(
                                label = stringResource(R.string.gender_label),
                                value = localizedGender,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AttributePillCell(
                                label = stringResource(R.string.species_label),
                                value = personaje.especie ?: stringResource(R.string.meta_no_data),
                                modifier = Modifier.weight(1f)
                            )
                            AttributePillCell(
                                label = stringResource(R.string.gender_label),
                                value = localizedGender,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    AttributePillCell(
                        label = stringResource(R.string.patronus_label),
                        value = localizedPatronus,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Bloque destacado de Varita
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(AnuarioRadius.sm),
                        color = AnuarioColors.TarjetaAlt,
                        border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.BordeTarjeta)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(AnuarioRadius.sm))
                                    .background(AnuarioColors.Verde),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    tint = AnuarioColors.Dorado,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.wand_label).uppercase(),
                                    style = AnuarioTextStyles.Eyebrow
                                )
                                Text(
                                    text = localizedWand,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = AnuarioColors.Tinta
                                )
                            }
                        }
                    }

                    // Alias en chips fluidos
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Person,
                                contentDescription = null,
                                tint = AnuarioColors.DoradoOscuro,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = stringResource(R.string.aliases_label),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AnuarioColors.Verde
                            )
                        }
                        if (personaje.alias.isEmpty()) {
                            Text(
                                text = stringResource(R.string.meta_no_data),
                                fontSize = 13.sp,
                                color = AnuarioColors.TintaTerciaria
                            )
                        } else {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                personaje.alias.forEach { aliasItem ->
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = AnuarioColors.Pergamino,
                                        border = BorderStroke(
                                            AnuarioStroke.hairline,
                                            AnuarioColors.BordeFuerte
                                        )
                                    ) {
                                        Text(
                                            text = aliasItem,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = AnuarioColors.Tinta,
                                            modifier = Modifier.padding(
                                                horizontal = 10.dp,
                                                vertical = 5.dp
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "video") {
                SectionCard {
                    CardSectionHeader(
                        icon = Icons.Filled.Videocam,
                        text = stringResource(R.string.video_card_title)
                    )
                    if (personaje.tieneVideo) {
                        if (playback == null) {
                            LoadingIndicator(stringResource(R.string.loading_video))
                        } else {
                            DetailVideo(playback, listState, fullscreen) { fullscreen = true }
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.no_video),
                            fontSize = 14.sp,
                            color = AnuarioColors.TintaSecundaria
                        )
                    }
                }
            }

            item(key = "location") {
                SectionCard {
                    CardSectionHeader(
                        icon = Icons.Filled.Place,
                        text = stringResource(R.string.location_label)
                    )
                    val ubicacion = personaje.ubicacion
                    if (ubicacion != null) {
                        MiniLocationCard(
                            placeName = ubicacion.nombreLugar,
                            coordinatesLine = stringResource(
                                R.string.coords_line,
                                String.format(Locale.US, "%.5f", ubicacion.latitud),
                                String.format(Locale.US, "%.5f", ubicacion.longitud)
                            )
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.no_location),
                            fontSize = 14.sp,
                            color = AnuarioColors.TintaSecundaria
                        )
                    }
                }
            }
        }
    }
}

/** Cabecera editorial hero con banda superior verde/casa y retrato ampliable de 108 dp. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailHeroCard(
    personaje: Personaje,
    onZoomPortrait: () -> Unit
) {
    val zoomLabel = stringResource(R.string.portrait_zoom_cd, personaje.nombre)
    val largeText = LocalDensity.current.fontScale >= 1.5f
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AnuarioRadius.lg),
        color = AnuarioColors.TarjetaElevada,
        border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.BordeFuerte),
        shadowElevation = AnuarioElevation.raised
    ) {
        Column {
            // Banda superior en verde profundo con filete de color de casa y borde dorado
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                AnuarioColors.casaFondo(personaje.casa),
                                AnuarioColors.Verde
                            )
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(AnuarioStroke.hairline)
                    .background(AnuarioColors.Dorado.copy(alpha = 0.65f))
            )

            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = if (largeText) Alignment.Top else Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (largeText) 72.dp else 88.dp)
                            .clip(RoundedCornerShape(AnuarioRadius.md))
                            .background(AnuarioColors.casaTinte(personaje.casa))
                            .border(
                                AnuarioStroke.accent,
                                AnuarioColors.Dorado,
                                RoundedCornerShape(AnuarioRadius.md)
                            )
                            .then(
                                if (personaje.tieneRetrato) {
                                    Modifier.anuarioFocusBorder(RoundedCornerShape(AnuarioRadius.md)).clickable(
                                        role = Role.Button,
                                        onClickLabel = zoomLabel,
                                        onClick = onZoomPortrait
                                    )
                                } else {
                                    Modifier
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = personaje.nombre.take(1).uppercase(),
                            color = AnuarioColors.Verde,
                            fontSize = if (largeText) 24.sp else 34.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clearAndSetSemantics {}
                        )
                        if (personaje.tieneRetrato) {
                            MediaImage(
                                url = mediaUrl(personaje.slug, MediaUrls.RETRATO),
                                cacheKey = personaje.retratoSha256 ?: personaje.retratoRef,
                                contentDescription = stringResource(
                                    R.string.character_portrait_cd,
                                    personaje.nombre
                                ),
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(6.dp)
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(AnuarioColors.Scrim),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ZoomIn,
                                    contentDescription = null,
                                    tint = AnuarioColors.Pergamino,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = personaje.nombre,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 25.sp,
                            letterSpacing = (-0.3).sp,
                            color = AnuarioColors.Tinta,
                            modifier = Modifier.semantics { heading() }
                        )
                        personaje.nombreOriginal
                            ?.takeIf { it != personaje.nombre }
                            ?.let {
                                Text(
                                    text = it,
                                    style = AnuarioTextStyles.EditorialItalic,
                                )
                            }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HouseBadge(casa = personaje.casa)
                    personaje.vivo?.let { vivo ->
                        Surface(
                            shape = RoundedCornerShape(AnuarioRadius.xs),
                            color = if (vivo) AnuarioColors.VerdeFondo else AnuarioColors.TarjetaAlt
                        ) {
                            Text(
                                text = stringResource(if (vivo) R.string.alive else R.string.deceased),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (vivo) AnuarioColors.Verde else AnuarioColors.TintaSecundaria,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                val heroContext = androidx.compose.ui.platform.LocalContext.current
                CharacterFieldLocalizer.localizeRole(heroContext, personaje.rol)?.let { role ->
                    Text(
                        text = role,
                        style = AnuarioTextStyles.EditorialBody,
                        color = AnuarioColors.TintaSecundaria
                    )
                }
            }
        }
    }
}

/** Celda con el nombre y el valor de un dato de la ficha. */
@Composable
private fun AttributePillCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.semantics(mergeDescendants = true) {},
        shape = RoundedCornerShape(AnuarioRadius.sm),
        color = AnuarioColors.Pergamino,
        border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.Divisor)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label.uppercase(),
                style = AnuarioTextStyles.Eyebrow
            )
            Text(
                text = value,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = AnuarioColors.Tinta,
                maxLines = if (LocalDensity.current.fontScale >= 1.5f) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Encabezado con icono de un bloque de la ficha. */
@Composable
private fun CardSectionHeader(
    icon: ImageVector,
    text: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        modifier = Modifier.semantics { heading() }
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = AnuarioColors.DoradoOscuro,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = text,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = AnuarioColors.Verde
        )
    }
}
