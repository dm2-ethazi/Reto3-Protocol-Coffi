package com.protocolcoffi.anuario.ui.components

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.ui.state.OpOutcome
import com.protocolcoffi.anuario.ui.theme.AnuarioColors

/** Mensaje de resultado de una acción (subida, guardado…) listo para pintar. */
data class Feedback(
    val ok: Boolean,
    val text: String,
    val code: String? = null
)

/**
 * Traduce el resultado del ViewModel a un mensaje localizado.
 *
 * Antes cada pantalla repetía el mismo `when` y el detalle técnico a mano; así el texto,
 * el código y el `request_id` se componen en un único sitio.
 */
fun OpOutcome.toFeedback(context: Context, successText: String): Feedback = when (this) {
    OpOutcome.Ok -> Feedback(ok = true, text = successText)
    is OpOutcome.Failure -> Feedback(
        ok = false,
        text = serverMessage?.takeIf { it.isNotBlank() }
            ?: context.getString(R.string.error_generic_title),
        code = buildString {
            if (httpStatus > 0) append(httpStatus).append(' ')
            append(code)
            requestId?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
        }
    )
}

/**
 * Tarjeta de resultado. Se anuncia como región viva para que TalkBack lea el mensaje
 * en cuanto termina la operación, sin que el usuario tenga que buscarlo.
 */
@Composable
fun FeedbackCard(feedback: Feedback, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(10.dp),
        color = AnuarioColors.Tarjeta,
        border = BorderStroke(
            1.dp,
            if (feedback.ok) AnuarioColors.Verde else AnuarioColors.Error
        )
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (feedback.ok) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                contentDescription = null,
                tint = if (feedback.ok) AnuarioColors.Verde else AnuarioColors.Error,
                modifier = Modifier.size(18.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(text = feedback.text, fontSize = 13.sp, color = AnuarioColors.Tinta)
                feedback.code?.let {
                    Text(
                        text = it,
                        fontSize = 11.sp,
                        color = if (feedback.ok) AnuarioColors.Verde else AnuarioColors.Error
                    )
                }
            }
        }
    }
}
