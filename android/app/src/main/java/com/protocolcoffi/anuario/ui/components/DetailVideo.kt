package com.protocolcoffi.anuario.ui.components

import android.view.LayoutInflater
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.data.ApiHttp
import com.protocolcoffi.anuario.data.MediaUrls
import com.protocolcoffi.anuario.data.Personaje
import com.protocolcoffi.anuario.data.mediaUrl
import com.protocolcoffi.anuario.ui.a11y.anuarioFocusBorder
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import com.protocolcoffi.anuario.ui.theme.AnuarioTextStyles
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * Controlador de reproducción de vídeo con ExoPlayer sobre el cliente OkHttp autenticado.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class DetailPlayback internal constructor(
    val slug: String,
    private val player: ExoPlayer,
    private val url: String,
    durationSeconds: Int?,
    private val onUnauthorized: () -> Unit = {}
) : Player.Listener {
    var playing by mutableStateOf(false)
        private set
    var loading by mutableStateOf(true)
        private set
    var failed by mutableStateOf(url.isBlank())
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var durationMs by mutableLongStateOf((durationSeconds ?: 0) * 1000L)
        private set
    var seekable by mutableStateOf(false)
        private set

    private var view: PlayerView? = null
    private var started = false
    private var released = false

    /** Prepara el vídeo para reproducirlo. */
    internal fun prepare() {
        if (started || url.isBlank()) return
        started = true
        player.setMediaSource(
            ProgressiveMediaSource.Factory(OkHttpDataSource.Factory(ApiHttp.client))
                .createMediaSource(MediaItem.fromUri(url))
        )
        player.prepare()
    }

    /** Conecta el reproductor a la vista. */
    internal fun attach(target: PlayerView) {
        if (target === view) return
        view?.player = null
        view = target
        target.player = player
    }

    /** Suelta la vista sin perder la posición. */
    internal fun detach(target: PlayerView) {
        if (target !== view) return
        target.player = null
        view = null
    }

    /** Pausa la reproducción si el reproductor sigue activo. */
    fun pause() {
        if (released) return
        player.pause()
        updatePosition()
    }

    /** Actualiza el tiempo mostrado. */
    internal fun updatePosition() {
        positionMs = player.currentPosition
    }

    /** Reproduce o pausa. */
    internal fun togglePlayback() {
        if (playing) {
            pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0L)
            player.play()
        }
    }

    /** Va al instante indicado. */
    internal fun seek(fraction: Float) {
        player.seekTo((fraction.coerceIn(0f, 1f) * durationMs).toLong())
        updatePosition()
    }

    /** Vuelve a cargar el vídeo tras un fallo. */
    internal fun retry() {
        failed = false
        loading = true
        player.prepare()
    }

    override fun onEvents(player: Player, events: Player.Events) {
        val error = player.playerError
        if (error != null && isHttpUnauthorized(error)) {
            onUnauthorized()
        }
        failed = error != null
        loading = !failed && (player.playbackState == Player.STATE_IDLE ||
            player.playbackState == Player.STATE_BUFFERING)
        playing = player.playWhenReady && player.playbackState != Player.STATE_ENDED && !failed
        seekable = player.isCurrentMediaItemSeekable
        if (player.duration > 0) durationMs = player.duration
        if (failed || player.playbackState == Player.STATE_ENDED) player.pause()
        updatePosition()
    }

    /** Indica si la reproducción falló porque la sesión caducó. */
    private fun isHttpUnauthorized(error: PlaybackException): Boolean {
        var cause: Throwable? = error.cause
        var depth = 0
        while (cause != null && depth++ < 8) {
            if (cause is HttpDataSource.InvalidResponseCodeException && cause.responseCode == 401) {
                return true
            }
            cause = cause.cause
        }
        return false
    }

    /** Libera el reproductor. */
    internal fun release() {
        released = true
        view?.let(::detach)
        player.removeListener(this)
        player.release()
    }
}

/** Recuerda y gestiona el ciclo de vida del reproductor ExoPlayer de una ficha. */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun rememberDetailPlayback(
    personaje: Personaje?,
    authEpoch: Int,
    onUnauthorized: () -> Unit = {}
): DetailPlayback? {
    if (personaje?.tieneVideo != true) return null
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val url = mediaUrl(personaje.slug, MediaUrls.VIDEO)
    val player = remember(context, url, personaje.slug, personaje.videoRef, authEpoch) {
        ExoPlayer.Builder(context).build()
    }
    val session = remember(player) {
        DetailPlayback(personaje.slug, player, url, personaje.videoDuracionS, onUnauthorized)
    }
    DisposableEffect(session) {
        player.addListener(session)
        onDispose(session::release)
    }
    DisposableEffect(session, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) session.pause()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(session, session.playing) {
        if (session.playing) {
            while (true) {
                session.updatePosition()
                delay(200)
            }
        }
    }
    return session
}

/** Vídeo dentro de la ficha. */
@Composable
internal fun DetailVideo(
    playback: DetailPlayback,
    listState: LazyListState,
    fullscreen: Boolean,
    onExpand: () -> Unit
) {
    var visible by remember(playback) { mutableStateOf(false) }
    val itemVisible by remember(listState) {
        derivedStateOf { listState.layoutInfo.visibleItemsInfo.any { it.key == "video" } }
    }
    DisposableEffect(playback) {
        onDispose { playback.pause() }
    }
    LaunchedEffect(playback, visible, itemVisible, fullscreen) {
        when {
            fullscreen || (visible && itemVisible) -> playback.prepare()
            else -> playback.pause()
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val frameModifier = if (playback.failed && !fullscreen) {
            Modifier.fillMaxWidth().heightIn(min = 180.dp)
        } else {
            Modifier.fillMaxWidth().aspectRatio(16f / 9f)
        }
        Box(
            frameModifier.onGloballyPositioned {
                val bounds = it.boundsInWindow()
                visible = videoIsVisible(bounds.width, bounds.height)
            }
        ) {
            if (!fullscreen) {
                VideoFrame(playback, if (playback.failed) Modifier.fillMaxWidth().heightIn(min = 180.dp) else Modifier.fillMaxSize())
                if (!playback.failed) {
                    VideoSizeButton(false, onExpand, Modifier.align(Alignment.TopEnd))
                }
            }
        }
        if (!fullscreen) VideoPosition(playback, onDark = false)
    }
}

/** Vídeo a pantalla completa, con el mismo reproductor. */
@Composable
internal fun FullscreenDetailVideo(playback: DetailPlayback, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize()
                .background(AnuarioColors.Tinta)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(12.dp)
        ) {
            val videoHeight = maxHeight * 0.68f
            Column(
                modifier = Modifier.align(Alignment.Center).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                VideoFrame(playback, Modifier.fillMaxWidth().height(videoHeight))
                VideoPosition(playback, onDark = true)
            }
            VideoSizeButton(true, onDismiss, Modifier.align(Alignment.TopEnd))
        }
    }
}

/** Botón para ampliar el vídeo o volver a su tamaño normal. */
@Composable
private fun VideoSizeButton(fullscreen: Boolean, onClick: () -> Unit, modifier: Modifier) {
    Surface(modifier, shape = CircleShape, color = AnuarioColors.Scrim) {
        IconButton(onClick, Modifier.size(48.dp).anuarioFocusBorder(CircleShape)) {
            Icon(
                if (fullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                contentDescription = stringResource(
                    if (fullscreen) R.string.video_exit_fullscreen else R.string.video_fullscreen
                ),
                tint = AnuarioColors.Pergamino
            )
        }
    }
}

/** Imagen del vídeo con el botón de reproducir, el aviso de carga o el error. */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun VideoFrame(playback: DetailPlayback, modifier: Modifier) {
    Box(modifier.background(AnuarioColors.Tinta), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { context ->
                (LayoutInflater.from(context).inflate(R.layout.detail_player_view, null) as PlayerView)
                    .apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }
            },
            update = playback::attach,
            onRelease = playback::detach,
            modifier = Modifier.fillMaxSize()
        )
        when {
            playback.failed -> Column(
                Modifier.fillMaxWidth().background(AnuarioColors.Tarjeta).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)
            ) {
                Text(
                    stringResource(R.string.video_playback_error),
                    color = AnuarioColors.Error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
                SecondaryButton(stringResource(R.string.retry), onClick = playback::retry)
            }

            playback.loading -> LoadingIndicator(
                stringResource(R.string.loading_video),
                modifier = Modifier.background(AnuarioColors.Scrim, CircleShape),
                stacked = true,
                onDark = true
            )

            else -> Surface(shape = CircleShape, color = AnuarioColors.Scrim) {
                IconButton(
                    onClick = playback::togglePlayback,
                    modifier = Modifier.size(56.dp).anuarioFocusBorder(CircleShape)
                ) {
                    Icon(
                        if (playback.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = stringResource(
                            if (playback.playing) R.string.pause_video else R.string.play_video
                        ),
                        tint = AnuarioColors.Pergamino
                    )
                }
            }
        }
    }
}

/** Barra para ver y cambiar la posición del vídeo. */
@Composable
private fun VideoPosition(playback: DetailPlayback, onDark: Boolean) {
    var scrub by remember(playback) { mutableStateOf<Float?>(null) }
    val fraction = scrub ?: videoFraction(playback.positionMs, playback.durationMs)
    val label = stringResource(R.string.video_position_cd)
    Slider(
        value = fraction,
        onValueChange = { scrub = it },
        onValueChangeFinished = {
            scrub?.let(playback::seek)
            scrub = null
        },
        enabled = playback.seekable && !playback.failed,
        colors = SliderDefaults.colors(
            thumbColor = if (onDark) AnuarioColors.Dorado else AnuarioColors.Verde,
            activeTrackColor = if (onDark) AnuarioColors.Dorado else AnuarioColors.Verde,
            inactiveTrackColor = if (onDark) AnuarioColors.TintaTerciaria else AnuarioColors.BordeTarjeta
        ),
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = label }
    )
    Text(
        "${formatVideoTime((fraction * playback.durationMs).toLong())} / ${formatVideoTime(playback.durationMs)}",
        style = AnuarioTextStyles.TabularMeta,
        color = if (onDark) AnuarioColors.Pergamino else AnuarioColors.TintaSecundaria,
        textAlign = TextAlign.End,
        modifier = Modifier.fillMaxWidth()
    )
}

/** Indica si se ve lo suficiente para seguir reproduciendo. */
internal fun videoIsVisible(width: Float, height: Float): Boolean = width > 0f && height > 0f

/** Avance del vídeo, de 0 a 1. */
internal fun videoFraction(positionMs: Long, durationMs: Long): Float =
    if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

/** Tiempo en minutos y segundos. */
internal fun formatVideoTime(milliseconds: Long): String {
    val seconds = milliseconds.coerceAtLeast(0) / 1000
    return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60)
}
