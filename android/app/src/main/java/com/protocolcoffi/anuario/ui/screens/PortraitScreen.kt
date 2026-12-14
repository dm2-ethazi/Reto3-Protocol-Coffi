package com.protocolcoffi.anuario.ui.screens

import androidx.compose.foundation.layout.heightIn
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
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
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.media.PortraitProcessor
import com.protocolcoffi.anuario.ui.AppViewModel
import com.protocolcoffi.anuario.ui.a11y.accessibleFieldSemantics
import com.protocolcoffi.anuario.ui.components.ActionButtonRow
import com.protocolcoffi.anuario.ui.components.CharacterPicker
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
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.withContext

/**
 * Estudio de autorretrato muggle 1:1 con cámara frontal/trasera, galería, encuadre dorado
 * con regla de tercios, control de zoom y checklist visual de validaciones.
 */
private data class PortraitSource(val uri: Uri, val name: String, val origin: String)

@OptIn(ExperimentalLayoutApi::class, FlowPreview::class)
@Composable
fun PortraitScreen(
    state: AppState,
    vm: AppViewModel,
    onOpenDetail: (String) -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = true
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val characters = state.pickerCharacters.ifEmpty { state.characters }
    val selectedSlug = state.selectedSlug ?: characters.firstOrNull()?.slug

    var source by remember { mutableStateOf("camara") }
    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_FRONT) }
    var cameraGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionAsked by remember { mutableStateOf(false) }
    var processed by remember { mutableStateOf<PortraitProcessor.Processed?>(null) }
    var sourcePhoto by remember { mutableStateOf<PortraitSource?>(null) }
    var sourceCameraFile by remember { mutableStateOf<File?>(null) }
    var captureFile by remember { mutableStateOf<File?>(null) }
    var processedZoom by remember { mutableStateOf<Float?>(null) }
    var processing by remember { mutableStateOf(false) }
    var cropZoom by remember { mutableFloatStateOf(1f) }
    var feedback by remember { mutableStateOf<Feedback?>(null) }
    val uploading = state.uploadingPortrait
    var cameraError by remember { mutableStateOf(false) }
    var previousSlug by remember { mutableStateOf(selectedSlug) }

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

    fun clearPhoto() {
        sourceCameraFile?.delete()
        sourceCameraFile = null
        captureFile = null
        processed = null
        processedZoom = null
        sourcePhoto = null
        processing = false
        feedback = null
    }

    LaunchedEffect(selectedSlug) {
        val old = previousSlug
        previousSlug = selectedSlug
        if (old != null && selectedSlug != old) {
            clearPhoto()
            cropZoom = 1f
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            sourceCameraFile?.delete()
            sourceCameraFile = null
            captureFile = null
        }
    }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    LaunchedEffect(sourcePhoto) {
        val photo = sourcePhoto ?: return@LaunchedEffect
        snapshotFlow { cropZoom }.debounce(160).collectLatest { zoom ->
            processing = true
            val result = withContext(Dispatchers.IO) {
                PortraitProcessor.process(
                    context = context,
                    uri = photo.uri,
                    zoom = zoom,
                    displayName = photo.name,
                    protectedFile = vm.activePortraitUploadFile
                )
            }
            when (result) {
                is PortraitProcessor.Result.Ok -> {
                    processed = result.processed
                    processedZoom = zoom
                    feedback = null
                }
                is PortraitProcessor.Result.TooSmall -> {
                    processed = null
                    processedZoom = null
                    feedback = Feedback(false, context.getString(R.string.portrait_too_small, result.side))
                }
                is PortraitProcessor.Result.TooLarge -> {
                    processed = null
                    processedZoom = null
                    feedback = Feedback(false, context.getString(R.string.portrait_too_large, result.megabytes))
                }
                is PortraitProcessor.Result.Unsupported -> {
                    processed = null
                    processedZoom = null
                    feedback = Feedback(false, context.getString(R.string.portrait_unsupported))
                }
                is PortraitProcessor.Result.Failed -> {
                    processed = null
                    processedZoom = null
                    feedback = Feedback(false, context.getString(R.string.portrait_read_error))
                }
            }
            processing = false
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
            sourcePhoto = PortraitSource(uri, context.getString(R.string.gallery_tab), source)
        }
    }

    DisposableEffect(cameraGranted, source, lensFacing, lifecycleOwner, active) {
        if (!active || !cameraGranted || source != "camara") {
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
                    val preview = Preview.Builder().build().also {
                        it.setSurfaceProvider(previewView.surfaceProvider)
                    }
                    val capture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .build()
                    val selector = CameraSelector.Builder()
                        .requireLensFacing(lensFacing)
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
                    sourceCameraFile = file
                    sourcePhoto = PortraitSource(Uri.fromFile(file), file.name, "camara")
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

    val cropReady = processed != null && processedZoom == cropZoom && !processing
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AnuarioColors.Pergamino)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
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

        SegmentedControl(
            options = listOf(
                SegmentOption("camara", stringResource(R.string.camera_tab), Icons.Filled.PhotoCamera),
                SegmentOption("galeria", stringResource(R.string.gallery_tab), Icons.Filled.PhotoLibrary)
            ),
            selected = source,
            onSelect = {
                if (source != it) {
                    clearPhoto()
                    cropZoom = 1f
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
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(
                modifier = Modifier.align(Alignment.CenterHorizontally)
                    .widthIn(max = if (landscape) 300.dp else 550.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(AnuarioRadius.lg),
                color = AnuarioColors.TarjetaElevada,
                border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.BordeTarjeta),
                shadowElevation = AnuarioElevation.card
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth().background(AnuarioColors.Verde)
                            .heightIn(min = 60.dp).padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(
                                when {
                                    sourcePhoto != null -> R.string.preview_tag
                                    source == "galeria" -> R.string.gallery_tab
                                    else -> R.string.camera_tag
                                }
                            ),
                            style = AnuarioTextStyles.TabularMeta,
                            color = AnuarioColors.Pergamino,
                            modifier = Modifier.weight(1f)
                        )
                        if (sourcePhoto != null && !uploading) {
                            OverlayCircleButton(
                                icon = Icons.Filled.Refresh,
                                contentDescription = stringResource(R.string.retake_btn),
                                onClick = {
                                    clearPhoto()
                                    cropZoom = 1f
                                }
                            )
                        } else if (sourcePhoto == null && source == "camara" && cameraGranted &&
                            captureFile == null
                        ) {
                            OverlayCircleButton(
                                icon = Icons.Filled.Cameraswitch,
                                contentDescription = stringResource(R.string.flip_camera_cd),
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
                    Box(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
                        when {
                            sourcePhoto != null -> AsyncImage(
                                model = sourcePhoto?.uri,
                                contentDescription = stringResource(R.string.preview_tag),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clipToBounds().graphicsLayer {
                                    scaleX = cropZoom
                                    scaleY = cropZoom
                                }
                            )
                            source == "camara" && cameraGranted && active -> AndroidView(
                                factory = { previewView },
                                modifier = Modifier.fillMaxSize()
                            )
                            else -> Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                if (LocalDensity.current.fontScale < 1.5f) Surface(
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
                        }
                        StudioCropOverlay(showThirdsGrid = sourcePhoto == null && source == "camara" && cameraGranted)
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

            // Control de recorte / zoom en tarjeta limpia
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(AnuarioRadius.md),
                color = AnuarioColors.TarjetaElevada,
                border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.BordeTarjeta)
            ) {
                val label = stringResource(R.string.crop_label)
                val zoomText = String.format(Locale.US, "%.1f×", cropZoom)
                val slider: @Composable (Modifier) -> Unit = { sliderModifier ->
                    Slider(
                        value = cropZoom,
                        onValueChange = { cropZoom = it },
                        enabled = !uploading,
                        valueRange = 1f..2f,
                        colors = SliderDefaults.colors(
                            thumbColor = AnuarioColors.Verde,
                            activeTrackColor = AnuarioColors.Dorado,
                            inactiveTrackColor = AnuarioColors.DoradoSuave,
                            activeTickColor = Color.Transparent,
                            inactiveTickColor = Color.Transparent
                        ),
                        modifier = sliderModifier.accessibleFieldSemantics(
                            label = label,
                            stateDescription = String.format(Locale.US, "%.1fx", cropZoom)
                        )
                    )
                }
                val largeText = LocalDensity.current.fontScale >= 1.5f
                Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Crop,
                            contentDescription = null,
                            tint = AnuarioColors.Verde,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = label,
                            modifier = Modifier.clearAndSetSemantics {}.then(
                                if (largeText) Modifier.weight(1f) else Modifier
                            ),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AnuarioColors.Tinta
                        )
                        if (!largeText) slider(Modifier.weight(1f))
                        Surface(
                            shape = RoundedCornerShape(AnuarioRadius.xs),
                            color = AnuarioColors.VerdeFondo
                        ) {
                            Text(
                                text = zoomText,
                                style = AnuarioTextStyles.TabularMeta,
                                color = AnuarioColors.Verde,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clearAndSetSemantics {}
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                    if (largeText) slider(Modifier.fillMaxWidth())
                }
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
                enabled = !uploading && captureFile == null && !processing &&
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
                    val file = processed ?: return@PrimaryButton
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
                modifier = Modifier.padding(horizontal = 4.dp)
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
