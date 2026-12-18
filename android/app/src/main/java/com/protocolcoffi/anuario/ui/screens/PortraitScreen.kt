package com.protocolcoffi.anuario.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.ViewOutlineProvider
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.media.PortraitProcessor
import com.protocolcoffi.anuario.ui.AppViewModel
import com.protocolcoffi.anuario.ui.components.CaptureActionRow
import com.protocolcoffi.anuario.ui.components.CappedFontScale
import com.protocolcoffi.anuario.ui.components.CaptureButton
import com.protocolcoffi.anuario.ui.components.CaptureSubject
import com.protocolcoffi.anuario.ui.components.CharacterPicker
import com.protocolcoffi.anuario.ui.components.CropWindowOverlay
import com.protocolcoffi.anuario.ui.components.Feedback
import com.protocolcoffi.anuario.ui.components.FeedbackCard
import com.protocolcoffi.anuario.ui.components.LoadingIndicator
import com.protocolcoffi.anuario.ui.components.OverlayCircleButton
import com.protocolcoffi.anuario.ui.components.PermissionPanel
import com.protocolcoffi.anuario.ui.components.PrimaryButton
import com.protocolcoffi.anuario.ui.components.SecondaryButton
import com.protocolcoffi.anuario.ui.components.SegmentOption
import com.protocolcoffi.anuario.ui.components.SegmentedControl
import com.protocolcoffi.anuario.ui.components.StudioCropOverlay
import com.protocolcoffi.anuario.ui.components.ViewerBusy
import com.protocolcoffi.anuario.ui.components.rememberDeviceRotation
import com.protocolcoffi.anuario.ui.components.toFeedback
import com.protocolcoffi.anuario.ui.state.AppState
import com.protocolcoffi.anuario.ui.state.OpOutcome
import com.protocolcoffi.anuario.ui.state.PortraitDraft
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import com.protocolcoffi.anuario.ui.theme.AnuarioRadius
import com.protocolcoffi.anuario.ui.theme.AnuarioStroke
import com.protocolcoffi.anuario.ui.theme.AnuarioTextStyles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

/** Foto de origen, con su nombre y su procedencia. */
private data class PortraitSource(val file: File, val name: String, val origin: String)
/** Ampliación y desplazamiento del recorte. */
private data class CropTransform(val zoom: Float, val panX: Float, val panY: Float)

/**
 * Estudio de autorretrato 1:1 sin desplazamiento: visor grande con el disparador pegado abajo a la
 * derecha, vista previa con recorte táctil (pellizco, arrastre, doble toque) y botones de envío.
 */
@OptIn(FlowPreview::class)
@Composable
fun PortraitScreen(
    state: AppState,
    vm: AppViewModel,
    onOpenDetail: (String) -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = true,
    lockedSlug: String? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val characters = state.pickerCharacters.ifEmpty { state.characters }
    val selectedSlug = lockedSlug ?: state.selectedSlug ?: characters.firstOrNull()?.slug

    val restoredDraft = remember(selectedSlug) {
        state.portraitDraft?.takeIf { draft ->
            draft.slug == selectedSlug && File(draft.filePath).isFile
        }
    }
    var source by remember { mutableStateOf(restoredDraft?.origin ?: "camara") }
    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_FRONT) }
    var canSwitchCamera by remember { mutableStateOf(false) }
    var cameraGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionAsked by remember { mutableStateOf(false) }
    var processed by remember { mutableStateOf<PortraitProcessor.Processed?>(null) }
    var sourcePhoto by remember {
        mutableStateOf(
            restoredDraft?.let { PortraitSource(File(it.filePath), it.name, it.origin) }
        )
    }
    var imageBounds by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var pendingGallery by remember { mutableStateOf<Uri?>(null) }
    var captureFile by remember { mutableStateOf<File?>(null) }
    var processedTransform by remember { mutableStateOf<CropTransform?>(null) }
    var processing by remember { mutableStateOf(false) }
    var cropZoom by remember { mutableFloatStateOf(restoredDraft?.zoom ?: 1f) }
    var cropPanX by remember { mutableFloatStateOf(restoredDraft?.panX ?: 0f) }
    var cropPanY by remember { mutableFloatStateOf(restoredDraft?.panY ?: 0f) }
    var cropInteracting by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<Feedback?>(null) }
    val uploading = state.uploadingPortrait
    var cameraError by remember { mutableStateOf(false) }
    var previousSlug by remember { mutableStateOf(selectedSlug) }

    val maxSafeZoom = remember(imageBounds) {
        val bounds = imageBounds ?: return@remember PortraitProcessor.MAX_ZOOM
        val minSide = min(bounds.first, bounds.second).toFloat()
        (minSide / PortraitProcessor.MIN_SIDE.toFloat()).coerceIn(1f, PortraitProcessor.MAX_ZOOM)
    }

    /** Vuelve al recorte inicial. */
    fun resetCrop() {
        cropZoom = 1f
        cropPanX = 0f
        cropPanY = 0f
    }

    /** Descarta el recorte y libera la imagen. */
    fun discardCrop() {
        processed?.file?.let(vm::releasePortraitDraft)
        processed = null
        processedTransform = null
    }

    /** Quita la foto elegida. */
    fun clearPhoto() {
        vm.clearPortraitDraft(deleteFile = true)
        sourcePhoto?.file?.delete()
        pendingGallery = null
        captureFile = null
        discardCrop()
        sourcePhoto = null
        imageBounds = null
        processing = false
        feedback = null
        resetCrop()
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                cameraGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(selectedSlug) {
        val old = previousSlug
        previousSlug = selectedSlug
        if (old != selectedSlug) {
            clearPhoto()
        }
    }

    LaunchedEffect(sourcePhoto, selectedSlug, cropZoom, cropPanX, cropPanY) {
        val photo = sourcePhoto
        if (photo != null && photo.file.isFile) {
            vm.savePortraitDraft(
                PortraitDraft(
                    slug = selectedSlug,
                    filePath = photo.file.absolutePath,
                    name = photo.name,
                    origin = photo.origin,
                    zoom = cropZoom,
                    panX = cropPanX,
                    panY = cropPanY
                )
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            // Conserva `sourcePhoto` si sigue como borrador en el ViewModel (p. ej., tras un 401).
            discardCrop()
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
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }

    LaunchedEffect(pendingGallery) {
        val uri = pendingGallery ?: return@LaunchedEffect
        var imported: File? = null
        try {
            val file = withContext(Dispatchers.IO) {
                PortraitProcessor.importGalleryFile(context, uri).also { imported = it }
            }
            sourcePhoto = PortraitSource(file, context.getString(R.string.gallery_tab), "galeria")
        } catch (_: PortraitProcessor.RawInputTooLarge) {
            feedback = Feedback(false, context.getString(R.string.portrait_input_too_large))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            feedback = Feedback(false, context.getString(R.string.portrait_read_error))
        } finally {
            if (sourcePhoto?.file != imported) imported?.delete()
            if (pendingGallery == uri) pendingGallery = null
        }
    }

    LaunchedEffect(sourcePhoto) {
        val photo = sourcePhoto ?: return@LaunchedEffect
        val bounds = try {
            withContext(Dispatchers.IO) { PortraitProcessor.inspectOrientedBounds(photo.file) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = when (e) {
                is PortraitProcessor.UnsupportedInput -> R.string.portrait_unsupported
                is PortraitProcessor.RawInputTooLarge -> R.string.portrait_input_too_large
                else -> R.string.portrait_read_error
            }
            val text = context.getString(message)
            clearPhoto()
            feedback = Feedback(false, text)
            return@LaunchedEffect
        }
        val shortSide = minOf(bounds.first, bounds.second)
        if (shortSide < PortraitProcessor.MIN_SIDE) {
            val text = context.getString(R.string.portrait_too_small, shortSide)
            clearPhoto()
            feedback = Feedback(false, text)
            return@LaunchedEffect
        }
        imageBounds = bounds
        snapshotFlow { CropTransform(cropZoom, cropPanX, cropPanY) }
            .debounce(180)
            .collect { transform ->
                processing = true
                var generated: File? = null
                try {
                    val result = withContext(Dispatchers.IO) {
                        PortraitProcessor.process(context, photo.file, transform.zoom, photo.name,
                            transform.panX, transform.panY).also {
                            generated = (it as? PortraitProcessor.Result.Ok)?.processed?.file
                        }
                    }
                    val current = CropTransform(cropZoom, cropPanX, cropPanY)
                    if (sourcePhoto != photo || current != transform) return@collect
                    discardCrop()
                    when (result) {
                        is PortraitProcessor.Result.Ok -> {
                            processed = result.processed
                            processedTransform = transform
                            feedback = null
                        }
                        is PortraitProcessor.Result.TooSmall -> feedback = Feedback(
                            false, context.getString(R.string.portrait_too_small, result.side)
                        )
                        is PortraitProcessor.Result.TooLarge -> feedback = Feedback(
                            false, context.getString(R.string.portrait_too_large, result.megabytes)
                        )
                        PortraitProcessor.Result.Unsupported -> feedback = Feedback(
                            false, context.getString(R.string.portrait_unsupported)
                        )
                        is PortraitProcessor.Result.Failed -> feedback = Feedback(
                            false, context.getString(R.string.portrait_read_error)
                        )
                    }
                } finally {
                    if (processed?.file != generated) generated?.delete()
                    if (sourcePhoto == photo) processing = false
                }
            }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        cameraGranted = granted
        permissionAsked = true
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            clearPhoto()
            source = "galeria"
            pendingGallery = uri
        }
    }

    DisposableEffect(cameraGranted, source, lensFacing, lifecycleOwner, active, sourcePhoto, uploading) {
        if (!active || !cameraGranted || source != "camara" || sourcePhoto != null || uploading) {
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
                        lensFacing == CameraSelector.LENS_FACING_FRONT && hasFront -> CameraSelector.LENS_FACING_FRONT
                        lensFacing == CameraSelector.LENS_FACING_BACK && hasBack -> CameraSelector.LENS_FACING_BACK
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
                    val capture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .build()
                    val selector = CameraSelector.Builder()
                        .requireLensFacing(resolvedLens)
                        .build()
                    boundUseCases = listOf(preview, capture)
                    currentProvider.bindToLifecycle(
                        lifecycleOwner,
                        selector,
                        preview,
                        capture
                    )
                    imageCapture = capture
                    cameraError = false
                } catch (_: Exception) {
                    cameraError = true
                }
            }, executor)
            onDispose {
                disposed = true
                imageCapture = null
                cameraError = false
                cameraProvider?.unbind(*boundUseCases.toTypedArray())
            }
        }
    }

    /** Hace la foto. */
    fun capture() {
        val capture = imageCapture ?: return
        val dir = File(context.cacheDir, "camara").apply { mkdirs() }
        val file = try {
            File.createTempFile("IMG_CAMERA_", ".jpg", dir)
        } catch (_: java.io.IOException) {
            feedback = Feedback(false, context.getString(R.string.portrait_read_error))
            return
        }
        clearPhoto()
        captureFile = file
        capture.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    if (captureFile != file) {
                        file.delete()
                        return
                    }
                    captureFile = null
                    sourcePhoto = PortraitSource(file, file.name, "camara")
                }

                override fun onError(exception: ImageCaptureException) {
                    file.delete()
                    if (captureFile != file) return
                    captureFile = null
                    feedback = Feedback(false, context.getString(R.string.portrait_read_error))
                }
            }
        )
    }

    val rotation by rememberDeviceRotation()
    LaunchedEffect(rotation, imageCapture) { imageCapture?.targetRotation = rotation }

    val currentTransform = CropTransform(cropZoom, cropPanX, cropPanY)
    val cropReady = processed != null && processedTransform == currentTransform && !processing && !cropInteracting
    val isAdjusted = cropZoom > 1.02f || abs(cropPanX) > 0.01f || abs(cropPanY) > 0.01f
    val showingCrop = sourcePhoto != null && imageBounds != null
    val needsPermission = source == "camara" && !cameraGranted && sourcePhoto == null
    val capturing = captureFile != null
    val opening = source == "camara" && cameraGranted && active && sourcePhoto == null &&
        imageCapture == null && !cameraError && !uploading
    val loadingPhoto = pendingGallery != null ||
        (sourcePhoto != null && imageBounds == null && feedback == null)
    val error = feedback ?: if (cameraError && source == "camara" && sourcePhoto == null) {
        Feedback(false, stringResource(R.string.camera_error_generic))
    } else null

    val pickGallery = {
        galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    val compactPermission = needsPermission && LocalDensity.current.fontScale >= 1.5f

    // Sin desplazamiento: el visor ocupa el alto sobrante y los botones nunca se salen.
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

        if (sourcePhoto == null && !uploading && !compactPermission) SegmentedControl(
            options = listOf(
                SegmentOption("camara", stringResource(R.string.camera_tab), Icons.Filled.PhotoCamera),
                SegmentOption("galeria", stringResource(R.string.gallery_tab), Icons.Filled.PhotoLibrary)
            ),
            selected = source,
            onSelect = {
                if (source != it) {
                    clearPhoto()
                    source = it
                }
            },
            enabled = !uploading && !capturing && pendingGallery == null
        )

        if (needsPermission) {
            CappedFontScale(compactPermission) { PermissionPanel(
                title = stringResource(
                    if (permissionAsked) R.string.permission_denied_title
                    else R.string.permission_camera_title
                ),
                body = stringResource(
                    if (permissionAsked) R.string.permission_denied_body
                    else R.string.permission_camera_body
                ),
                primaryLabel = stringResource(
                    if (permissionAsked) R.string.open_app_settings else R.string.grant_permission
                ),
                onPrimary = {
                    if (permissionAsked) {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null)
                                )
                            )
                        }
                    } else {
                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    }
                },
                secondaryLabel = stringResource(R.string.use_gallery),
                onSecondary = { source = "galeria" }
            ) }
        } else {
            // El visor ocupa el alto sobrante pero sin estirarse: los botones quedan pegados debajo.
            val liveCamera = !showingCrop && sourcePhoto == null && source == "camara" && cameraGranted && active
            val shape = RoundedCornerShape(AnuarioRadius.lg)
            val canShoot = !capturing && !uploading && imageCapture != null
            val shutter: @Composable (Modifier) -> Unit = { m ->
                if (canShoot) {
                    CaptureButton(
                        icon = Icons.Filled.PhotoCamera,
                        tint = AnuarioColors.Verde,
                        contentDescription = stringResource(R.string.capture_btn),
                        onClick = { capture() },
                        modifier = m
                    )
                }
            }
            val flip: @Composable (Modifier) -> Unit = { m ->
                if (canShoot && canSwitchCamera) {
                    OverlayCircleButton(
                        icon = Icons.Filled.Cameraswitch,
                        contentDescription = stringResource(R.string.flip_camera_cd),
                        onClick = {
                            lensFacing = if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
                                CameraSelector.LENS_FACING_BACK
                            } else {
                                CameraSelector.LENS_FACING_FRONT
                            }
                        },
                        modifier = m
                    )
                }
            }
            val onZoomStep: (Float) -> Unit = { delta ->
                val next = (cropZoom + delta).coerceIn(1f, maxSafeZoom)
                cropZoom = next
                if (next <= 1.01f && imageBounds?.let { it.first == it.second } == true) {
                    cropPanX = 0f
                    cropPanY = 0f
                }
            }
            // `overlay`: los controles van sobre el visor; si no hay alto, van a su derecha.
            val viewer: @Composable (Modifier, Boolean) -> Unit = { frame, overlay ->
                Box(
                    modifier = frame
                        .clip(shape)
                        .background(AnuarioColors.Tinta)
                        .border(BorderStroke(AnuarioStroke.hairline, AnuarioColors.BordeFuerte), shape)
                ) {
                    when {
                        showingCrop -> {
                            InteractivePortraitCropper(
                                uri = Uri.fromFile(checkNotNull(sourcePhoto).file),
                                imageBounds = imageBounds,
                                zoom = cropZoom,
                                panX = cropPanX,
                                panY = cropPanY,
                                maxZoom = maxSafeZoom,
                                enabled = !uploading,
                                interacting = cropInteracting,
                                onInteractingChange = { cropInteracting = it },
                                onTransform = { z, px, py ->
                                    cropZoom = z
                                    cropPanX = px
                                    cropPanY = py
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                            if (overlay) {
                                CropHud(zoom = cropZoom, processing = processing)
                                CropControls(
                                    zoom = cropZoom,
                                    maxZoom = maxSafeZoom,
                                    isAdjusted = isAdjusted,
                                    enabled = !uploading,
                                    vertical = false,
                                    onZoomStep = onZoomStep,
                                    onReset = { resetCrop() },
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = 22.dp)
                                )
                            }
                        }

                        liveCamera -> {
                            AndroidView(
                                factory = { previewView },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clipToBounds()
                            )
                            StudioCropOverlay(showThirdsGrid = true, inset = 6.dp)
                            if (overlay) {
                                shutter(
                                    Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(16.dp)
                                )
                                flip(
                                    Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(16.dp)
                                )
                            }
                        }

                        sourcePhoto == null -> Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = if (source == "galeria") Icons.Filled.PhotoLibrary
                                else Icons.Filled.PhotoCamera,
                                contentDescription = null,
                                tint = AnuarioColors.Dorado,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = stringResource(
                                    if (source == "galeria") R.string.portrait_empty else R.string.portrait_hint
                                ),
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = AnuarioColors.Pergamino.copy(alpha = 0.9f),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 10.dp)
                            )
                        }
                    }
                    when {
                        capturing || loadingPhoto -> ViewerBusy(stringResource(R.string.preparing_photo))
                        opening -> ViewerBusy(stringResource(R.string.opening_camera))
                    }
                }
            }
            // El visor de cámara es 3:4, como la foto; el cuadrado 1:1 que se guarda va centrado.
            val ratio = if (liveCamera) 3f / 4f else 1f
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
            ) {
                val avail = maxHeight
                if (avail >= 300.dp) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                        viewer(Modifier.aspectRatio(ratio), true)
                    }
                } else {
                    // Móvil pequeño con letra grande: visor a lo alto disponible y controles a su derecha.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(avail),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        viewer(Modifier.fillMaxHeight().aspectRatio(ratio), false)
                        if (showingCrop) {
                            CropControls(
                                zoom = cropZoom,
                                maxZoom = maxSafeZoom,
                                isAdjusted = isAdjusted,
                                enabled = !uploading,
                                vertical = avail >= 170.dp,
                                onZoomStep = onZoomStep,
                                onReset = { resetCrop() }
                            )
                        } else if (liveCamera) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                shutter(Modifier)
                                flip(Modifier)
                            }
                        }
                    }
                }
            }

            when {
                uploading -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp),
                    contentAlignment = Alignment.Center
                ) {
                    LoadingIndicator(text = stringResource(R.string.uploading_portrait))
                }

                sourcePhoto != null -> CaptureActionRow { buttonModifier ->
                    SecondaryButton(
                        text = stringResource(
                            if (source == "camara") R.string.retake_btn else R.string.pick_gallery_btn
                        ),
                        icon = if (source == "camara") Icons.Filled.Refresh else Icons.Filled.PhotoLibrary,
                        onClick = {
                            clearPhoto()
                            if (source == "galeria") pickGallery()
                        },
                        modifier = buttonModifier
                    )
                    PrimaryButton(
                        text = stringResource(R.string.upload_portrait_btn),
                        icon = Icons.Filled.Upload,
                        enabled = cropReady && selectedSlug != null,
                        onClick = {
                            if (cropInteracting || processing ||
                                processedTransform != CropTransform(cropZoom, cropPanX, cropPanY)
                            ) return@PrimaryButton
                            val file = processed ?: return@PrimaryButton
                            if (!file.file.isFile) return@PrimaryButton
                            val origin = sourcePhoto?.origin ?: return@PrimaryButton
                            val slug = selectedSlug ?: return@PrimaryButton
                            feedback = null
                            vm.uploadPortrait(slug, file.file, file.mime, origin) { outcome ->
                                feedback = outcome.toFeedback(
                                    context,
                                    context.getString(R.string.portrait_success)
                                )
                                if (outcome == OpOutcome.Ok) onOpenDetail(slug)
                            }
                        },
                        modifier = buttonModifier
                    )
                }

                source == "galeria" -> PrimaryButton(
                    text = stringResource(R.string.pick_gallery_btn),
                    icon = Icons.Filled.PhotoLibrary,
                    enabled = pendingGallery == null,
                    onClick = pickGallery,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        error?.let { FeedbackCard(it) }
    }
}

/** Indicador de gesto, aumento y espera sobre la parte alta del recorte. */
@Composable
private fun BoxScope.CropHud(zoom: Float, processing: Boolean) {
    if (processing) {
        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(8.dp),
            shape = RoundedCornerShape(50),
            color = AnuarioColors.Scrim
        ) {
            LoadingIndicator(
                text = stringResource(R.string.preparing_photo),
                onDark = true,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    } else {
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.weight(1f, fill = false),
                shape = RoundedCornerShape(50),
                color = AnuarioColors.Scrim
            ) {
                Text(
                    text = stringResource(R.string.crop_gesture_hint),
                    fontSize = 11.sp,
                    color = AnuarioColors.Pergamino,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
            Surface(shape = RoundedCornerShape(50), color = AnuarioColors.Scrim) {
                Text(
                    text = String.format(Locale.US, "%.1f×", zoom),
                    style = AnuarioTextStyles.TabularMeta,
                    color = AnuarioColors.Pergamino,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

/** Ajuste accesible del recorte con botones − / + / centrar (alternativa a los gestos). */
@Composable
private fun CropControls(
    zoom: Float,
    maxZoom: Float,
    isAdjusted: Boolean,
    enabled: Boolean,
    vertical: Boolean,
    onZoomStep: (Float) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val buttons: @Composable () -> Unit = {
        OverlayCircleButton(
            icon = Icons.Filled.Remove,
            contentDescription = stringResource(R.string.crop_zoom_out_cd),
            enabled = enabled && zoom > 1.01f,
            onClick = { onZoomStep(-0.25f) }
        )
        OverlayCircleButton(
            icon = Icons.Filled.Add,
            contentDescription = stringResource(R.string.crop_zoom_in_cd),
            enabled = enabled && zoom < maxZoom - 0.01f,
            onClick = { onZoomStep(0.25f) }
        )
        OverlayCircleButton(
            icon = Icons.Filled.CenterFocusStrong,
            contentDescription = stringResource(R.string.crop_reset_cd),
            enabled = enabled && isAdjusted,
            onClick = onReset
        )
    }
    if (vertical) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) { buttons() }
    } else {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) { buttons() }
    }
}

/**
 * Recortador interactivo WYSIWYG 1:1 con gestos naturales de pellizco (zoom) y arrastre (pan),
 * doble toque para alternar zoom y máscara exterior oscura sobre el encuadre real.
 */
@Composable
private fun InteractivePortraitCropper(
    uri: Uri,
    imageBounds: Pair<Int, Int>?,
    zoom: Float,
    panX: Float,
    panY: Float,
    maxZoom: Float,
    enabled: Boolean,
    interacting: Boolean,
    onInteractingChange: (Boolean) -> Unit,
    onTransform: (zoom: Float, panX: Float, panY: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val insetDp = 18.dp

    BoxWithConstraints(
        modifier = modifier
            .background(AnuarioColors.Tinta)
            .clipToBounds(),
        contentAlignment = Alignment.Center
    ) {
        val outerSizePx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val insetPx = with(density) { insetDp.toPx() }.coerceAtMost(outerSizePx / 4f)
        val cropSidePx = (outerSizePx - insetPx * 2f).coerceAtLeast(1f)
        val srcW = (imageBounds?.first ?: 1024).coerceAtLeast(1)
        val srcH = (imageBounds?.second ?: 1024).coerceAtLeast(1)
        val minSrc = min(srcW, srcH).toFloat()
        val baseScale = cropSidePx / minSrc
        val baseW = srcW * baseScale
        val baseH = srcH * baseScale

        val crop = PortraitProcessor.computeSquareCrop(srcW, srcH, zoom, panX, panY)
        val cropScale = cropSidePx / crop.size
        val displayZoom = cropScale / baseScale
        val translationX = ((srcW - crop.size) / 2f - crop.left) * cropScale
        val translationY = ((srcH - crop.size) / 2f - crop.top) * cropScale
        val context = LocalContext.current
        val preview = remember(uri, context) {
            ImageRequest.Builder(context).data(uri).size(2048).diskCachePolicy(coil.request.CachePolicy.DISABLED).build()
        }
        val leftLabel = stringResource(R.string.crop_pan_left)
        val rightLabel = stringResource(R.string.crop_pan_right)
        val upLabel = stringResource(R.string.crop_pan_up)
        val downLabel = stringResource(R.string.crop_pan_down)

        val latestZoom by rememberUpdatedState(zoom)
        val latestPanX by rememberUpdatedState(panX)
        val latestPanY by rememberUpdatedState(panY)
        val latestMaxZoom by rememberUpdatedState(maxZoom)
        val latestEnabled by rememberUpdatedState(enabled)
        val latestBaseW by rememberUpdatedState(baseW)
        val latestBaseH by rememberUpdatedState(baseH)
        val latestCropSidePx by rememberUpdatedState(cropSidePx)
        val latestOuterSizePx by rememberUpdatedState(outerSizePx)
        val latestOnTransform by rememberUpdatedState(onTransform)
        val latestOnInteractingChange by rememberUpdatedState(onInteractingChange)

        var lastTapMs by remember(uri) { mutableStateOf(0L) }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .semantics {
                    customActions = if (!enabled) emptyList() else buildList {
                        if (srcW > crop.size && panX > -1f) add(CustomAccessibilityAction(leftLabel) {
                            onTransform(zoom, (panX - 0.25f).coerceAtLeast(-1f), panY); true
                        })
                        if (srcW > crop.size && panX < 1f) add(CustomAccessibilityAction(rightLabel) {
                            onTransform(zoom, (panX + 0.25f).coerceAtMost(1f), panY); true
                        })
                        if (srcH > crop.size && panY > -1f) add(CustomAccessibilityAction(upLabel) {
                            onTransform(zoom, panX, (panY - 0.25f).coerceAtLeast(-1f)); true
                        })
                        if (srcH > crop.size && panY < 1f) add(CustomAccessibilityAction(downLabel) {
                            onTransform(zoom, panX, (panY + 0.25f).coerceAtMost(1f)); true
                        })
                    }
                }
                .pointerInput(uri, enabled) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        if (!latestEnabled) return@awaitEachGesture
                        latestOnInteractingChange(true)
                        var moved = false
                        var handedOff = false
                        var gestureZoom = latestZoom
                        var gesturePanX = latestPanX
                        var gesturePanY = latestPanY
                        var totalDrag = Offset.Zero
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break
                                if (event.changes.any { it.isConsumed }) {
                                    handedOff = true
                                    break
                                }

                                val zoomChange = event.calculateZoom()
                                var panChange = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = false)
                                val isMultiTouch = pressed.size >= 2

                                val initialDrag = totalDrag + panChange
                                if (!moved && !isMultiTouch &&
                                    abs(initialDrag.y) > viewConfiguration.touchSlop &&
                                    abs(initialDrag.y) >= abs(initialDrag.x) &&
                                    latestBaseH * gestureZoom - latestCropSidePx < 1f
                                ) {
                                    handedOff = true
                                    break
                                }
                                if (isMultiTouch || moved || initialDrag.getDistance() > viewConfiguration.touchSlop) {
                                    if (!moved && !isMultiTouch) panChange = initialDrag
                                    moved = true
                                    val curZoom = gestureZoom
                                    val newZoom = (curZoom * zoomChange).coerceIn(1f, latestMaxZoom)

                                    val oldMaxPanX = ((latestBaseW * curZoom - latestCropSidePx) / 2f).coerceAtLeast(0f)
                                    val oldMaxPanY = ((latestBaseH * curZoom - latestCropSidePx) / 2f).coerceAtLeast(0f)
                                    val oldTx = gesturePanX * oldMaxPanX
                                    val oldTy = gesturePanY * oldMaxPanY

                                    val center = Offset(latestOuterSizePx / 2f, latestOuterSizePx / 2f)
                                    val focus = if (isMultiTouch && centroid != Offset.Unspecified) {
                                        centroid - center
                                    } else {
                                        Offset.Zero
                                    }
                                    val ratio = if (curZoom > 0f) newZoom / curZoom else 1f
                                    val rawTx = (oldTx - focus.x) * ratio + focus.x + panChange.x
                                    val rawTy = (oldTy - focus.y) * ratio + focus.y + panChange.y

                                    val newMaxPanX = ((latestBaseW * newZoom - latestCropSidePx) / 2f).coerceAtLeast(0f)
                                    val newMaxPanY = ((latestBaseH * newZoom - latestCropSidePx) / 2f).coerceAtLeast(0f)
                                    val clampedTx = rawTx.coerceIn(-newMaxPanX, newMaxPanX)
                                    val clampedTy = rawTy.coerceIn(-newMaxPanY, newMaxPanY)

                                    val newPanX = if (newMaxPanX > 0.5f) (clampedTx / newMaxPanX).coerceIn(-1f, 1f) else 0f
                                    val newPanY = if (newMaxPanY > 0.5f) (clampedTy / newMaxPanY).coerceIn(-1f, 1f) else 0f

                                    gestureZoom = newZoom
                                    gesturePanX = newPanX
                                    gesturePanY = newPanY
                                    latestOnTransform(newZoom, newPanX, newPanY)
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                } else {
                                    totalDrag += panChange
                                }
                            }

                            if (!moved && !handedOff) {
                                val now = System.nanoTime() / 1_000_000L
                                if (now - lastTapMs <= 300L) {
                                    lastTapMs = 0L
                                    if (latestZoom > 1.05f || abs(latestPanX) > 0.02f || abs(latestPanY) > 0.02f) {
                                        latestOnTransform(1f, 0f, 0f)
                                    } else {
                                        latestOnTransform(min(1.6f, latestMaxZoom), 0f, 0f)
                                    }
                                } else {
                                    lastTapMs = now
                                }
                            }
                        } finally {
                            latestOnInteractingChange(false)
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = preview,
                contentDescription = stringResource(R.string.preview_tag),
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .requiredSize(
                        width = with(density) { baseW.toDp() },
                        height = with(density) { baseH.toDp() }
                    )
                    .graphicsLayer {
                        scaleX = displayZoom
                        scaleY = displayZoom
                        this.translationX = translationX
                        this.translationY = translationY
                    }
            )

            CropWindowOverlay(
                inset = insetDp,
                interacting = interacting
            )
        }
    }
}
