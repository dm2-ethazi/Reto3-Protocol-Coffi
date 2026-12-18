package com.protocolcoffi.anuario.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.unit.dp
import com.protocolcoffi.anuario.ui.theme.AnuarioColors

private val BAR_WIDTH = 5.dp
private val BAR_MARGIN = 3.dp
private val MIN_THUMB = 36.dp

/** Posición y alto del tirador, en píxeles, dentro de la pista. */
internal data class ScrollThumb(val top: Float, val height: Float)

/** Tirador para un contenido desplazable, o `null` si todo cabe y no hace falta barra. */
internal fun scrollThumb(
    viewport: Float,
    content: Float,
    offset: Float,
    track: Float,
    minThumb: Float
): ScrollThumb? {
    if (viewport <= 0f || track <= 0f || content - viewport < 1f) return null
    val height = (track * viewport / content).coerceIn(minThumb.coerceAtMost(track), track)
    val progress = (offset / (content - viewport)).coerceIn(0f, 1f)
    return ScrollThumb(top = (track - height) * progress, height = height)
}

/**
 * Barra a la derecha, siempre visible mientras haya más contenido. Es solo visual: TalkBack ya
 * anuncia el desplazamiento. Va ANTES de `verticalScroll` para dibujarse sobre la ventana fija.
 */
fun Modifier.verticalScrollbar(state: ScrollState): Modifier = drawWithContent {
    drawContent()
    drawScrollbar(
        viewport = size.height,
        content = size.height + state.maxValue.takeIf { it != Int.MAX_VALUE }.let { it ?: 0 },
        offset = state.value.toFloat()
    )
}

/** Igual para listas perezosas: el alto total se estima con la media de los elementos visibles. */
fun Modifier.verticalScrollbar(state: LazyListState): Modifier = drawWithContent {
    drawContent()
    val info = state.layoutInfo
    val visible = info.visibleItemsInfo
    if (visible.isEmpty() || (!state.canScrollForward && !state.canScrollBackward)) return@drawWithContent
    val average = visible.sumOf { it.size }.toFloat() / visible.size + info.mainAxisItemSpacing
    val viewport = (info.viewportEndOffset - info.viewportStartOffset).toFloat()
    val content = maxOf(
        average * info.totalItemsCount + info.beforeContentPadding + info.afterContentPadding,
        viewport + 1f
    )
    val offset = when {
        !state.canScrollBackward -> 0f
        !state.canScrollForward -> content
        else -> average * state.firstVisibleItemIndex + state.firstVisibleItemScrollOffset
    }
    drawScrollbar(viewport, content, offset)
}

/** Dibuja la barra de desplazamiento si hay más contenido del que cabe. */
private fun ContentDrawScope.drawScrollbar(viewport: Float, content: Float, offset: Float) {
    val margin = BAR_MARGIN.toPx()
    val width = BAR_WIDTH.toPx()
    val track = size.height - margin * 2
    val thumb = scrollThumb(viewport, content, offset, track, MIN_THUMB.toPx()) ?: return
    val x = size.width - width - margin
    val corner = CornerRadius(width / 2)
    drawRoundRect(AnuarioColors.BordeTarjeta, Offset(x, margin), Size(width, track), corner)
    drawRoundRect(
        AnuarioColors.DoradoOscuro,
        Offset(x, margin + thumb.top),
        Size(width, thumb.height),
        corner
    )
}
