package com.protocolcoffi.anuario.ui.components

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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protocolcoffi.anuario.ui.theme.AnuarioColors

data class Feedback(val ok: Boolean, val text: String, val code: String? = null)

@Composable
fun FeedbackCard(feedback: Feedback, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = AnuarioColors.Tarjeta,
        border = androidx.compose.foundation.BorderStroke(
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
