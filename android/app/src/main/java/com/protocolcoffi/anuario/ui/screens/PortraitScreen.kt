package com.protocolcoffi.anuario.ui.screens

import coil.request.ImageRequest
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import java.io.IOException
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.media.PortraitProcessor
import com.protocolcoffi.anuario.ui.AppViewModel
import com.protocolcoffi.anuario.ui.a11y.accessibleFieldSemantics
import com.protocolcoffi.anuario.ui.a11y.anuarioFocusBorder
import com.protocolcoffi.anuario.ui.components.ActionButtonRow
import com.protocolcoffi.anuario.ui.components.CaptureSubject
import com.protocolcoffi.anuario.ui.components.CharacterPicker
import com.protocolcoffi.anuario.ui.components.CropWindowOverlay
import com.protocolcoffi.anuario.ui.components.Feedback
import com.protocolcoffi.anuario.ui.components.FeedbackCard
import com.protocolcoffi.anuario.ui.components.OverlayCircleButton
import com.protocolcoffi.anuario.ui.components.PermissionPanel
import com.protocolcoffi.anuario.ui.components.PrimaryButton
import com.protocolcoffi.anuario.ui.components.SecondaryButton
import com.protocolcoffi.anuario.ui.components.SectionCard
import com.protocolcoffi.anuario.ui.components.SegmentOption
import com.protocolcoffi.anuario.ui.components.SegmentedControl
import com.protocolcoffi.anuario.ui.components.SpecCheckPill
import com.protocolcoffi.anuario.ui.components.StudioCropOverlay
import com.protocolcoffi.anuario.ui.components.toFeedback
import com.protocolcoffi.anuario.ui.state.AppState
import com.protocolcoffi.anuario.ui.state.OpOutcome
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import com.protocolcoffi.anuario.ui.theme.AnuarioElevation
import com.protocolcoffi.anuario.ui.theme.AnuarioRadius
import com.protocolcoffi.anuario.ui.theme.AnuarioStroke
import com.protocolcoffi.anuario.ui.theme.AnuarioTextStyles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

private data class PortraitSource(val file: File, val name: String, val origin: String)
private data class CropTransform(val zoom: Float, val panX: Float, val panY: Float)

/**
 * Estudio de autorretrato muggle 1:1 con cambio de cámara visible, recorte táctil directo
 * (pellizcar para zoom y arrastrar con los dedos sobre el encuadre exacto 1:1) y validación.
 */
@OptIn(ExperimentalLayoutApi::class, FlowPreview::class)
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

    var source by remember { mutableStateOf("camara") }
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
    var sourcePhoto by remember { mutableStateOf<PortraitSource?>(null) }
    var imageBounds by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var pendingGallery by remember { mutableStateOf<Uri?>(null) }
    var captureFile by remember { mutableStateOf<File?>(null) }
    var processedTransform by remember { mutableStateOf<CropTransform?>(null) }
    var processing by remember { mutableStateOf(false) }
    var cropZoom by remember { mutableFloatStateOf(1f) }
    var cropPanX by remember { mutableFloatStateOf(0f) }
    var cropPanY by remember { mutableFloatStateOf(0f) }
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

    fun resetCrop() {
        cropZoom = 1f
        cropPanX = 0f
        cropPanY = 0f
    }

    fun discardCrop() {
        processed?.file?.let(vm::releasePortraitDraft)
        processed = null
        processedTransform = null
    }

    fun clearPhoto() {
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

    DisposableEffect(Unit) {
        onDispose {
            clearPhoto()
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
            feedback = Feedback(false, context.getString(message))
            return@LaunchedEffect
        }
        val shortSide = minOf(bounds.first, bounds.second)
        if (shortSide < PortraitProcessor.MIN_SIDE) {
            feedback = Feedback(false, context.getString(R.string.portrait_too_small, shortSide))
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

    DisposableEffect(cameraGranted, source, lensFacing, lifecycleOwner, active, sourcePhoto) {
        if (!active || !cameraGranted || source != "camara" || sourcePhoto != null) {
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

    val currentTransform = CropTransform(cropZoom, cropPanX, cropPanY)
    val cropReady = processed != null && processedTransform == currentTransform && !processing && !cropInteracting
    val isAdjusted = cropZoom > 1.02f || abs(cropPanX) > 0.01f || abs(cropPanY) > 0.01f

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AnuarioColors.Pergamino)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (lockedSlug != null) {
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

        SegmentedControl(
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
            enabled = !uploading
        )

        if (source == "camara" && !cameraGranted) {
            PermissionPanel(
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
            )
        }

        val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
        val largeText = LocalDensity.current.fontScale >= 1.5f

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = if (landscape) 320.dp else 550.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(AnuarioRadius.lg),
                color = AnuarioColors.TarjetaElevada,
                border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.BordeTarjeta),
                shadowElevation = AnuarioElevation.card
            ) {
                Column {
                    // Cabecera del estudio siempre visible sobre el visor (el visor inferior está recortado).
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(2f)
                            .background(AnuarioColors.Verde)
                            .heightIn(min = 58.dp)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(
                                when {
                                    sourcePhoto != null -> R.string.preview_tag
                                    source == "galeria" -> R.string.gallery_tab
                                    lensFacing == CameraSelector.LENS_FACING_FRONT -> R.string.camera_front_tag
                                    else -> R.string.camera_back_tag
                                }
                            ),
                            style = AnuarioTextStyles.TabularMeta,
                            color = AnuarioColors.Pergamino,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        if (sourcePhoto != null && !uploading) {
                            OverlayCircleButton(
                                icon = Icons.Filled.Refresh,
                                contentDescription = stringResource(R.string.retake_btn),
                                onClick = { clearPhoto() }
                            )
                        } else if (sourcePhoto == null && source == "camara" && cameraGranted &&
                            captureFile == null && canSwitchCamera && imageCapture != null
                        ) {
                            CameraSwitchPill(
                                compact = largeText,
                                onClick = {
                                    lensFacing = if (lensFacing == CameraSelector.LENS_FACING_FRONT) {
                                        CameraSelector.LENS_FACING_BACK
                                    } else {
                                        CameraSelector.LENS_FACING_FRONT
                                    }
                                }
                            )
                        }
                    }

                    // Visor 1:1 estrictamente recortado con clipToBounds para evitar desbordes de TextureView.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clipToBounds()
                    ) {
                        when {
                            sourcePhoto != null && imageBounds != null -> InteractivePortraitCropper(
                                uri = Uri.fromFile(checkNotNull(sourcePhoto).file),
                                imageBounds = imageBounds,
                                zoom = cropZoom,
                                panX = cropPanX,
                                panY = cropPanY,
                                maxZoom = maxSafeZoom,
                                enabled = !uploading && imageBounds != null,
                                interacting = cropInteracting,
                                onInteractingChange = { cropInteracting = it },
                                onTransform = { z, px, py ->
                                    cropZoom = z
                                    cropPanX = px
                                    cropPanY = py
                                },
                                modifier = Modifier.fillMaxSize()
                            )

                            source == "camara" && cameraGranted && active -> {
                                AndroidView(
                                    factory = { previewView },
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clipToBounds()
                                )
                                StudioCropOverlay(showThirdsGrid = true)
                            }

                            else -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    if (!largeText) Surface(
                                        shape = RoundedCornerShape(AnuarioRadius.md),
                                        color = AnuarioColors.VerdeFondo,
                                        modifier = Modifier.size(64.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = if (source == "galeria") {
                                                    Icons.Filled.PhotoLibrary
                                                } else {
                                                    Icons.Filled.PhotoCamera
                                                },
                                                contentDescription = null,
                                                tint = AnuarioColors.Verde,
                                                modifier = Modifier.size(30.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = stringResource(
                                            if (source == "galeria") R.string.portrait_empty
                                            else R.string.portrait_hint
                                        ),
                                        fontSize = 14.sp,
                                        lineHeight = 20.sp,
                                        color = AnuarioColors.TintaSecundaria,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(top = 12.dp)
                                    )
                                }
                                StudioCropOverlay(showThirdsGrid = false)
                            }
                        }
                    }

                    // Barra compacta de ayuda táctil + ajuste fino accesible (solo al encuadrar foto).
                    if (sourcePhoto != null && imageBounds != null) {
                        CropGestureBar(
                            zoom = cropZoom,
                            maxZoom = maxSafeZoom,
                            isAdjusted = isAdjusted,
                            enabled = !uploading,
                            onZoomStep = { delta ->
                                val next = (cropZoom + delta).coerceIn(1f, maxSafeZoom)
                                cropZoom = next
                                if (next <= 1.01f && imageBounds?.let { it.first == it.second } == true) {
                                    cropPanX = 0f
                                    cropPanY = 0f
                                }
                            },
                            onReset = { resetCrop() }
                        )
                    }
                }
            }

            if (cameraError) {
                Text(
                    text = stringResource(R.string.camera_error_generic),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = AnuarioColors.Error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
        }

        // Tarjeta de checklist visual y metadatos de la captura
        SectionCard {
            val info = processed
            val valid = cropReady
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SpecCheckPill(stringResource(R.string.spec_format_image), verified = valid)
                SpecCheckPill(stringResource(R.string.spec_min_px), verified = valid)
                SpecCheckPill(stringResource(R.string.spec_max_8mb), verified = valid)
                SpecCheckPill(stringResource(R.string.spec_ratio_1_1), verified = valid)
            }
            if (info != null && valid) {
                Text(
                    text = stringResource(
                        R.string.portrait_file_summary,
                        info.formatLabel,
                        info.ancho,
                        info.alto,
                        info.megabytes
                    ),
                    style = AnuarioTextStyles.TabularMeta,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AnuarioColors.Verde,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Text(
                    text = stringResource(R.string.portrait_rules),
                    fontSize = 12.sp,
                    color = AnuarioColors.TintaSecundaria
                )
            }
        }

        feedback?.let { FeedbackCard(it) }

        ActionButtonRow { buttonModifier ->
            SecondaryButton(
                text = stringResource(
                    if (source == "camara") R.string.capture_btn else R.string.pick_gallery_btn
                ),
                icon = if (source == "camara") Icons.Filled.PhotoCamera else Icons.Filled.PhotoLibrary,
                enabled = !uploading && captureFile == null && pendingGallery == null && !processing &&
                    (source == "galeria" || !cameraGranted || imageCapture != null),
                onClick = {
                    if (source == "camara") {
                        if (!cameraGranted) {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        } else {
                            capture()
                        }
                    } else {
                        galleryLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                },
                modifier = buttonModifier
            )
            PrimaryButton(
                text = stringResource(R.string.upload_portrait_btn),
                icon = Icons.Filled.Upload,
                enabled = cropReady && !uploading && selectedSlug != null,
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

        if (uploading) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            ) {
                CircularProgressIndicator(
                    color = AnuarioColors.Verde,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.uploading),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = AnuarioColors.Verde
                )
            }
        }
    }
}

/** Botón claro y accesible de cambio de cámara en la barra superior del visor. */
@Composable
private fun CameraSwitchPill(
    compact: Boolean,
    onClick: () -> Unit
) {
    val label = stringResource(R.string.flip_camera_cd)
    Surface(
        shape = RoundedCornerShape(50),
        color = AnuarioColors.VerdeOscuro,
        border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.Dorado),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(50))
            .anuarioFocusBorder(RoundedCornerShape(50))
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .accessibleFieldSemantics(label)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (compact) 12.dp else 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Cameraswitch,
                contentDescription = null,
                tint = AnuarioColors.Dorado,
                modifier = Modifier.size(20.dp)
            )
            if (!compact) {
                Text(
                    text = stringResource(R.string.switch_camera_short),
                    color = AnuarioColors.Pergamino,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clearAndSetSemantics {}
                )
            }
        }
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

/**
 * Pie compacto del recortador: indica el gesto natural (pellizcar y arrastrar) y ofrece
 * botones táctiles discretos (− / + / centrar) como alternativa accesible (WCAG 2.5.1).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CropGestureBar(
    zoom: Float,
    maxZoom: Float,
    isAdjusted: Boolean,
    enabled: Boolean,
    onZoomStep: (Float) -> Unit,
    onReset: () -> Unit
) {
    Surface(
        color = AnuarioColors.TarjetaElevada,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.crop_gesture_hint),
                    fontSize = 12.sp,
                    color = AnuarioColors.TintaSecundaria,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(AnuarioRadius.xs),
                    color = AnuarioColors.VerdeFondo
                ) {
                    Text(
                        text = String.format(Locale.US, "%.1f×", zoom),
                        style = AnuarioTextStyles.TabularMeta,
                        color = AnuarioColors.Verde,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                CropMiniControlButton(
                    icon = Icons.Filled.Remove,
                    contentDescription = stringResource(R.string.crop_zoom_out_cd),
                    enabled = enabled && zoom > 1.01f,
                    onClick = { onZoomStep(-0.25f) }
                )
                CropMiniControlButton(
                    icon = Icons.Filled.Add,
                    contentDescription = stringResource(R.string.crop_zoom_in_cd),
                    enabled = enabled && zoom < maxZoom - 0.01f,
                    onClick = { onZoomStep(0.25f) }
                )
                CropMiniControlButton(
                    icon = Icons.Filled.CenterFocusStrong,
                    contentDescription = stringResource(R.string.crop_reset_cd),
                    enabled = enabled && isAdjusted,
                    onClick = onReset
                )
            }
        }
    }
}

@Composable
private fun CropMiniControlButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = if (enabled) AnuarioColors.TarjetaAlt else AnuarioColors.Pergamino,
        border = BorderStroke(
            AnuarioStroke.hairline,
            if (enabled) AnuarioColors.BordeFuerte else AnuarioColors.Divisor
        )
    ) {
        IconButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier
                .size(48.dp)
                .anuarioFocusBorder(CircleShape)
                .accessibleFieldSemantics(contentDescription)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) AnuarioColors.Verde else AnuarioColors.TintaTerciaria.copy(alpha = 0.5f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
