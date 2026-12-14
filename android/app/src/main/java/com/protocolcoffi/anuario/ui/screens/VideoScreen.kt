package com.protocolcoffi.anuario.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.ui.AppViewModel
import com.protocolcoffi.anuario.ui.components.CharacterPicker
import com.protocolcoffi.anuario.ui.components.DangerButton
import com.protocolcoffi.anuario.ui.components.Feedback
import com.protocolcoffi.anuario.ui.components.FeedbackCard
import com.protocolcoffi.anuario.ui.components.OverlayCircleButton
import com.protocolcoffi.anuario.ui.components.PermissionPanel
import com.protocolcoffi.anuario.ui.components.PrimaryButton
import com.protocolcoffi.anuario.ui.components.SecondaryButton
import com.protocolcoffi.anuario.ui.components.SectionCard
import com.protocolcoffi.anuario.ui.components.SpecCheckPill
import com.protocolcoffi.anuario.ui.components.VideoProgressTrack
import com.protocolcoffi.anuario.ui.components.VideoTimerBadge
import com.protocolcoffi.anuario.ui.components.toFeedback
import com.protocolcoffi.anuario.ui.state.AppState
import com.protocolcoffi.anuario.ui.state.OpOutcome
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import com.protocolcoffi.anuario.ui.theme.AnuarioElevation
import com.protocolcoffi.anuario.ui.theme.AnuarioRadius
import com.protocolcoffi.anuario.ui.theme.AnuarioStroke
import com.protocolcoffi.anuario.ui.theme.AnuarioTextStyles
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale

private data class Clip(
    val file: File,
    val duracionS: Int,
    val megabytes: String
)

private fun megabytes(bytes: Long): String {
    val value = bytes / 1048576.0
    return if (value < 0.1) "<0.1" else String.format(Locale.US, "%.1f", value)
}

/**
 * Estudio de vídeo mágico (máx. 60 s): visor 16:9 cinema con HUD tabular, barra de aviso
 * en los últimos 10 s, cambio de lente, vista previa y progreso de subida por trozos.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoScreen(
    state: AppState,
    vm: AppViewModel,
    onOpenDetail: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val selectedSlug = state.selectedSlug ?: state.characters.firstOrNull()?.slug

    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var cameraGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var micGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionAsked by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var recordingActive by remember { mutableStateOf(false) }
    var seconds by remember { mutableIntStateOf(0) }
    var clip by remember { mutableStateOf<Clip?>(null) }
    var feedback by remember { mutableStateOf<Feedback?>(null) }
    var uploading by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    var playing by remember { mutableStateOf(false) }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }

    val permissionsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        cameraGranted = result[Manifest.permission.CAMERA] == true || cameraGranted
        micGranted = result[Manifest.permission.RECORD_AUDIO] == true || micGranted
        permissionAsked = true
    }

    DisposableEffect(cameraGranted, lensFacing) {
        if (!cameraGranted) {
            onDispose { }
        } else {
            val future = ProcessCameraProvider.getInstance(context)
            val executor = ContextCompat.getMainExecutor(context)
            future.addListener({
                try {
                    val cameraProvider = future.get()
                    provider = cameraProvider
                    val preview = Preview.Builder().build().also {
                        it.setSurfaceProvider(previewView.surfaceProvider)
                    }
                    val recorder = Recorder.Builder()
                        .setQualitySelector(
                            QualitySelector.fromOrderedList(
                                listOf(Quality.HD, Quality.SD, Quality.LOWEST)
                            )
                        )
                        .build()
                    val capture = VideoCapture.withOutput(recorder)
                    videoCapture = capture
                    val selector = CameraSelector.Builder()
                        .requireLensFacing(lensFacing)
                        .build()
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        selector,
                        preview,
                        capture
                    )
                } catch (e: Exception) {
                    feedback = Feedback(
                        ok = false,
                        text = e.message ?: "CameraX",
                        code = "CAMERA_ERROR"
                    )
                }
            }, executor)
            onDispose {
                videoCapture = null
                runCatching { provider?.unbindAll() }
            }
        }
    }

    fun stopRecording() {
        recording?.stop()
        recording = null
        recordingActive = false
    }

    fun startRecording() {
        val capture = videoCapture ?: return
        val dir = File(context.cacheDir, "videos").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "video_magico.mp4")
        seconds = 0
        clip = null
        feedback = null
        val output = FileOutputOptions.Builder(file).build()
        recording = capture.output.prepareRecording(context, output)
            .apply { if (micGranted) withAudioEnabled() }
            .start(ContextCompat.getMainExecutor(context)) { event ->
                if (event is VideoRecordEvent.Finalize) {
                    recordingActive = false
                    recording = null
                    if (event.hasError()) {
                        feedback = Feedback(
                            ok = false,
                            text = "CameraX error ${event.error}",
                            code = "VIDEO_UNREADABLE"
                        )
                    }
                    if (file.exists() && file.length() > 0) {
                        val retriever = MediaMetadataRetriever()
                        val durationMs = try {
                            retriever.setDataSource(file.absolutePath)
                            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                                ?.toLongOrNull() ?: 0L
                        } catch (e: Exception) {
                            0L
                        } finally {
                            runCatching { retriever.release() }
                        }
                        val durationS = ((durationMs + 500) / 1000).toInt()
                        val mb = megabytes(file.length())
                        if (durationS > 60) {
                            feedback = Feedback(
                                ok = false,
                                text = context.getString(R.string.video_too_long, durationS),
                                code = "VIDEO_TOO_LONG (cliente)"
                            )
                        } else if (file.length() > 200L * 1024L * 1024L) {
                            feedback = Feedback(
                                ok = false,
                                text = context.getString(R.string.video_too_large, mb),
                                code = "MEDIA_TOO_LARGE (cliente)"
                            )
                        } else {
                            val renamed = File(file.parentFile, "video_magico_${durationS}s.mp4")
                            if (file.renameTo(renamed)) {
                                clip = Clip(renamed, durationS, mb)
                            } else {
                                clip = Clip(file, durationS, mb)
                            }
                        }
                    }
                }
            }
        recordingActive = true
    }

    LaunchedEffect(selectedSlug) {
        if (recordingActive) stopRecording()
        clip = null
        playing = false
        feedback = null
    }

    LaunchedEffect(recordingActive) {
        if (recordingActive) {
            while (recordingActive) {
                delay(1000)
                seconds += 1
                if (seconds >= 60) {
                    stopRecording()
                    break
                }
            }
        }
    }

    val shownSeconds = clip?.duracionS ?: seconds
    val totalSeconds = 60

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AnuarioColors.Pergamino)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        CharacterPicker(
            characters = state.characters,
            selectedSlug = selectedSlug,
            onSelect = { slug ->
                vm.selectCharacter(slug)
                feedback = null
            },
            label = stringResource(R.string.select_character)
        )

        if (!cameraGranted) {
            PermissionPanel(
                title = stringResource(
                    if (permissionAsked) R.string.permission_denied_title
                    else R.string.permission_camera_title
                ),
                body = stringResource(
                    if (permissionAsked) R.string.permission_denied_body
                    else R.string.permission_camera_body
                ),
                primaryLabel = stringResource(R.string.grant_permission),
                onPrimary = {
                    permissionsLauncher.launch(
                        arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                    )
                }
            )
        }

        // Visor cinema 16:9 con HUD tabular y barra de tiempo
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f),
            shape = RoundedCornerShape(AnuarioRadius.lg),
            color = AnuarioColors.Tinta,
            border = BorderStroke(AnuarioStroke.accent, AnuarioColors.BordeFuerte),
            shadowElevation = AnuarioElevation.raised
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                when {
                    clip != null && !recordingActive -> {
                        AndroidView(
                            factory = { ctx ->
                                VideoView(ctx).apply {
                                    setVideoPath(clip?.file?.absolutePath)
                                    setOnCompletionListener { view ->
                                        playing = false
                                        view.seekTo(0)
                                    }
                                    setOnErrorListener { _, _, _ -> true }
                                }
                            },
                            update = { view ->
                                if (playing) {
                                    if (!view.isPlaying) view.start()
                                } else if (view.isPlaying) {
                                    view.pause()
                                }
                            },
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
                            IconButton(onClick = { playing = !playing }) {
                                Icon(
                                    imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = stringResource(
                                        if (playing) R.string.pause_video else R.string.play_video
                                    ),
                                    tint = AnuarioColors.Pergamino,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                    }
                    cameraGranted -> AndroidView(
                        factory = { previewView },
                        modifier = Modifier.fillMaxSize()
                    )
                    else -> Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.video_empty),
                            fontSize = 13.sp,
                            color = AnuarioColors.Pergamino.copy(alpha = 0.85f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(24.dp)
                        )
                    }
                }

                // HUD superior: temporizador tabular + límite / botón voltear lente o repetir
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    VideoTimerBadge(
                        shownSeconds = shownSeconds,
                        totalSeconds = totalSeconds,
                        recordingActive = recordingActive
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(AnuarioRadius.xs),
                            color = AnuarioColors.Scrim
                        ) {
                            Text(
                                text = stringResource(R.string.video_max_tag),
                                style = AnuarioTextStyles.TabularMeta,
                                fontSize = 11.sp,
                                color = AnuarioColors.Pergamino,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        if (clip != null && !recordingActive) {
                            OverlayCircleButton(
                                icon = Icons.Filled.Refresh,
                                contentDescription = stringResource(R.string.retake_btn),
                                onClick = {
                                    playing = false
                                    clip = null
                                    seconds = 0
                                    feedback = null
                                }
                            )
                        } else if (cameraGranted && !recordingActive) {
                            OverlayCircleButton(
                                icon = Icons.Filled.Cameraswitch,
                                contentDescription = stringResource(R.string.flip_camera_cd),
                                onClick = {
                                    lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                                        CameraSelector.LENS_FACING_FRONT
                                    } else {
                                        CameraSelector.LENS_FACING_BACK
                                    }
                                }
                            )
                        }
                    }
                }

                VideoProgressTrack(
                    shownSeconds = shownSeconds,
                    totalSeconds = totalSeconds,
                    recordingActive = recordingActive,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
        }

        // Tarjeta de reglas y metadatos del clip
        SectionCard {
            val ready = clip != null
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SpecCheckPill(stringResource(R.string.spec_format_video), verified = ready)
                SpecCheckPill(stringResource(R.string.spec_max_60s), verified = ready)
                SpecCheckPill(stringResource(R.string.spec_max_200mb), verified = ready)
            }
            val currentClip = clip
            if (currentClip != null) {
                Text(
                    text = stringResource(
                        R.string.video_meta,
                        currentClip.duracionS,
                        currentClip.megabytes
                    ),
                    style = AnuarioTextStyles.TabularMeta,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AnuarioColors.Verde
                )
            } else {
                Text(
                    text = stringResource(R.string.video_rules),
                    fontSize = 12.sp,
                    color = AnuarioColors.TintaSecundaria
                )
            }

            if (cameraGranted && !micGranted) {
                Surface(
                    shape = RoundedCornerShape(AnuarioRadius.sm),
                    color = AnuarioColors.AvisoFondo,
                    border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.Dorado.copy(alpha = 0.55f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MicOff,
                            contentDescription = null,
                            tint = AnuarioColors.DoradoOscuro,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.permission_mic_body),
                            fontSize = 12.sp,
                            color = AnuarioColors.TintaSecundaria
                        )
                    }
                }
            }
        }

        feedback?.let { FeedbackCard(it) }

        if (uploading) {
            SectionCard(borderColor = AnuarioColors.Verde.copy(alpha = 0.45f)) {
                Text(
                    text = if (progress > 0f) {
                        stringResource(R.string.upload_progress, (progress * 100).toInt())
                    } else {
                        stringResource(R.string.video_uploading)
                    },
                    style = AnuarioTextStyles.TabularMeta,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AnuarioColors.Verde
                )
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    color = AnuarioColors.Verde,
                    trackColor = AnuarioColors.TarjetaAlt,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(50))
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (recordingActive) {
                DangerButton(
                    text = stringResource(R.string.stop_recording),
                    icon = Icons.Filled.Stop,
                    onClick = { stopRecording() },
                    modifier = Modifier.weight(1f)
                )
            } else {
                SecondaryButton(
                    text = stringResource(R.string.start_recording),
                    icon = Icons.Filled.FiberManualRecord,
                    iconTint = AnuarioColors.Error,
                    enabled = !uploading,
                    onClick = {
                        if (!cameraGranted) {
                            permissionsLauncher.launch(
                                arrayOf(
                                    Manifest.permission.CAMERA,
                                    Manifest.permission.RECORD_AUDIO
                                )
                            )
                        } else {
                            startRecording()
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            PrimaryButton(
                text = stringResource(R.string.upload_video_btn),
                icon = Icons.Filled.Upload,
                enabled = clip != null && !uploading && !recordingActive && selectedSlug != null,
                onClick = {
                    val current = clip ?: return@PrimaryButton
                    val slug = selectedSlug ?: return@PrimaryButton
                    uploading = true
                    progress = 0f
                    feedback = null
                    vm.uploadVideo(
                        slug = slug,
                        file = current.file,
                        onProgress = { fraction -> progress = fraction }
                    ) { outcome ->
                        uploading = false
                        feedback = outcome.toFeedback(
                            context,
                            context.getString(R.string.video_success)
                        )
                        if (outcome == OpOutcome.Ok) onOpenDetail(slug)
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}
