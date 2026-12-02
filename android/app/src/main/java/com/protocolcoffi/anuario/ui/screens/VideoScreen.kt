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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.ui.AppState
import com.protocolcoffi.anuario.ui.AppViewModel
import com.protocolcoffi.anuario.ui.OpOutcome
import com.protocolcoffi.anuario.ui.components.CharacterPicker
import com.protocolcoffi.anuario.ui.components.Feedback
import com.protocolcoffi.anuario.ui.components.FeedbackCard
import com.protocolcoffi.anuario.ui.components.PermissionPanel
import com.protocolcoffi.anuario.ui.components.PrimaryButton
import com.protocolcoffi.anuario.ui.components.SecondaryButton
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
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

    DisposableEffect(cameraGranted) {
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
                    // El emulador no siempre ofrece SD: se acepta la mejor calidad disponible.
                    val recorder = Recorder.Builder()
                        .setQualitySelector(
                            QualitySelector.fromOrderedList(
                                listOf(Quality.HD, Quality.SD, Quality.LOWEST)
                            )
                        )
                        .build()
                    val capture = VideoCapture.withOutput(recorder)
                    videoCapture = capture
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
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
                        // Se recalcula el nombre con la duración real, como en el prototipo.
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
                        } else if (file.length() > 64L * 1024L * 1024L) {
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
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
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

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .background(AnuarioColors.Tinta)
                .border(1.dp, AnuarioColors.Dorado.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
        ) {
            when {
                clip != null && !recordingActive -> {
                    AndroidView(
                                                    factory = { ctx ->
                            VideoView(ctx).apply {
                                setVideoPath(clip?.file?.absolutePath)
                                setOnCompletionListener { playing = false }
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
                    IconButton(
                        onClick = { playing = !playing },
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
                        fontSize = 12.sp,
                        color = AnuarioColors.Pergamino.copy(alpha = 0.8f),
                        modifier = Modifier.padding(24.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(AnuarioColors.Tinta.copy(alpha = 0.62f))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (recordingActive) {
                        Box(
                            Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(AnuarioColors.Error)
                        )
                    }
                    Text(
                        text = String.format(
                            Locale.US,
                            "%02d:%02d / %02d:%02d",
                            shownSeconds / 60,
                            shownSeconds % 60,
                            totalSeconds / 60,
                            totalSeconds % 60
                        ),
                        color = AnuarioColors.Pergamino,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Text(
                    text = "maxDuration(60_000)",
                    color = AnuarioColors.Pergamino.copy(alpha = 0.8f),
                    fontSize = 9.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(AnuarioColors.Tinta.copy(alpha = 0.45f))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = clip?.file?.name ?: "video_magico.mp4",
                    color = AnuarioColors.Pergamino,
                    fontSize = 10.sp,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .clip(RoundedCornerShape(4.dp))
                        .background(AnuarioColors.Tinta.copy(alpha = 0.5f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(AnuarioColors.Pergamino.copy(alpha = 0.35f))
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(
                                (shownSeconds.toFloat() / totalSeconds).coerceIn(0f, 1f)
                            )
                            .height(5.dp)
                            .background(AnuarioColors.Dorado)
                    )
                }
            }
        }

        androidx.compose.material3.Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = AnuarioColors.Tarjeta,
            border = androidx.compose.foundation.BorderStroke(
                1.dp,
                AnuarioColors.Dorado.copy(alpha = 0.45f)
            )
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(R.string.video_rules),
                    fontSize = 12.sp,
                    color = AnuarioColors.Tinta
                )
                clip?.let {
                    Text(
                        text = stringResource(R.string.video_meta, it.duracionS, it.megabytes),
                        fontSize = 12.sp,
                        color = AnuarioColors.Tinta.copy(alpha = 0.75f)
                    )
                }
            }
        }

        feedback?.let { FeedbackCard(it) }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton(
                text = stringResource(
                    if (recordingActive) R.string.stop_recording else R.string.start_recording
                ),
                icon = Icons.Filled.FiberManualRecord,
                iconTint = AnuarioColors.Error,
                onClick = {
                    if (recordingActive) {
                        stopRecording()
                    } else {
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
                    }
                },
                modifier = Modifier.weight(1f)
            )
            PrimaryButton(
                text = stringResource(R.string.upload_video_btn),
                icon = Icons.Filled.Upload,
                enabled = clip != null && !uploading && !recordingActive && selectedSlug != null,
                onClick = {
                    val current = clip ?: return@PrimaryButton
                    val slug = selectedSlug ?: return@PrimaryButton
                    uploading = true
                    feedback = null
                    vm.uploadVideo(slug, current.file) { outcome ->
                        uploading = false
                        feedback = when (outcome) {
                            OpOutcome.Ok -> Feedback(
                                ok = true,
                                text = context.getString(R.string.video_success)
                            )
                            is OpOutcome.Failure -> Feedback(
                                ok = false,
                                text = outcome.serverMessage ?: outcome.code,
                                code = "${outcome.httpStatus} ${outcome.code}" +
                                    (outcome.requestId?.let { " · $it" } ?: "")
                            )
                        }
                        if (outcome == OpOutcome.Ok) onOpenDetail(slug)
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }

        if (uploading) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(
                    color = AnuarioColors.Verde,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp)
                )
                Text(stringResource(R.string.video_uploading), fontSize = 12.sp)
            }
        }

        if (cameraGranted && !micGranted) {
            Text(
                text = stringResource(R.string.permission_mic_body),
                fontSize = 11.sp,
                color = AnuarioColors.Tinta.copy(alpha = 0.7f)
            )
        }
    }
}
