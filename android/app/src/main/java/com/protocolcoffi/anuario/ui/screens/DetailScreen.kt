package com.protocolcoffi.anuario.ui.screens

import android.net.Uri
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.data.MediaUrls
import com.protocolcoffi.anuario.data.Personaje
import com.protocolcoffi.anuario.data.mediaUrl
import com.protocolcoffi.anuario.ui.components.ActionTile
import com.protocolcoffi.anuario.ui.components.ErrorPanel
import com.protocolcoffi.anuario.ui.components.FieldLabel
import com.protocolcoffi.anuario.ui.components.HouseBadge
import com.protocolcoffi.anuario.ui.components.MediaImage
import com.protocolcoffi.anuario.ui.components.SectionCard
import com.protocolcoffi.anuario.ui.state.AppState
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Ficha del personaje.
 *
 * Reúne los datos del contrato (alias, varita, ubicación compuesta) y las tres acciones de
 * captura. El retrato usa el `sha256` como clave de caché, así que una subida nueva se ve
 * al volver a la ficha sin reiniciar la app.
 */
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
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (state.detailError != null) {
                ErrorPanel(
                    error = state.detailError,
                    onRetry = onRetry,
                    onOpenSettings = onOpenSettings,
                    modifier = Modifier.padding(14.dp)
                )
            } else {
                CircularProgressIndicator(color = AnuarioColors.Verde)
            }
        }
        return
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(AnuarioColors.Pergamino),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "header") {
            SectionCard {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier
                            .size(92.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(AnuarioColors.casaFondo(personaje.casa).copy(alpha = 0.35f))
                            .border(
                                1.dp,
                                AnuarioColors.Dorado.copy(alpha = 0.4f),
                                RoundedCornerShape(10.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = personaje.nombre.take(1).uppercase(),
                            color = AnuarioColors.Verde,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold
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
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = personaje.nombre,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 21.sp,
                            modifier = Modifier.semantics { heading() }
                        )
                        personaje.nombreOriginal
                            ?.takeIf { it != personaje.nombre }
                            ?.let {
                                Text(
                                    text = it,
                                    fontSize = 12.sp,
                                    color = AnuarioColors.Tinta.copy(alpha = 0.7f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            HouseBadge(casa = personaje.casa)
                            personaje.vivo?.let { vivo ->
                                Text(
                                    text = stringResource(if (vivo) R.string.alive else R.string.deceased),
                                    fontSize = 12.sp,
                                    color = AnuarioColors.Tinta.copy(alpha = 0.75f)
                                )
                            }
                        }
                        Text(
                            text = personaje.rol ?: stringResource(R.string.meta_no_data),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = AnuarioColors.Verde
                        )
                    }
                }
            }
        }

        item(key = "actions") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FieldLabel(
                    stringResource(R.string.quick_actions),
                    modifier = Modifier.padding(start = 2.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionTile(
                        label = stringResource(R.string.update_portrait),
                        icon = Icons.Filled.PhotoCamera,
                        onClick = { onOpenPortrait(personaje.slug) },
                        modifier = Modifier.weight(1f)
                    )
                    ActionTile(
                        label = stringResource(R.string.record_video),
                        icon = Icons.Filled.Videocam,
                        onClick = { onOpenVideo(personaje.slug) },
                        modifier = Modifier.weight(1f)
                    )
                    ActionTile(
                        label = stringResource(R.string.set_location),
                        icon = Icons.Filled.Place,
                        onClick = { onOpenGps(personaje.slug) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item(key = "description") {
            SectionCard {
                Text(
                    text = personaje.descripcion ?: stringResource(R.string.meta_no_data),
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
                if (personaje.retratoRef != null) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(AnuarioColors.Dorado.copy(alpha = 0.25f))
                    )
                    Text(
                        text = stringResource(
                            R.string.portrait_trace,
                            personaje.retratoRef,
                            personaje.retratoOrigen ?: stringResource(R.string.meta_no_data),
                            personaje.retratoSha256?.take(8) ?: stringResource(R.string.meta_no_data)
                        ),
                        fontSize = 11.sp,
                        color = AnuarioColors.Tinta.copy(alpha = 0.65f)
                    )
                }
            }
        }

        item(key = "attributes") {
            SectionCard {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    CardLabel(icon = Icons.Filled.Person, text = stringResource(R.string.aliases_label))
                    Text(
                        text = personaje.alias.joinToString(" · ")
                            .ifEmpty { stringResource(R.string.meta_no_data) },
                        fontSize = 13.sp
                    )
                }
                Divider()
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    CardLabel(icon = Icons.Filled.AutoAwesome, text = stringResource(R.string.wand_label))
                    Text(
                        text = personaje.varita?.resumen() ?: stringResource(R.string.no_wand),
                        fontSize = 13.sp
                    )
                }
                Divider()
                // Campos de fuente del contrato que antes se descartaban al parsear.
                KeyValueRow(
                    label = stringResource(R.string.species_label),
                    value = personaje.especie ?: stringResource(R.string.meta_no_data)
                )
                KeyValueRow(
                    label = stringResource(R.string.gender_label),
                    value = personaje.genero ?: stringResource(R.string.meta_no_data)
                )
                KeyValueRow(
                    label = stringResource(R.string.patronus_label),
                    value = personaje.patronus ?: stringResource(R.string.meta_no_data)
                )
            }
        }

        item(key = "video") {
            SectionCard {
                CardLabel(
                    icon = Icons.Filled.Videocam,
                    text = stringResource(R.string.video_card_title)
                )
                if (personaje.tieneVideo) {
                    DetailVideoPlayer(
                        url = mediaUrl(personaje.slug, MediaUrls.VIDEO),
                        token = state.token,
                        duracionS = personaje.videoDuracionS,
                        videoRef = personaje.videoRef
                    )
                } else {
                    Text(
                        stringResource(R.string.no_video),
                        fontSize = 13.sp,
                        color = AnuarioColors.Tinta.copy(alpha = 0.65f)
                    )
                }
            }
        }

        item(key = "location") {
            SectionCard {
                CardLabel(icon = Icons.Filled.Place, text = stringResource(R.string.location_label))
                val ubicacion = personaje.ubicacion
                if (ubicacion != null) {
                    Text(ubicacion.nombreLugar, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = stringResource(
                            R.string.coords_line,
                            String.format(Locale.US, "lat %.6f", ubicacion.latitud),
                            String.format(Locale.US, "lon %.6f", ubicacion.longitud)
                        ),
                        fontSize = 12.sp,
                        color = AnuarioColors.Tinta.copy(alpha = 0.75f)
                    )
                } else {
                    Text(
                        stringResource(R.string.no_location),
                        fontSize = 13.sp,
                        color = AnuarioColors.Tinta.copy(alpha = 0.65f)
                    )
                }
            }
        }
    }
}

/** Fila `etiqueta: valor` de los campos de fuente. */
@Composable
private fun KeyValueRow(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = AnuarioColors.Tinta.copy(alpha = 0.75f)
        )
        Text(text = value, fontSize = 12.sp, color = AnuarioColors.Tinta)
    }
}

@Composable
private fun CardLabel(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = AnuarioColors.Dorado,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = AnuarioColors.Verde
        )
    }
}

@Composable
private fun Divider() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(AnuarioColors.Dorado.copy(alpha = 0.25f))
    )
}

/**
 * Reproductor del vídeo de presentación.
 *
 * `VideoView` reproduce con `Range` y la cabecera Bearer; el control es un único botón
 * central (más claro que el botón de texto anterior) y la traza técnica queda como pie.
 */
@Composable
private fun DetailVideoPlayer(url: String, token: String, duracionS: Int?, videoRef: String?) {
    val context = LocalContext.current
    var videoView by remember { mutableStateOf<VideoView?>(null) }
    var playing by remember { mutableStateOf(false) }
    var positionMs by remember { mutableIntStateOf(0) }
    var durationMs by remember { mutableIntStateOf((duracionS ?: 0) * 1000) }
    var playbackError by remember { mutableStateOf(false) }

    LaunchedEffect(playing) {
        while (playing) {
            val view = videoView
            if (view == null || !view.isPlaying) {
                playing = false
            } else {
                positionMs = view.currentPosition
                if (view.duration > 0) durationMs = view.duration
            }
            delay(250)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(AnuarioColors.Tinta)
        ) {
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        setVideoURI(Uri.parse(url), mapOf("Authorization" to "Bearer $token"))
                        setOnPreparedListener {
                            durationMs = if (it.duration > 0) it.duration else durationMs
                        }
                        setOnCompletionListener {
                            playing = false
                            positionMs = 0
                            seekTo(0)
                        }
                        // Sin diálogo del sistema: el error se muestra dentro de la tarjeta.
                        setOnErrorListener { _, _, _ ->
                            playing = false
                            playbackError = true
                            true
                        }
                    }.also { videoView = it }
                },
                modifier = Modifier.fillMaxSize()
            )

            IconButton(
                onClick = {
                    val view = videoView ?: return@IconButton
                    if (playing) {
                        view.pause()
                        playing = false
                    } else {
                        view.start()
                        playing = true
                    }
                },
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(AnuarioColors.Tinta.copy(alpha = 0.55f))
            ) {
                Icon(
                    imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = stringResource(
                        if (playing) R.string.pause_video else R.string.play_video
                    ),
                    tint = AnuarioColors.Pergamino,
                    modifier = Modifier.size(28.dp)
                )
            }

            Text(
                text = "${formatMs(positionMs)} / ${formatMs(durationMs)}",
                color = AnuarioColors.Pergamino,
                fontSize = 10.sp,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(AnuarioColors.Tinta.copy(alpha = 0.55f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }

        Box(
            Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(50))
                .background(AnuarioColors.Tinta.copy(alpha = 0.12f))
        ) {
            val fraction = if (durationMs > 0) {
                (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .height(5.dp)
                    .background(AnuarioColors.Dorado)
            )
        }

        Text(
            text = stringResource(
                R.string.video_source_line,
                videoRef ?: stringResource(R.string.meta_no_data)
            ),
            fontSize = 10.sp,
            color = AnuarioColors.Tinta.copy(alpha = 0.65f)
        )

        if (playbackError) {
            Text(
                text = stringResource(R.string.video_playback_error),
                fontSize = 11.sp,
                color = AnuarioColors.Error
            )
        }
    }
}

/** `mm:ss` a partir de milisegundos, sin depender del locale del dispositivo. */
private fun formatMs(milliseconds: Int): String {
    val totalSeconds = (milliseconds.coerceAtLeast(0)) / 1000
    return String.format(Locale.US, "%02d:%02d", totalSeconds / 60, totalSeconds % 60)
}
