package com.protocolcoffi.anuario.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.data.Personaje
import com.protocolcoffi.anuario.ui.theme.AnuarioColors

/** Personaje fijo al que va la captura cuando la pantalla se abre desde su ficha. */
@Composable
fun CaptureSubject(personaje: Personaje, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        PortraitThumb(personaje, size = 40.dp)
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.capture_for),
                fontSize = 12.sp,
                color = AnuarioColors.TintaSecundaria
            )
            Text(
                text = personaje.nombre,
                fontSize = 16.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.SemiBold,
                color = AnuarioColors.Tinta
            )
        }
    }
}
