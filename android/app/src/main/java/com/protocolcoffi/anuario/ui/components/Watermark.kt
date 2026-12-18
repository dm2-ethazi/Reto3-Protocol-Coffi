package com.protocolcoffi.anuario.ui.components

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.protocolcoffi.anuario.R

private const val WATERMARK_ALPHA = 0.08f

/**
 * Sello del anuario, tenue y centrado, para que el fondo no quede vacío con pocas fichas.
 * Va el primero dentro del `Box`, detrás del contenido; es decorativo y TalkBack lo ignora.
 */
@Composable
fun BoxScope.Watermark() {
    Image(
        painter = painterResource(R.drawable.marca_agua),
        contentDescription = null,
        alpha = WATERMARK_ALPHA,
        modifier = Modifier
            .align(Alignment.Center)
            .widthIn(max = 420.dp)
            .fillMaxWidth(0.78f)
    )
}
