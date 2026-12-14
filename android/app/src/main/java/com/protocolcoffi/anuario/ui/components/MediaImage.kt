package com.protocolcoffi.anuario.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.data.MediaUrls
import com.protocolcoffi.anuario.data.Personaje
import com.protocolcoffi.anuario.data.mediaUrl
import com.protocolcoffi.anuario.ui.theme.AnuarioColors

/**
 * Imagen servida por la API con clave de caché versionada.
 *
 * Sin la versión, Coil reutilizaba el retrato anterior después de subir uno nuevo porque la
 * URL no cambia (`/media/portrait`); el `sha256` (o la referencia del vídeo) forma parte de
 * la clave, así que un contenido nuevo invalida la caché de memoria y de disco.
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

/** Miniatura cuadrada del listado: inicial de la casa como respaldo mientras carga. */
@Composable
fun PortraitThumb(personaje: Personaje, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(64.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(AnuarioColors.casaFondo(personaje.casa).copy(alpha = 0.35f))
            .border(
                1.dp,
                AnuarioColors.Dorado.copy(alpha = 0.35f),
                RoundedCornerShape(10.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = personaje.nombre.take(1).uppercase(),
            color = AnuarioColors.Verde,
            fontSize = 20.sp,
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
