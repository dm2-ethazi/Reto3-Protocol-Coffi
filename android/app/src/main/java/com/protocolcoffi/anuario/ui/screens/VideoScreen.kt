package com.protocolcoffi.anuario.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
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
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Videocam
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.media.VideoValidator
import com.protocolcoffi.anuario.ui.AppViewModel
import com.protocolcoffi.anuario.ui.a11y.anuarioFocusBorder
import com.protocolcoffi.anuario.ui.components.CaptureActionRow
import com.protocolcoffi.anuario.ui.components.CappedFontScale
import com.protocolcoffi.anuario.ui.components.CaptureButton
import com.protocolcoffi.anuario.ui.components.CaptureSubject
import com.protocolcoffi.anuario.ui.components.CharacterPicker
import com.protocolcoffi.anuario.ui.components.DangerButton
import com.protocolcoffi.anuario.ui.components.Feedback
import com.protocolcoffi.anuario.ui.components.FeedbackCard
import com.protocolcoffi.anuario.ui.components.LoadingIndicator
import com.protocolcoffi.anuario.ui.components.OverlayCircleButton
import com.protocolcoffi.anuario.ui.components.PendingUploadBanner
import com.protocolcoffi.anuario.ui.components.PermissionPanel
import com.protocolcoffi.anuario.ui.components.PrimaryButton
import com.protocolcoffi.anuario.ui.components.SecondaryButton
import com.protocolcoffi.anuario.ui.components.SegmentOption
import com.protocolcoffi.anuario.ui.components.SegmentedControl
import com.protocolcoffi.anuario.ui.components.VideoProgressTrack
import com.protocolcoffi.anuario.ui.components.VideoTimerBadge
import com.protocolcoffi.anuario.ui.components.ViewerBusy
import com.protocolcoffi.anuario.ui.components.rememberDeviceRotation
import com.protocolcoffi.anuario.ui.components.toFeedback
import com.protocolcoffi.anuario.ui.state.AppState
import com.protocolcoffi.anuario.ui.state.OpOutcome
import com.protocolcoffi.anuario.ui.state.VideoDraft
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import com.protocolcoffi.anuario.ui.theme.AnuarioRadius
import com.protocolcoffi.anuario.ui.theme.AnuarioStroke
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Procedencia del vídeo: cámara o galería. */
private enum class VideoSource { RECORD, GALLERY }

/** Busca la actividad que contiene este contexto, aunque esté envuelto por el idioma o el tema. */
private tailrec fun Context.findVideoActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findVideoActivity()
    else -> null
}

/** Indica si Android aún recomienda explicar el micrófono, es decir, si hubo un solo rechazo. */
private fun Context.canExplainMicrophone(): Boolean = findVideoActivity()?.let {
    ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.RECORD_AUDIO)
} ?: false

/** Abre la página de permisos de la aplicación en los ajustes del sistema. */
private fun Context.openAppPermissionSettings() {
    runCatching {
        startActivity(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", packageName, null)
            )
        )
    }
}

/**
 * Estudio de vídeo (máx. 60 s) sin desplazamiento: cámara grande con el botón de grabar pegado abajo
 * a la derecha, temporizador y progreso superpuestos, vista previa con play y subida con progreso.
 */
@Composable
fun VideoScreen(
    state: AppState,
    vm: AppViewModel,
    onOpenDetail: (String) -> Unit,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = false,
    active: Boolean = true,
    lockedSlug: String? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val characters = state.pickerCharacters.ifEmpty { state.characters }
    val selectedSlug = lockedSlug ?: state.selectedSlug ?: characters.firstOrNull()?.slug
    var source by remember { mutableStateOf(VideoSource.RECORD) }

    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var canSwitchCamera by remember { mutableStateOf(false) }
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
    var clip by remember {
        mutableStateOf(
            state.videoDraft?.takeIf { draft ->
                draft.slug == selectedSlug && File(draft.filePath).isFile
            }?.let { draft ->
                val file = File(draft.filePath)
                val mb = draft.sizeBytes / 1_048_576.0
                val mbLabel = if (mb < 0.1) "<0.1" else String.format(java.util.Locale.US, "%.1f", mb)
                VideoValidator.ValidatedVideo(
                    file = file,
                    durationS = draft.durationS,
                    bytes = draft.sizeBytes,
                    megabytes = mbLabel,
                    displayName = file.name
                )
            }
        )
    }
    var recordingFile by remember { mutableStateOf<File?>(null) }
    var validationFile by remember { mutableStateOf<File?>(null) }
    var galleryUri by remember { mutableStateOf<Uri?>(null) }
    val preparing = galleryUri != null || validationFile != null ||
        (recordingFile != null && !recordingActive)
    var feedback by remember { mutableStateOf<Feedback?>(null) }
    val uploading = state.uploadingVideo
    val progress = state.videoUploadProgress
    val pendingUpload = state.pendingVideoUpload
    var playing by remember { mutableStateOf(false) }
    var previousSlug by remember { mutableStateOf(selectedSlug) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                cameraGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
                micGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Al cambiar de personaje destino se detiene cualquier grabación y se descarta el clip
    // anterior para no subir por error el vídeo de un personaje a otro.
    LaunchedEffect(selectedSlug) {
        val old = previousSlug
        previousSlug = selectedSlug
        if (old != null && selectedSlug != old) {
            recordingActive = false
            recordingFile = null
            recording?.stop()
            recording = null
            validationFile = null
            galleryUri = null
            playing = false
            seconds = 0
            vm.clearVideoDraft(deleteFile = true)
            clip?.file?.let(vm::releaseVideoDraft)
            clip = null
            feedback = null
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            // Si el envío sigue abierto o se conserva como borrador tras un 401, el ViewModel retiene el archivo.
            clip?.file?.let(vm::releaseVideoDraft)
            clip = null
        }
    }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            clipChildren = true
            clipToPadding = true
            clipToOutline = true
            outlineProvider = ViewOutlineProvider.BACKGROUND
        }
    }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }

    val permissionsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        cameraGranted = result[Manifest.permission.CAMERA] == true || cameraGranted
        micGranted = result[Manifest.permission.RECORD_AUDIO] == true || micGranted
        permissionAsked = true
    }

    var micExplainable by remember { mutableStateOf(false) }
    val microphoneLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        micGranted = granted || micGranted
        // Sin explicación ni antes ni después, Android ya no muestra el diálogo: solo quedan los ajustes.
        if (!granted && !micExplainable && !context.canExplainMicrophone()) {
            context.openAppPermissionSettings()
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            clip?.file?.delete()
            clip = null
            playing = false
            feedback = null
            galleryUri = uri
        }
    }

    /** Comprueba el vídeo y lo muestra si es válido. */
    fun accept(result: VideoValidator.Result) {
        when (result) {
            is VideoValidator.Result.Ok -> {
                clip = result.video
                vm.saveVideoDraft(
                    VideoDraft(
                        slug = selectedSlug,
                        filePath = result.video.file.absolutePath,
                        durationS = result.video.durationS,
                        sizeBytes = result.video.bytes
                    )
                )
            }
            is VideoValidator.Result.TooLong -> feedback = Feedback(
                false, context.getString(R.string.video_too_long, result.durationS)
            )
            is VideoValidator.Result.TooLarge -> feedback = Feedback(
                false, context.getString(R.string.video_too_large, result.megabytes)
            )
            is VideoValidator.Result.Unreadable -> feedback = Feedback(
                false, context.getString(R.string.video_read_error)
            )
        }
    }

    LaunchedEffect(galleryUri) {
        val uri = galleryUri ?: return@LaunchedEffect
        var imported: VideoValidator.ValidatedVideo? = null
        try {
            val result = withContext(Dispatchers.IO) {
                VideoValidator.importFromUri(
                    context = context,
                    uri = uri
                ).also {
                    imported = (it as? VideoValidator.Result.Ok)?.video
                }
            }
            accept(result)
        } finally {
            if (clip?.file != imported?.file && imported?.file != vm.activeVideoUploadFile) {
                imported?.file?.delete()
            }
            if (galleryUri == uri) galleryUri = null
        }
    }

    LaunchedEffect(validationFile) {
        val file = validationFile ?: return@LaunchedEffect
        try {
            accept(withContext(Dispatchers.IO) { VideoValidator.validateLocalFile(file) })
        } finally {
            if (clip?.file != file) file.delete()
            if (validationFile == file) validationFile = null
        }
    }

    val hasClip = clip != null
    val hasPausedUpload = pendingUpload != null && !uploading && !hasClip
    DisposableEffect(cameraGranted, source, lensFacing, lifecycleOwner, active, hasClip, uploading, hasPausedUpload) {
        if (!active || !cameraGranted || source != VideoSource.RECORD || hasClip || uploading || hasPausedUpload) {
            onDispose { }
        } else {
            val future = ProcessCameraProvider.getInstance(context)
            val executor = ContextCompat.getMainExecutor(context)
            var disposed = false
            var cameraProvider: ProcessCameraProvider? = null
            var boundUseCases = emptyList<UseCase>()
            future.addListener({
                if (disposed) return@addListener
                try {
                    val currentProvider = future.get()
                    cameraProvider = currentProvider
                    val hasFront = runCatching {
                        currentProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                    }.getOrDefault(false)
                    val hasBack = runCatching {
                        currentProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
                    }.getOrDefault(false)
                    canSwitchCamera = hasFront && hasBack
                    val resolvedLens = when {
                        lensFacing == CameraSelector.LENS_FACING_BACK && hasBack -> CameraSelector.LENS_FACING_BACK
                        lensFacing == CameraSelector.LENS_FACING_FRONT && hasFront -> CameraSelector.LENS_FACING_FRONT
                        hasBack -> CameraSelector.LENS_FACING_BACK
                        hasFront -> CameraSelector.LENS_FACING_FRONT
                        else -> lensFacing
                    }
                    if (resolvedLens != lensFacing) {
                        lensFacing = resolvedLens
                        return@addListener
                    }
                    val preview = Preview.Builder().build().also {
                        it.setSurfaceProvider(previewView.surfaceProvider)
                    }
                    val recorder = Recorder.Builder()
                        .setQualitySelector(
                            QualitySelector.fromOrderedList(listOf(Quality.HD, Quality.SD, Quality.LOWEST))
                        )
                        .build()
                    val capture = VideoCapture.withOutput(recorder)
                    val selector = CameraSelector.Builder().requireLensFacing(resolvedLens).build()
                    boundUseCases = listOf(preview, capture)
                    currentProvider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
                    videoCapture = capture
                } catch (_: Exception) {
                    feedback = Feedback(false, context.getString(R.string.video_record_error))
                }
            }, executor)
            onDispose {
                disposed = true
                videoCapture = null
                recordingFile = null
                recording?.close()
                recording = null
                recordingActive = false
                cameraProvider?.unbind(*boundUseCases.toTypedArray())
            }
        }
    }

    /** Termina la grabación. */
    fun stopRecording() {
        recordingActive = false
        recording?.stop()
    }

    /** Empieza a grabar. */
    fun startRecording() {
        val capture = videoCapture ?: return
        val dir = File(context.cacheDir, "videos").apply { mkdirs() }
        val file = try {
            File.createTempFile("video_magico_", ".mp4", dir)
        } catch (_: java.io.IOException) {
            feedback = Feedback(false, context.getString(R.string.video_record_error))
            return
        }
        playing = false
        seconds = 0
        clip?.file?.delete()
        clip = null
        feedback = null
        val output = FileOutputOptions.Builder(file)
            .setDurationLimitMillis(VideoValidator.MAX_DURATION_MS)
            .build()
        recordingFile = file
        recordingActive = true
        try {
            recording = capture.output.prepareRecording(context, output)
                .apply { if (micGranted) withAudioEnabled() }
                .start(ContextCompat.getMainExecutor(context)) { event ->
                    if (recordingFile != file) {
                        if (event is VideoRecordEvent.Finalize) file.delete()
                        return@start
                    }
                    when (event) {
                        is VideoRecordEvent.Status -> {
                            seconds = (event.recordingStats.recordedDurationNanos / 1_000_000_000L).toInt()
                        }
                        is VideoRecordEvent.Finalize -> {
                            recordingActive = false
                            recording = null
                            recordingFile = null
                            if (event.error == VideoRecordEvent.Finalize.ERROR_NONE ||
                                event.error == VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED
                            ) {
                                validationFile = file
                            } else {
                                file.delete()
                                feedback = Feedback(false, context.getString(R.string.video_record_error))
                            }
                        }
                    }
                }
        } catch (_: RuntimeException) {
            recordingActive = false
            recordingFile = null
            file.delete()
            feedback = Feedback(false, context.getString(R.string.video_record_error))
        }
    }

    val shownSeconds = clip?.durationS ?: seconds
    val totalSeconds = (VideoValidator.MAX_DURATION_MS / 1000).toInt()

    // La foto y el vídeo quedan derechos con el móvil tumbado; no se cambia a mitad de una grabación.
    val rotation by rememberDeviceRotation()
    LaunchedEffect(rotation, videoCapture, recordingActive) {
        if (!recordingActive) videoCapture?.targetRotation = rotation
    }

    val needsPermission = !hasPausedUpload && source == VideoSource.RECORD && !cameraGranted
    val previewing = clip != null && !recordingActive
    val compactPermission = needsPermission && LocalDensity.current.fontScale >= 1.5f
    val liveCamera = !hasPausedUpload && !previewing && source == VideoSource.RECORD && cameraGranted && active && !uploading
    val opening = liveCamera && videoCapture == null && !preparing
    val pickVideo = {
        galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
    }
    val discardClip = {
        playing = false
        vm.clearVideoDraft(deleteFile = true)
        clip?.file?.delete()
        clip = null
        seconds = 0
        feedback = null
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AnuarioColors.Pergamino)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (compactPermission) {
            // Con letra muy grande solo cabe el aviso; su botón secundario lleva a la galería.
        } else if (lockedSlug != null) {
            state.personaje(lockedSlug)?.let { CaptureSubject(it) }
        } else {
            CharacterPicker(
                characters = characters,
                onSearchQueryChange = vm::ensurePickerCharacters,
                loading = state.pickerLoading,
                selectedSlug = selectedSlug,
                onSelect = { slug ->
                    vm.selectCharacter(slug)
                    feedback = null
                },
                label = stringResource(R.string.select_character)
            )
        }

        if (!previewing && !uploading && !hasPausedUpload && !compactPermission) SegmentedControl(
            options = listOf(
                SegmentOption(VideoSource.RECORD, stringResource(R.string.video_tab_record), Icons.Filled.FiberManualRecord),
                SegmentOption(VideoSource.GALLERY, stringResource(R.string.video_tab_gallery), Icons.Filled.PhotoLibrary)
            ),
            selected = source,
            enabled = !recordingActive && !preparing && !uploading,
            onSelect = {
                if (it != source) {
                    discardClip()
                    source = it
                }
            }
        )

        if (hasPausedUpload) {
            val paused = checkNotNull(pendingUpload)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                PendingUploadBanner(
                    pending = paused,
                    onResume = {
                        feedback = null
                        val resumeSlug = paused.slug
                        vm.resumeVideoUpload { outcome ->
                            feedback = if (outcome is OpOutcome.Failure && outcome.code == "UPLOAD_CANCELLED") {
                                Feedback(false, context.getString(R.string.video_upload_cancelled))
                            } else {
                                outcome.toFeedback(context, context.getString(R.string.video_success))
                            }
                            if (outcome == OpOutcome.Ok) onOpenDetail(resumeSlug)
                        }
                    },
                    onDiscard = {
                        vm.discardPendingVideoUpload()
                        feedback = Feedback(false, context.getString(R.string.video_upload_cancelled))
                    }
                )
            }
        } else if (needsPermission) {
            CappedFontScale(compactPermission) { PermissionPanel(
                title = stringResource(
                    if (permissionAsked) R.string.permission_denied_title
                    else R.string.permission_camera_title
                ),
                body = stringResource(
                    if (permissionAsked) R.string.permission_denied_body
                    else R.string.video_camera_permission_body
                ),
                primaryLabel = stringResource(
                    if (permissionAsked) R.string.open_app_settings else R.string.grant_permission
                ),
                onPrimary = {
                    if (permissionAsked) {
                        context.openAppPermissionSettings()
                    } else {
                        permissionsLauncher.launch(
                            arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                        )
                    }
                },
                secondaryLabel = stringResource(R.string.use_gallery),
                onSecondary = { source = VideoSource.GALLERY }
            ) }
        } else {
            val shape = RoundedCornerShape(AnuarioRadius.lg)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(shape)
                    .background(AnuarioColors.Tinta)
                    .border(BorderStroke(AnuarioStroke.hairline, AnuarioColors.BordeFuerte), shape)
            ) {
                when {
                    previewing -> {
                        val path = clip?.file?.absolutePath
                        key(path) {
                            var previewPlayer by remember { mutableStateOf<VideoView?>(null) }
                            DisposableEffect(path, lifecycleOwner) {
                                val observer = LifecycleEventObserver { _, event ->
                                    if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                                        previewPlayer?.pause()
                                        playing = false
                                    }
                                }
                                lifecycleOwner.lifecycle.addObserver(observer)
                                onDispose {
                                    lifecycleOwner.lifecycle.removeObserver(observer)
                                    previewPlayer?.stopPlayback()
                                }
                            }
                            AndroidView(
                                factory = { ctx ->
                                    VideoView(ctx).apply {
                                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                                        // Se salta al primer fotograma para que la vista previa no sea negra.
                                        setOnPreparedListener { it.seekTo(1) }
                                        setOnCompletionListener { view ->
                                            playing = false
                                            view.seekTo(0)
                                        }
                                        setOnErrorListener { _, _, _ ->
                                            playing = false
                                            feedback = Feedback(false, context.getString(R.string.video_read_error))
                                            true
                                        }
                                        setVideoPath(path)
                                    }.also { previewPlayer = it }
                                },
                                update = { view ->
                                    if (playing && !view.isPlaying) view.start()
                                    else if (!playing && view.isPlaying) view.pause()
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        VideoTimerBadge(
                            shownSeconds = shownSeconds,
                            totalSeconds = totalSeconds,
                            recordingActive = false,
                            reducedMotion = reducedMotion,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp)
                        )
                        Surface(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(64.dp),
                            shape = CircleShape,
                            color = AnuarioColors.Scrim,
                            border = BorderStroke(AnuarioStroke.accent, AnuarioColors.Dorado)
                        ) {
                            IconButton(
                                onClick = { playing = !playing },
                                modifier = Modifier.anuarioFocusBorder(CircleShape)
                            ) {
                                Icon(
                                    imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = stringResource(
                                        if (playing) R.string.pause_video else R.string.play_video
                                    ),
                                    tint = AnuarioColors.Pergamino,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                        }
                    }

                    liveCamera -> {
                        AndroidView(
                            factory = { previewView },
                            modifier = Modifier.fillMaxSize().clipToBounds()
                        )
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            VideoTimerBadge(
                                shownSeconds = shownSeconds,
                                totalSeconds = totalSeconds,
                                recordingActive = recordingActive,
                                reducedMotion = reducedMotion
                            )
                            if (!micGranted) {
                                Surface(
                                    onClick = {
                                        micExplainable = context.canExplainMicrophone()
                                        microphoneLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    },
                                    enabled = !recordingActive,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .anuarioFocusBorder(RoundedCornerShape(AnuarioRadius.sm)),
                                    shape = RoundedCornerShape(AnuarioRadius.sm),
                                    color = AnuarioColors.AvisoFondo,
                                    border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.Dorado.copy(alpha = 0.55f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.MicOff,
                                            contentDescription = null,
                                            tint = AnuarioColors.DoradoOscuro,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Column {
                                            Text(
                                                text = stringResource(R.string.permission_mic_body),
                                                fontSize = 11.sp,
                                                lineHeight = 14.sp,
                                                color = AnuarioColors.TintaSecundaria
                                            )
                                            if (!recordingActive) {
                                                Text(
                                                    text = stringResource(R.string.enable_microphone),
                                                    fontSize = 14.sp,
                                                    lineHeight = 20.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = AnuarioColors.DoradoOscuro
                                                )
                                            }
                                        }
                                    }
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
                        if (!preparing && videoCapture != null) {
                            if (recordingActive) {
                                CaptureButton(
                                    icon = Icons.Filled.Stop,
                                    tint = AnuarioColors.Error,
                                    contentDescription = stringResource(R.string.stop_recording),
                                    onClick = { stopRecording() },
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(end = 16.dp, bottom = 30.dp)
                                )
                            } else {
                                CaptureButton(
                                    icon = Icons.Filled.FiberManualRecord,
                                    tint = AnuarioColors.Error,
                                    contentDescription = stringResource(R.string.start_recording),
                                    onClick = { startRecording() },
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(end = 16.dp, bottom = 30.dp)
                                )
                            }
                            if (!recordingActive && canSwitchCamera) {
                                OverlayCircleButton(
                                    icon = Icons.Filled.Cameraswitch,
                                    contentDescription = stringResource(R.string.flip_camera_cd),
                                    onClick = {
                                        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                                            CameraSelector.LENS_FACING_FRONT
                                        } else {
                                            CameraSelector.LENS_FACING_BACK
                                        }
                                    },
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(start = 16.dp, bottom = 30.dp)
                                )
                            }
                        }
                    }

                    else -> Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = if (source == VideoSource.GALLERY) Icons.Filled.PhotoLibrary
                            else Icons.Filled.Videocam,
                            contentDescription = null,
                            tint = AnuarioColors.Dorado,
                            modifier = Modifier.size(36.dp)
                        )
                        if (!uploading) {
                            Text(
                                text = stringResource(R.string.video_empty),
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = AnuarioColors.Pergamino.copy(alpha = 0.9f),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 10.dp)
                            )
                        }
                    }
                }
                when {
                    preparing -> ViewerBusy(stringResource(R.string.preparing_video))
                    opening -> ViewerBusy(stringResource(R.string.opening_camera))
                }
            }

            when {
                uploading -> Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LoadingIndicator(
                        text = when {
                            progress >= 1f -> stringResource(R.string.finishing_upload)
                            progress > 0f -> stringResource(R.string.upload_progress, (progress * 100).toInt())
                            else -> stringResource(R.string.video_uploading)
                        }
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
                    if (state.activeVideoUploadCancelable) {
                        DangerButton(
                            text = stringResource(R.string.cancel_upload),
                            onClick = vm::cancelVideoUpload,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                previewing -> CaptureActionRow { buttonModifier ->
                    SecondaryButton(
                        text = stringResource(
                            if (source == VideoSource.RECORD) R.string.retake_btn else R.string.pick_video_btn
                        ),
                        icon = if (source == VideoSource.RECORD) Icons.Filled.Refresh else Icons.Filled.PhotoLibrary,
                        onClick = {
                            discardClip()
                            if (source == VideoSource.GALLERY) pickVideo()
                        },
                        modifier = buttonModifier
                    )
                    PrimaryButton(
                        text = stringResource(R.string.upload_video_btn),
                        icon = Icons.Filled.Upload,
                        enabled = selectedSlug != null,
                        onClick = {
                            val current = clip ?: return@PrimaryButton
                            val slug = selectedSlug ?: return@PrimaryButton
                            playing = false
                            feedback = null
                            vm.clearVideoDraft(deleteFile = false)
                            clip = null
                            vm.uploadVideo(
                                slug = slug,
                                file = current.file,
                                durationS = current.durationS
                            ) { outcome ->
                                if (current.file != vm.activeVideoUploadFile &&
                                    current.file.absolutePath != vm.state.value.pendingVideoUpload?.filePath
                                ) {
                                    current.file.delete()
                                }
                                feedback = if (outcome is OpOutcome.Failure && outcome.code == "UPLOAD_CANCELLED") {
                                    Feedback(false, context.getString(R.string.video_upload_cancelled))
                                } else {
                                    outcome.toFeedback(context, context.getString(R.string.video_success))
                                }
                                if (outcome == OpOutcome.Ok) onOpenDetail(slug)
                            }
                        },
                        modifier = buttonModifier
                    )
                }

                source == VideoSource.GALLERY -> PrimaryButton(
                    text = stringResource(R.string.pick_video_btn),
                    icon = Icons.Filled.PhotoLibrary,
                    enabled = !preparing,
                    onClick = pickVideo,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        feedback?.let { FeedbackCard(it) }
    }
}
