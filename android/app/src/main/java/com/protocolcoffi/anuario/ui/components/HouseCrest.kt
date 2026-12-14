package com.protocolcoffi.anuario.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.protocolcoffi.anuario.ui.theme.AnuarioColors

/**
 * Escudo heráldico minimalista por casa (trazo vectorial puro).
 *
 * Refuerza visualmente cada casa con una forma distintiva además del color y el texto,
 * cumpliendo la regla del contrato (§7.1): nunca depender solo del color.
 */
@Composable
fun HouseCrest(
    casa: String?,
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    tintOverride: Color? = null
) {
    val fill = tintOverride ?: AnuarioColors.casaFondo(casa)
    val detail = when {
        tintOverride != null -> AnuarioColors.Pergamino
        casa == "Hufflepuff" -> AnuarioColors.Tinta
        casa == null -> AnuarioColors.TintaSecundaria
        else -> AnuarioColors.Dorado
    }
    val border = when {
        tintOverride != null -> tintOverride
        casa == "Hufflepuff" -> AnuarioColors.DoradoOscuro
        casa == null -> AnuarioColors.SinCasaBorde
        else -> AnuarioColors.Dorado
    }

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = (w * 0.08f).coerceAtLeast(1f)

        val shield = Path().apply {
            moveTo(w * 0.14f, h * 0.10f)
            lineTo(w * 0.86f, h * 0.10f)
            lineTo(w * 0.86f, h * 0.54f)
            cubicTo(w * 0.86f, h * 0.76f, w * 0.67f, h * 0.88f, w * 0.50f, h * 0.94f)
            cubicTo(w * 0.33f, h * 0.88f, w * 0.14f, h * 0.76f, w * 0.14f, h * 0.54f)
            close()
        }

        drawPath(path = shield, color = fill)
        drawPath(path = shield, color = border, style = Stroke(width = stroke))

        // Marca geométrica distintiva por casa dentro del escudo
        val innerStroke = Stroke(width = (w * 0.10f).coerceAtLeast(1.2f), cap = StrokeCap.Round)
        when (casa) {
            "Gryffindor" -> {
                // Chevrón ascendente (valor)
                val chevron = Path().apply {
                    moveTo(w * 0.30f, h * 0.58f)
                    lineTo(w * 0.50f, h * 0.34f)
                    lineTo(w * 0.70f, h * 0.58f)
                }
                drawPath(chevron, color = detail, style = innerStroke)
            }
            "Slytherin" -> {
                // Trazo serpentino en S (astucia)
                val wave = Path().apply {
                    moveTo(w * 0.64f, h * 0.30f)
                    cubicTo(w * 0.32f, h * 0.32f, w * 0.36f, h * 0.50f, w * 0.50f, h * 0.52f)
                    cubicTo(w * 0.66f, h * 0.54f, w * 0.66f, h * 0.70f, w * 0.36f, h * 0.72f)
                }
                drawPath(wave, color = detail, style = innerStroke)
            }
            "Ravenclaw" -> {
                // Alas abiertas / diamante de sabiduría
                val diamond = Path().apply {
                    moveTo(w * 0.50f, h * 0.27f)
                    lineTo(w * 0.68f, h * 0.50f)
                    lineTo(w * 0.50f, h * 0.73f)
                    lineTo(w * 0.32f, h * 0.50f)
                    close()
                }
                drawPath(diamond, color = detail, style = Stroke(width = stroke))
            }
            "Hufflepuff" -> {
                // Dos barras paralelas de lealtad
                drawLine(
                    color = detail,
                    start = Offset(w * 0.30f, h * 0.42f),
                    end = Offset(w * 0.70f, h * 0.42f),
                    strokeWidth = innerStroke.width,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = detail,
                    start = Offset(w * 0.34f, h * 0.58f),
                    end = Offset(w * 0.66f, h * 0.58f),
                    strokeWidth = innerStroke.width,
                    cap = StrokeCap.Round
                )
            }
            else -> {
                // Punto central neutro para «Sin casa»
                drawCircle(
                    color = detail,
                    radius = w * 0.11f,
                    center = Offset(w * 0.50f, h * 0.50f)
                )
            }
        }
    }
}
