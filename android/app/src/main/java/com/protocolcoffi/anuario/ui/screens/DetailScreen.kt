package com.protocolcoffi.anuario.ui.screens

import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.saveable.rememberSaveable
import android.view.View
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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.data.ApiHttp
import com.protocolcoffi.anuario.data.MediaUrls
import com.protocolcoffi.anuario.data.Personaje
import com.protocolcoffi.anuario.data.mediaUrl
import com.protocolcoffi.anuario.ui.a11y.accessibleFieldSemantics
import com.protocolcoffi.anuario.ui.a11y.anuarioFocusBorder
import com.protocolcoffi.anuario.ui.i18n.CharacterFieldLocalizer
import com.protocolcoffi.anuario.ui.components.ActionTile
import com.protocolcoffi.anuario.ui.components.ErrorPanel
import com.protocolcoffi.anuario.ui.components.FieldLabel
import com.protocolcoffi.anuario.ui.components.HouseBadge
import com.protocolcoffi.anuario.ui.components.MediaImage
import com.protocolcoffi.anuario.ui.components.MiniLocationCard
import com.protocolcoffi.anuario.ui.components.PortraitLightboxDialog
import com.protocolcoffi.anuario.ui.components.SecondaryButton
import com.protocolcoffi.anuario.ui.components.SectionCard
import com.protocolcoffi.anuario.ui.state.AppState
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import com.protocolcoffi.anuario.ui.theme.AnuarioElevation
import com.protocolcoffi.anuario.ui.theme.AnuarioRadius
import com.protocolcoffi.anuario.ui.theme.AnuarioStroke
import com.protocolcoffi.anuario.ui.theme.AnuarioTextStyles
import java.util.Locale
import kotlinx.coroutines.delay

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
    modifier: Modifier = Modifier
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
                CircularProgressIndicator(color = AnuarioColors.Verde)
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

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(AnuarioColors.Pergamino),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (state.detailLoading) {
            item(key = "refresh-bar") {
                LinearProgressIndicator(
                    color = AnuarioColors.Dorado,
                    trackColor = AnuarioColors.TarjetaAlt,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(50))
                )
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
                    if (personaje.tieneRetrato) showPortraitLightbox = true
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
                    DetailVideoPlayer(
                        url = mediaUrl(personaje.slug, MediaUrls.VIDEO),
                        authEpoch = state.authEpoch,
                        duracionS = personaje.videoDuracionS,
                        videoRef = personaje.videoRef
                    )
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
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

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

/**
 * Reproductor cinema 16:9 del vídeo mágico de presentación con barra dorada y control táctil.
 */
@Composable
private fun DetailVideoPlayer(url: String, authEpoch: Int, duracionS: Int?, videoRef: String?) {
    var reloadKey by remember(url, videoRef, authEpoch) { mutableIntStateOf(0) }
    var lastRetryMs by remember(url, videoRef, authEpoch) { mutableStateOf(0L) }
    key(url, videoRef, authEpoch, reloadKey) {
        DetailVideoSession(
            url = url,
            authEpoch = authEpoch,
            duracionS = duracionS,
            onRetry = {
                val now = System.nanoTime() / 1_000_000L
                if (now - lastRetryMs >= 1_500L) {
                    lastRetryMs = now
                    reloadKey++
                }
            }
        )
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun DetailVideoSession(
    url: String,
    authEpoch: Int,
    duracionS: Int?,
    onRetry: () -> Unit
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val player = remember(context, url, authEpoch) { ExoPlayer.Builder(context).build() }
    var prepared by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var positionMs by remember { mutableIntStateOf(0) }
    var durationMs by remember { mutableIntStateOf((duracionS ?: 0) * 1000) }
    var playbackError by remember { mutableStateOf(url.isBlank()) }

    DisposableEffect(player, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> player.pause()
                Lifecycle.Event.ON_STOP -> player.stop()
                else -> Unit
            }
        }
        val listener = object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                playing = playWhenReady
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                prepared = playbackState == Player.STATE_READY
                if (player.duration > 0) durationMs = player.duration.toInt()
                if (playbackState == Player.STATE_ENDED) {
                    player.pause()
                    player.seekTo(0L)
                    positionMs = 0
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                player.pause()
                playbackError = true
            }
        }
        if (url.isNotBlank()) {
            player.setMediaSource(
                ProgressiveMediaSource.Factory(OkHttpDataSource.Factory(ApiHttp.client))
                    .createMediaSource(MediaItem.fromUri(url))
            )
        }
        player.addListener(listener)
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(playing) {
        while (playing) {
            positionMs = player.currentPosition.toInt()
            delay(250)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(AnuarioRadius.md))
                .background(AnuarioColors.Tinta)
                .border(AnuarioStroke.hairline, AnuarioColors.BordeFuerte, RoundedCornerShape(AnuarioRadius.md))
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    }
                },
                update = { it.player = player },
                modifier = Modifier.fillMaxSize()
            )

            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(56.dp),
                shape = CircleShape,
                color = AnuarioColors.Scrim,
                border = BorderStroke(AnuarioStroke.accent, AnuarioColors.Dorado)
            ) {
                IconButton(
                    enabled = !playbackError,
                    modifier = Modifier.anuarioFocusBorder(CircleShape).accessibleFieldSemantics(
                        label = stringResource(if (playing) R.string.pause_video else R.string.play_video),
                        stateDescription = if (playing && !prepared) stringResource(R.string.loading_label) else null
                    ),
                    onClick = {
                        if (playing) {
                            player.pause()
                        } else {
                            if (player.playbackState == Player.STATE_IDLE) player.prepare()
                            player.play()
                        }
                    }
                ) {
                    if (playing && !prepared && !playbackError) {
                        CircularProgressIndicator(
                            color = AnuarioColors.Dorado,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(26.dp)
                        )
                    } else {
                        Icon(
                            imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = AnuarioColors.Pergamino,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
            }

        }

        Text(
            text = "${formatMs(positionMs)} / ${formatMs(durationMs)}",
            style = AnuarioTextStyles.TabularMeta,
            color = AnuarioColors.TintaSecundaria,
            modifier = Modifier.align(Alignment.End)
        )

        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50))
                .background(AnuarioColors.TarjetaAlt)
        ) {
            val fraction = if (durationMs > 0) {
                (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .height(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(AnuarioColors.Dorado)
            )
        }

        if (playbackError) {
            Text(
                text = stringResource(R.string.video_playback_error),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = AnuarioColors.Error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
            SecondaryButton(text = stringResource(R.string.retry), onClick = onRetry)
        }
    }
}

private fun formatMs(milliseconds: Int): String {
    val totalSeconds = (milliseconds.coerceAtLeast(0)) / 1000
    return String.format(Locale.US, "%02d:%02d", totalSeconds / 60, totalSeconds % 60)
}
