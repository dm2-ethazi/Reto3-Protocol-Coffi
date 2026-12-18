package com.protocolcoffi.anuario.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.data.CapaEstado
import com.protocolcoffi.anuario.data.Health
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import com.protocolcoffi.anuario.ui.theme.AnuarioRadius
import com.protocolcoffi.anuario.ui.theme.AnuarioStroke

/**
 * Panel amigable de estado del servicio y sus subsistemas.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HealthLayersPanel(
    health: Health,
    modifier: Modifier = Modifier
) {
    val operational = health.estado.equals("ok", ignoreCase = true) &&
        health.capas.all { it.estado.equals("ok", ignoreCase = true) }
    val color = if (operational) AnuarioColors.Verde else AnuarioColors.DoradoOscuro
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(AnuarioRadius.sm),
            color = if (operational) AnuarioColors.VerdeFondo else AnuarioColors.AvisoFondo,
            border = BorderStroke(AnuarioStroke.hairline, color.copy(alpha = 0.35f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (operational) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(
                        if (operational) R.string.health_ok_title else R.string.health_attention_title
                    ),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = color,
                    modifier = Modifier.semantics { heading() }
                )
            }
        }

        if (health.capas.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                health.capas.forEach { capa ->
                    LayerStatusChip(capa = capa)
                }
            }
        }
    }
}

/** Etiqueta con el nombre y el estado de una capa de datos. */
@Composable
private fun LayerStatusChip(capa: CapaEstado) {
    val ok = capa.estado.equals("ok", ignoreCase = true)
    val friendlyName = when (capa.nombre.lowercase()) {
        "json" -> stringResource(R.string.health_layer_json)
        "csv" -> stringResource(R.string.health_layer_csv)
        "xml" -> stringResource(R.string.health_layer_xml)
        "binary" -> stringResource(R.string.health_layer_binary)
        "relational" -> stringResource(R.string.health_layer_relational)
        else -> capa.nombre.replaceFirstChar { it.uppercase() }
    }
    Surface(
        modifier = Modifier.semantics(mergeDescendants = true) {},
        shape = RoundedCornerShape(AnuarioRadius.sm),
        color = if (ok) AnuarioColors.TarjetaElevada else AnuarioColors.ErrorFondo,
        border = BorderStroke(
            AnuarioStroke.hairline,
            if (ok) AnuarioColors.Verde.copy(alpha = 0.35f) else AnuarioColors.Error
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = if (ok) Icons.Filled.CheckCircle else Icons.Filled.Error,
                contentDescription = null,
                tint = if (ok) AnuarioColors.Verde else AnuarioColors.Error,
                modifier = Modifier.size(14.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = friendlyName,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AnuarioColors.Tinta
                )
                Text(
                    text = stringResource(if (ok) R.string.health_layer_ok else R.string.health_layer_issue),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (ok) AnuarioColors.Verde else AnuarioColors.Error
                )
            }
        }
    }
}

/** Indicador compacto de conexión segura para el usuario final. */
@Composable
fun TokenSecurityBadge(
    protected: Boolean,
    label: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(AnuarioRadius.sm),
        color = if (protected) AnuarioColors.VerdeFondo else AnuarioColors.AvisoFondo,
        border = BorderStroke(
            AnuarioStroke.hairline,
            if (protected) AnuarioColors.Verde.copy(alpha = 0.35f) else AnuarioColors.Dorado
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = if (protected) Icons.Filled.Lock else Icons.Filled.Warning,
                contentDescription = null,
                tint = if (protected) AnuarioColors.Verde else AnuarioColors.DoradoOscuro,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (protected) AnuarioColors.Verde else AnuarioColors.DoradoOscuro
            )
        }
    }
}
