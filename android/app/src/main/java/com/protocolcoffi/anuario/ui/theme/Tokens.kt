package com.protocolcoffi.anuario.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** Escala de espaciado uniforme (rejilla de 4 dp) para toda la app. */
object AnuarioSpacing {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val screen = 16.dp
    val lg = 20.dp
    val xl = 24.dp
    val xxl = 32.dp
}

/** Radios geométricos coherentes entre tarjetas, campos, botones y badges. */
object AnuarioRadius {
    val xs = 6.dp
    val sm = 10.dp
    val md = 14.dp
    val lg = 18.dp
    val xl = 24.dp
}

/** Grosores de trazo para filetes dorados, estados seleccionados y foco visible. */
object AnuarioStroke {
    val hairline = 1.dp
    val accent = 1.5.dp
    val focus = 2.dp
}

/** Elevaciones sutiles sobre papel pergamino (sombras limpias, sin peso artificial). */
object AnuarioElevation {
    val none = 0.dp
    val card = 1.dp
    val raised = 3.dp
    val dock = 6.dp
    val floating = 8.dp
}

val AnuarioShapes = Shapes(
    extraSmall = RoundedCornerShape(AnuarioRadius.xs),
    small = RoundedCornerShape(AnuarioRadius.sm),
    medium = RoundedCornerShape(AnuarioRadius.md),
    large = RoundedCornerShape(AnuarioRadius.lg),
    extraLarge = RoundedCornerShape(AnuarioRadius.xl)
)
