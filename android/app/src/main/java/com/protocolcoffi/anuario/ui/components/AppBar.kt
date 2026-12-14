package com.protocolcoffi.anuario.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.ui.theme.AnuarioColors

/**
 * Cabecera común de todas las pantallas.
 *
 * Mantiene el mismo alto y la misma jerarquía en pestañas y pantallas hijas: título a la
 * izquierda (con «atrás» cuando procede), selector de idioma y acceso a ajustes.
 */
@Composable
fun AnuarioTopBar(
    title: String,
    languageTag: String,
    onBack: (() -> Unit)? = null,
    onSettings: (() -> Unit)? = null,
    onToggleLanguage: () -> Unit
) {
    Surface(color = AnuarioColors.Verde) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .heightIn(min = 56.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = AnuarioColors.Pergamino,
                        modifier = Modifier.size(22.dp)
                    )
                }
            } else {
                Box(Modifier.width(10.dp))
            }

            Text(
                text = title,
                color = AnuarioColors.Pergamino,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.2).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = if (onBack != null) 2.dp else 6.dp)
            )

            LanguageTagButton(tag = languageTag, onClick = onToggleLanguage)

            if (onSettings != null) {
                IconButton(onClick = onSettings) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = stringResource(R.string.action_settings),
                        tint = AnuarioColors.Pergamino,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        }
    }
}

/**
 * Selector ES/EN. Conserva el aspecto de etiqueta del prototipo, pero con un área táctil
 * de 48 dp y descripción para TalkBack (antes era un `Box` de ~28 dp sin etiqueta).
 */
@Composable
private fun LanguageTagButton(tag: String, onClick: () -> Unit) {
    val description = stringResource(R.string.action_language)
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, AnuarioColors.Dorado, RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
            .semantics { contentDescription = "$description · ${tag.uppercase()}" },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = tag.uppercase(),
            color = AnuarioColors.Pergamino,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp
        )
    }
}
