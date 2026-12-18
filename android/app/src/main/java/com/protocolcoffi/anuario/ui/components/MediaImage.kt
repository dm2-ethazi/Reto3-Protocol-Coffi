package com.protocolcoffi.anuario.ui.components

import com.protocolcoffi.anuario.data.ApiHttp
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import android.os.Build
import android.view.WindowManager
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.data.MediaUrls
import com.protocolcoffi.anuario.data.Personaje
import com.protocolcoffi.anuario.data.mediaUrl
import com.protocolcoffi.anuario.ui.a11y.accessibleFieldSemantics
import com.protocolcoffi.anuario.ui.a11y.anuarioFocusBorder
import com.protocolcoffi.anuario.ui.a11y.rememberReducedMotion
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import com.protocolcoffi.anuario.ui.theme.AnuarioRadius
import com.protocolcoffi.anuario.ui.theme.AnuarioStroke

/**
 * Imagen servida por la API con clave de caché versionada por `sha256` o `retrato_ref`.
 */
@Composable
fun MediaImage(
    url: String,
    cacheKey: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    expanded: Boolean = false
) {
    val context = LocalContext.current
    val reducedMotion = rememberReducedMotion()
    val partition = ApiHttp.mediaPartition
    val request = remember(url, cacheKey, context, reducedMotion, partition) {
        ImageRequest.Builder(context)
            .data(url)
            .crossfade(!reducedMotion)
            .memoryCacheKey("$partition|$url|${cacheKey.orEmpty()}")
            .diskCacheKey("$partition|$url|${cacheKey.orEmpty()}")
            .build()
    }
    var retry by remember(request) { mutableIntStateOf(0) }
    key(request, retry) {
        var loading by remember { mutableStateOf(true) }
        var failed by remember { mutableStateOf(false) }
        Box(modifier, contentAlignment = Alignment.Center) {
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = Modifier.matchParentSize(),
                onLoading = { loading = true },
                onSuccess = { loading = false },
                onError = {
                    loading = false
                    failed = true
                }
            )
            if (expanded && failed) {
                Column(
                    Modifier.padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        stringResource(R.string.portrait_read_error),
                        color = AnuarioColors.Error,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                    SecondaryButton(stringResource(R.string.retry), onClick = { retry++ })
                }
            } else if (expanded && loading) {
                LoadingIndicator(stringResource(R.string.loading_portrait), stacked = true)
            } else if (loading) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(5.dp).size(5.dp)
                        .background(AnuarioColors.Verde, CircleShape)
                )
            }
        }
    }
}

/**
 * Miniatura editorial cuadrada con marco dorado fino y monograma teñido con el color de casa.
 */
@Composable
fun PortraitThumb(
    personaje: Personaje,
    modifier: Modifier = Modifier,
    size: Dp = 72.dp,
    cornerRadius: Dp = AnuarioRadius.sm
) {
    val shape = RoundedCornerShape(cornerRadius)
    val initialFontSize = if (size < 48.dp) 15.sp else 22.sp

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(AnuarioColors.casaTinte(personaje.casa))
            .border(AnuarioStroke.hairline, AnuarioColors.Dorado.copy(alpha = 0.55f), shape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = personaje.nombre.take(1).uppercase(),
            color = AnuarioColors.Verde,
            fontSize = initialFontSize,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.clearAndSetSemantics {}
        )
        if (personaje.tieneRetrato) {
            MediaImage(
                url = mediaUrl(personaje.slug, MediaUrls.RETRATO),
                cacheKey = personaje.retratoSha256 ?: personaje.retratoRef,
                contentDescription = stringResource(R.string.character_portrait_cd, personaje.nombre),
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/** Visor de retrato enmarcado, con pie de identidad y cierre fuera de la imagen. */
@Composable
fun PortraitLightboxDialog(
    personaje: Personaje,
    onDismiss: () -> Unit
) {
    val closeLabel = stringResource(R.string.close_portrait_cd)
    val activityInsets = WindowInsets.safeDrawing.asPaddingValues()
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            if (window == null) return@SideEffect
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            val attributes = window.attributes
            var changed = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val cutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
                if (attributes.layoutInDisplayCutoutMode != cutoutMode) {
                    attributes.layoutInDisplayCutoutMode = cutoutMode
                    changed = true
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && attributes.fitInsetsTypes != 0) {
                attributes.fitInsetsTypes = 0
                changed = true
            }
            if (changed) window.attributes = attributes
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(AnuarioColors.Tinta)
                .padding(activityInsets)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                modifier = Modifier.align(Alignment.End),
                shape = CircleShape,
                color = AnuarioColors.Verde,
                border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.Dorado)
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .anuarioFocusBorder(CircleShape)
                        .accessibleFieldSemantics(closeLabel)
                ) {
                    Icon(Icons.Filled.Close, contentDescription = null, tint = AnuarioColors.Pergamino)
                }
            }

            LightboxPortrait(personaje, Modifier.weight(1f).fillMaxWidth())
            LightboxCaption(personaje, Modifier.padding(top = 12.dp))
        }
    }
}

/** Retrato ampliado que se ajusta al espacio disponible. */
@Composable
private fun LightboxPortrait(personaje: Personaje, modifier: Modifier) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.size(minOf(maxWidth, maxHeight, 560.dp)),
            shape = RoundedCornerShape(AnuarioRadius.lg),
            color = AnuarioColors.Tarjeta,
            border = BorderStroke(AnuarioStroke.focus, AnuarioColors.Dorado)
        ) {
            MediaImage(
                url = mediaUrl(personaje.slug, MediaUrls.RETRATO),
                cacheKey = personaje.retratoSha256 ?: personaje.retratoRef,
                contentDescription = stringResource(R.string.character_portrait_cd, personaje.nombre),
                contentScale = ContentScale.Fit,
                expanded = true,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/** Nombre y casa que acompañan al retrato ampliado. */
@Composable
private fun LightboxCaption(personaje: Personaje, modifier: Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = personaje.nombre,
            color = AnuarioColors.Pergamino,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() }
        )
        HouseBadge(casa = personaje.casa)
    }
}
