package com.protocolcoffi.anuario.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
    contentScale: ContentScale = ContentScale.Crop
) {
    val context = LocalContext.current
    val request = remember(url, cacheKey, context) {
        ImageRequest.Builder(context)
            .data(url)
            .crossfade(true)
            .apply {
                cacheKey?.takeIf { it.isNotBlank() }?.let { version ->
                    memoryCacheKey("$url#$version")
                    diskCacheKey("$url#$version")
                }
            }
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = contentDescription,
        contentScale = contentScale,
        modifier = modifier
    )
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
            fontWeight = FontWeight.Bold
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

/** Visor modal a pantalla completa para inspeccionar el autorretrato desde la Ficha. */
@Composable
fun PortraitLightboxDialog(
    personaje: Personaje,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AnuarioColors.Tinta.copy(alpha = 0.90f))
                .clickable(onClick = onDismiss)
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
                shape = RoundedCornerShape(AnuarioRadius.lg),
                color = AnuarioColors.Tarjeta,
                border = BorderStroke(AnuarioStroke.focus, AnuarioColors.Dorado)
            ) {
                MediaImage(
                    url = mediaUrl(personaje.slug, MediaUrls.RETRATO),
                    cacheKey = personaje.retratoSha256 ?: personaje.retratoRef,
                    contentDescription = stringResource(R.string.character_portrait_cd, personaje.nombre),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 16.dp)
                    .size(48.dp),
                shape = CircleShape,
                color = AnuarioColors.Verde,
                border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.Dorado)
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.action_back),
                        tint = AnuarioColors.Pergamino
                    )
                }
            }
        }
    }
}
