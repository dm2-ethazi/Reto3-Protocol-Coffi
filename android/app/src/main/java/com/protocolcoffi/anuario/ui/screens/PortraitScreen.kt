package com.protocolcoffi.anuario.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.media.PortraitProcessor
import com.protocolcoffi.anuario.ui.AppViewModel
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Estudio de autorretrato muggle 1:1 con cámara frontal/trasera, galería, encuadre dorado
 * con regla de tercios, control de zoom y checklist visual de validaciones.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PortraitScreen(
    state: AppState,
    vm: AppViewModel,
    onOpenDetail: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val selectedSlug = state.selectedSlug ?: state.characters.firstOrNull()?.slug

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
    var sourceUri by remember { mutableStateOf<Uri?>(null) }
    var cropZoom by remember { mutableStateOf(1f) }
    var feedback by remember { mutableStateOf<Feedback?>(null) }
    var uploading by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(selectedSlug) {
        processed = null
        sourceUri = null
        feedback = null
    }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }

    fun process(uri: Uri, name: String? = null) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                PortraitProcessor.process(context, uri, cropZoom, name)
            }
            when (result) {
                is PortraitProcessor.Result.Ok -> {
                    processed = result.processed
                    sourceUri = uri
                    feedback = null
                }
                is PortraitProcessor.Result.TooSmall -> feedback = Feedback(
                    ok = false,
                    text = context.getString(R.string.portrait_too_small, result.side),
                    code = "VALIDATION_ERROR (cliente)"
                )
                is PortraitProcessor.Result.TooLarge -> feedback = Feedback(
                    ok = false,
                    text = context.getString(R.string.portrait_too_large, result.megabytes),
                    code = "MEDIA_TOO_LARGE (cliente)"
                )
                PortraitProcessor.Result.Unsupported -> feedback = Feedback(
                    ok = false,
                    text = context.getString(R.string.portrait_unsupported),
                    code = "MEDIA_TYPE_UNSUPPORTED (cliente)"
                )
                is PortraitProcessor.Result.Failed -> feedback = Feedback(
                    ok = false,
                    text = result.message,
                    code = "VALIDATION_ERROR (cliente)"
                )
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
            source = "galeria"
            process(uri, "retrato_galeria")
        }
    }

    DisposableEffect(cameraGranted, source, lensFacing) {
        if (!cameraGranted || source != "camara") {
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
                    val capture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .build()
                    imageCapture = capture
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
                    cameraError = null
                } catch (e: Exception) {
                    cameraError = e.message ?: e.javaClass.simpleName
                }
            }, executor)
            onDispose {
                imageCapture = null
                runCatching { provider?.unbindAll() }
            }
        }
    }

    LaunchedEffect(cropZoom) {
        val uri = sourceUri ?: return@LaunchedEffect
        delay(160)
        val result = withContext(Dispatchers.IO) {
            PortraitProcessor.process(context, uri, cropZoom, processed?.nombre)
        }
        if (result is PortraitProcessor.Result.Ok) processed = result.processed
    }

    fun capture() {
        val capture = imageCapture ?: return
        val dir = File(context.cacheDir, "camara").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = File(dir, "IMG_CAMERA_$stamp.jpg")
        feedback = null
        capture.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    process(Uri.fromFile(file), file.name)
                }

                override fun onError(exception: ImageCaptureException) {
                    feedback = Feedback(false, exception.message ?: "CameraX", "CAMERA_ERROR")
                }
            }
        )
    }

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

        SegmentedControl(
            options = listOf(
                SegmentOption("camara", stringResource(R.string.camera_tab), Icons.Filled.PhotoCamera),
                SegmentOption("galeria", stringResource(R.string.gallery_tab), Icons.Filled.PhotoLibrary)
            ),
            selected = source,
            onSelect = { source = it }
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
                primaryLabel = stringResource(R.string.grant_permission),
                onPrimary = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                secondaryLabel = stringResource(R.string.use_gallery),
                onSecondary = { source = "galeria" }
            )
        }

        // Visor de estudio 1:1 con escuadras doradas y controles flotantes
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
                shape = RoundedCornerShape(AnuarioRadius.lg),
                color = AnuarioColors.TarjetaElevada,
                border = BorderStroke(AnuarioStroke.accent, AnuarioColors.BordeFuerte),
                shadowElevation = AnuarioElevation.raised
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    when {
                        processed != null -> AsyncImage(
                            model = processed?.file,
                            contentDescription = stringResource(R.string.preview_tag),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        source == "camara" && cameraGranted -> AndroidView(
                            factory = { previewView },
                            modifier = Modifier.fillMaxSize()
                        )
                        else -> Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(28.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Surface(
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

                    StudioCropOverlay(showThirdsGrid = processed == null && source == "camara" && cameraGranted)

                    // Etiqueta flotante limpia en esquina superior izquierda
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp),
                        shape = RoundedCornerShape(AnuarioRadius.sm),
                        color = AnuarioColors.Scrim,
                        border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.Dorado.copy(alpha = 0.55f))
                    ) {
                        Text(
                            text = if (processed != null) {
                                "${stringResource(R.string.preview_tag)} · 1:1"
                            } else {
                                stringResource(R.string.camera_tag)
                            },
                            style = AnuarioTextStyles.TabularMeta,
                            fontSize = 11.sp,
                            color = AnuarioColors.Pergamino,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }

                    // Botón flotante de 48 dp: repetir si hay captura o voltear lente si la cámara está viva
                    if (processed != null) {
                        OverlayCircleButton(
                            icon = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.retake_btn),
                            onClick = {
                                processed = null
                                sourceUri = null
                                cropZoom = 1f
                                feedback = null
                            },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp)
                        )
                    } else if (source == "camara" && cameraGranted) {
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
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp)
                        )
                    }
                }
            }

            cameraError?.let {
                Text(
                    text = stringResource(R.string.camera_error, it),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = AnuarioColors.Error
                )
            }

            // Control de recorte / zoom en tarjeta limpia
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(AnuarioRadius.md),
                color = AnuarioColors.TarjetaElevada,
                border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.BordeTarjeta)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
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
                        text = stringResource(R.string.crop_label),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AnuarioColors.Tinta
                    )
                    Slider(
                        value = cropZoom,
                        onValueChange = { cropZoom = it },
                        valueRange = 1f..2f,
                        colors = SliderDefaults.colors(
                            thumbColor = AnuarioColors.Verde,
                            activeTrackColor = AnuarioColors.Dorado,
                            inactiveTrackColor = AnuarioColors.DoradoSuave,
                            activeTickColor = Color.Transparent,
                            inactiveTickColor = Color.Transparent
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        shape = RoundedCornerShape(AnuarioRadius.xs),
                        color = AnuarioColors.VerdeFondo
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.1f×", cropZoom),
                            style = AnuarioTextStyles.TabularMeta,
                            color = AnuarioColors.Verde,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }

        // Tarjeta de checklist visual y metadatos de la captura
        SectionCard {
            val info = processed
            val valid = info != null
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SpecCheckPill(stringResource(R.string.spec_format_image), verified = valid)
                SpecCheckPill(stringResource(R.string.spec_min_px), verified = valid)
                SpecCheckPill(stringResource(R.string.spec_max_8mb), verified = valid)
                SpecCheckPill(stringResource(R.string.spec_ratio_1_1), verified = valid)
            }
            if (info != null) {
                Text(
                    text = stringResource(
                        R.string.file_meta,
                        info.nombre,
                        info.mime,
                        info.megabytes
                    ),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = AnuarioColors.Tinta,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${info.ancho} × ${info.alto} px",
                    style = AnuarioTextStyles.TabularMeta,
                    color = AnuarioColors.TintaSecundaria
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

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton(
                text = stringResource(
                    if (source == "camara") R.string.capture_btn else R.string.pick_gallery_btn
                ),
                icon = if (source == "camara") Icons.Filled.PhotoCamera else Icons.Filled.PhotoLibrary,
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
                modifier = Modifier.weight(1f)
            )
            PrimaryButton(
                text = stringResource(R.string.upload_portrait_btn),
                icon = Icons.Filled.Upload,
                enabled = processed != null && !uploading && selectedSlug != null,
                onClick = {
                    val file = processed ?: return@PrimaryButton
                    val slug = selectedSlug ?: return@PrimaryButton
                    uploading = true
                    feedback = null
                    vm.uploadPortrait(slug, file.file, file.mime, source) { outcome ->
                        uploading = false
                        feedback = outcome.toFeedback(
                            context,
                            context.getString(R.string.portrait_success)
                        )
                        if (outcome == OpOutcome.Ok) onOpenDetail(slug)
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }

        if (uploading) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 4.dp)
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
