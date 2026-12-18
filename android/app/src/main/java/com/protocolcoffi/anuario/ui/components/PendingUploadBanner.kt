package com.protocolcoffi.anuario.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.data.PendingVideoUpload
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import com.protocolcoffi.anuario.ui.theme.AnuarioRadius
import com.protocolcoffi.anuario.ui.theme.AnuarioStroke
import com.protocolcoffi.anuario.ui.theme.AnuarioTextStyles

/**
 * Tarjeta editorial que permite retomar o descartar una subida de vídeo interrumpida.
 *
 * Sobrevive a cierres de la app gracias a [PendingVideoUpload] y adapta sus botones a texto
 * grande al 200 % mediante [ActionButtonRow].
 */
@Composable
fun PendingUploadBanner(
    pending: PendingVideoUpload,
    onResume: () -> Unit,
    onDiscard: () -> Unit,
    modifier: Modifier = Modifier
) {
    val percent = (pending.progress * 100f).toInt().coerceIn(0, 100)
    val subject = pending.characterName ?: pending.slug

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(AnuarioRadius.md),
        color = AnuarioColors.AvisoFondo,
        border = BorderStroke(AnuarioStroke.accent, AnuarioColors.Dorado)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.CloudUpload,
                    contentDescription = null,
                    tint = AnuarioColors.Verde,
                    modifier = Modifier.size(20.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.pending_upload_title),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = AnuarioColors.Verde,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        text = stringResource(R.string.pending_upload_body, subject, percent),
                        style = AnuarioTextStyles.TabularMeta,
                        color = AnuarioColors.TintaSecundaria
                    )
                }
            }

            LinearProgressIndicator(
                progress = { pending.progress },
                color = AnuarioColors.Verde,
                trackColor = AnuarioColors.TarjetaElevada,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(50))
            )

            ActionButtonRow(spacing = 8.dp) { buttonModifier ->
                PrimaryButton(
                    text = stringResource(R.string.resume_upload_btn),
                    icon = Icons.Filled.Upload,
                    onClick = onResume,
                    modifier = buttonModifier
                )
                SecondaryButton(
                    text = stringResource(R.string.cancel_upload),
                    icon = Icons.Filled.Close,
                    iconTint = AnuarioColors.Error,
                    onClick = onDiscard,
                    modifier = buttonModifier
                )
            }
        }
    }
}
