package com.protocolcoffi.anuario.ui.components

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.ui.state.OpOutcome
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import com.protocolcoffi.anuario.ui.theme.AnuarioRadius
import com.protocolcoffi.anuario.ui.theme.AnuarioStroke
import com.protocolcoffi.anuario.ui.theme.AnuarioTextStyles

/** Mensaje de resultado de una acción (subida, guardado…) sin jerga técnica expuesta. */
data class Feedback(
    val ok: Boolean,
    val text: String,
    val reference: String? = null
)

/** Traduce el resultado del ViewModel a un mensaje claro y localizado para el usuario final. */
fun OpOutcome.toFeedback(context: Context, successText: String): Feedback = when (this) {
    OpOutcome.Ok -> Feedback(ok = true, text = successText)
    is OpOutcome.Failure -> {
        val localizedText = when {
            code == "UPLOAD_CANCELLED" -> context.getString(R.string.video_upload_cancelled)
            code == "UPLOAD_IN_PROGRESS" -> context.getString(R.string.upload_in_progress)
            code == "NETWORK_UNAVAILABLE" || httpStatus == 0 -> context.getString(R.string.upload_offline)
            code == "RATE_LIMITED" || httpStatus == 429 -> context.getString(
                R.string.error_rate_limit_body,
                (retryAfterSeconds ?: 15).coerceAtLeast(1)
            )
            code == "UNAUTHORIZED" || httpStatus == 401 || httpStatus == 403 ->
                context.getString(R.string.error_token_body)
            code == "PAYLOAD_TOO_LARGE" || httpStatus == 413 ->
                context.getString(R.string.error_file_too_large)
            code == "UNSUPPORTED_MEDIA_TYPE" || httpStatus == 415 ->
                context.getString(R.string.error_unsupported_media)
            code == "NOT_FOUND" || httpStatus == 404 ->
                context.getString(R.string.error_not_found)
            code == "VALIDATION_ERROR" || httpStatus == 422 ->
                context.getString(R.string.error_validation_generic)
            else -> context.getString(R.string.error_generic_body)
        }
        Feedback(
            ok = false,
            text = localizedText,
            reference = requestId?.takeIf { it.isNotBlank() }
        )
    }
}

/**
 * Tarjeta de feedback con fondo semántico suave (verde o granate sobre pergamino)
 * y `liveRegion = Polite` para anuncio automático en TalkBack.
 */
@Composable
fun FeedbackCard(feedback: Feedback, modifier: Modifier = Modifier) {
    val accent = if (feedback.ok) AnuarioColors.Verde else AnuarioColors.Error
    val bg = if (feedback.ok) AnuarioColors.VerdeFondo else AnuarioColors.ErrorFondo

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(AnuarioRadius.md),
        color = bg,
        border = BorderStroke(AnuarioStroke.hairline, accent.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (feedback.ok) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(17.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = feedback.text,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.Medium,
                    color = AnuarioColors.Tinta
                )
                feedback.reference?.let { ref ->
                    Text(
                        text = stringResource(R.string.error_support_ref, ref),
                        style = AnuarioTextStyles.TabularMeta,
                        color = AnuarioColors.TintaTerciaria
                    )
                }
            }
        }
    }
}
