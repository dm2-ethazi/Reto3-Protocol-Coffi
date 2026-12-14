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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.media.PortraitProcessor
import com.protocolcoffi.anuario.ui.AppViewModel
import com.protocolcoffi.anuario.ui.components.CharacterPicker
import com.protocolcoffi.anuario.ui.components.Feedback
import com.protocolcoffi.anuario.ui.components.FeedbackCard
import com.protocolcoffi.anuario.ui.components.PermissionPanel
import com.protocolcoffi.anuario.ui.components.PrimaryButton
import com.protocolcoffi.anuario.ui.components.SecondaryButton
import com.protocolcoffi.anuario.ui.components.dashedBorder
import com.protocolcoffi.anuario.ui.components.toFeedback
import com.protocolcoffi.anuario.ui.state.AppState
import com.protocolcoffi.anuario.ui.state.OpOutcome
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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

    // Al cambiar el personaje destino se descarta la captura anterior: así no se puede
    // enviar por error el retrato de un alumno a la ficha de otro.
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

    DisposableEffect(cameraGranted, source) {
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
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_FRONT_CAMERA,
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

    // El recorte se recalcula al mover el slider, con un retardo corto para no decodificar
    // la imagen completa en cada fotograma del gesto (antes se hacía en cada tick).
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

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SourceTab(
                label = stringResource(R.string.camera_tab),
                icon = Icons.Filled.PhotoCamera,
                active = source == "camara",
                onClick = { source = "camara" },
                modifier = Modifier.weight(1f)
            )
            SourceTab(
                label = stringResource(R.string.gallery_tab),
                icon = Icons.Filled.PhotoLibrary,
                active = source == "galeria",
                onClick = { source = "galeria" },
                modifier = Modifier.weight(1f)
            )
        }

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

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(AnuarioColors.Tarjeta)
                    .border(1.dp, AnuarioColors.Dorado.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
            ) {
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
                            .padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Filled.PhotoCamera,
                            contentDescription = null,
                            tint = AnuarioColors.Dorado,
                            modifier = Modifier.size(38.dp)
                        )
                        Text(
                            text = stringResource(
                                if (source == "galeria") R.string.portrait_empty
                                else R.string.portrait_hint
                            ),
                            fontSize = 13.sp,
                            color = AnuarioColors.Tinta.copy(alpha = 0.7f),
                            modifier = Modifier.padding(top = 10.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp)
                        .dashedBorder(AnuarioColors.Dorado.copy(alpha = 0.75f))
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(AnuarioColors.Tinta.copy(alpha = 0.55f))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.camera_tag),
                        color = AnuarioColors.Pergamino,
                        fontSize = 10.sp
                    )
                    Text(
                        text = stringResource(R.string.preview_tag),
                        color = AnuarioColors.Pergamino,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp
                    )
                }
            }

            cameraError?.let {
                Text(
                    text = stringResource(R.string.camera_error, it),
                    fontSize = 11.sp,
                    color = AnuarioColors.Error
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Filled.Crop,
                    contentDescription = null,
                    tint = AnuarioColors.Verde,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    stringResource(R.string.crop_label),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = AnuarioColors.Tinta
                )
                androidx.compose.material3.Slider(
                    value = cropZoom,
                    onValueChange = { cropZoom = it },
                    valueRange = 1f..2f,
                    colors = androidx.compose.material3.SliderDefaults.colors(
                        thumbColor = AnuarioColors.Verde,
                        activeTrackColor = AnuarioColors.Dorado,
                        inactiveTrackColor = AnuarioColors.Dorado.copy(alpha = 0.3f),
                        activeTickColor = androidx.compose.ui.graphics.Color.Transparent,
                        inactiveTickColor = androidx.compose.ui.graphics.Color.Transparent
                    ),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Surface(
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
                val info = processed
                if (info != null) {
                    Text(
                        text = stringResource(
                            R.string.file_meta,
                            info.nombre,
                            info.mime,
                            info.megabytes
                        ),
                        fontSize = 12.sp,
                        color = AnuarioColors.Tinta,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${info.ancho} × ${info.alto} px",
                        fontSize = 11.sp,
                        color = AnuarioColors.Tinta.copy(alpha = 0.7f)
                    )
                } else {
                    Text(
                        text = stringResource(R.string.portrait_rules),
                        fontSize = 12.sp,
                        color = AnuarioColors.Tinta
                    )
                }
            }
        }

        feedback?.let { FeedbackCard(it) }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    // `?origen=` del contrato: cámara o galería, según la pestaña activa.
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
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(
                    color = AnuarioColors.Verde,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp)
                )
                Text(stringResource(R.string.uploading), fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun SourceTab(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = if (active) AnuarioColors.Verde else AnuarioColors.TarjetaAlt,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (active) AnuarioColors.Verde else AnuarioColors.Dorado.copy(alpha = 0.4f)
        ),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) AnuarioColors.Pergamino else AnuarioColors.Verde,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                color = if (active) AnuarioColors.Pergamino else AnuarioColors.Tinta,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 6.dp)
            )
        }
    }
}
