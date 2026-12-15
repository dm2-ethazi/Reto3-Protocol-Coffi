package com.protocolcoffi.anuario.ui.components

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.ui.a11y.accessibleFieldSemantics
import com.protocolcoffi.anuario.ui.a11y.anuarioFocusBorder
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import com.protocolcoffi.anuario.ui.theme.AnuarioElevation
import com.protocolcoffi.anuario.ui.theme.AnuarioRadius
import com.protocolcoffi.anuario.ui.theme.AnuarioStroke

/**
 * Cabecera editorial común de todas las pantallas.
 *
 * Usa un degradado sutil en verde bosque profundo con filete dorado inferior de 1 dp,
 * título en Inter Bold y controles de 48 dp (volver, idioma ES/EN y ajustes).
 */
@Composable
fun AnuarioTopBar(
    title: String,
    languageTag: String,
    onBack: (() -> Unit)? = null,
    onSettings: (() -> Unit)? = null,
    onSelectLanguage: (String) -> Unit,
    subtitle: String? = null
) {
    val largeText = LocalDensity.current.fontScale >= 1.5f
    val stackedTitle = largeText && LocalConfiguration.current.screenWidthDp < 380
    val titleBlock: @Composable (Modifier) -> Unit = { titleModifier ->
        Column(titleModifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = AnuarioColors.Pergamino,
                fontSize = 19.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.25).sp,
                modifier = Modifier.semantics { heading() },
                maxLines = if (largeText) Int.MAX_VALUE else 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = AnuarioColors.Pergamino.copy(alpha = 0.82f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }

    Surface(
        color = AnuarioColors.Verde,
        shadowElevation = AnuarioElevation.raised
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(AnuarioColors.VerdeClaro, AnuarioColors.Verde)
                    )
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .heightIn(min = 60.dp)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onBack != null) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.anuarioFocusBorder(CircleShape)
                            .accessibleFieldSemantics(stringResource(R.string.action_back))
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = null,
                            tint = AnuarioColors.Pergamino,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                } else {
                    Box(Modifier.width(10.dp))
                }

                if (stackedTitle) {
                    Box(Modifier.weight(1f))
                } else {
                    titleBlock(
                        Modifier.weight(1f)
                            .padding(start = if (onBack != null) 2.dp else 4.dp, end = 6.dp)
                    )
                }

                TopBarLanguageDropdown(
                    selectedTag = languageTag,
                    onSelectLanguage = onSelectLanguage
                )

                if (onSettings != null) {
                    IconButton(
                        onClick = onSettings,
                        modifier = Modifier.anuarioFocusBorder(CircleShape)
                            .accessibleFieldSemantics(stringResource(R.string.action_settings))
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = null,
                            tint = AnuarioColors.Pergamino,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            if (stackedTitle) {
                titleBlock(
                    Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                        .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                )
            }

            // Filete dorado característico del anuario
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(AnuarioStroke.hairline)
                    .background(AnuarioColors.Dorado.copy(alpha = 0.55f))
            )
        }
    }
}

/**
 * Selector ES/EN en píldora refinada con área táctil garantizada de 48 dp.
 */
@Composable
private fun LanguageTagButton(tag: String, onClick: () -> Unit) {
    val description = stringResource(R.string.action_language)
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(AnuarioRadius.sm))
            .background(AnuarioColors.VerdeOscuro.copy(alpha = 0.55f))
            .border(
                AnuarioStroke.hairline,
                AnuarioColors.Dorado.copy(alpha = 0.85f),
                RoundedCornerShape(AnuarioRadius.sm)
            )
            .anuarioFocusBorder(RoundedCornerShape(AnuarioRadius.sm))
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp)
            .accessibleFieldSemantics(description, stateDescription = tag.uppercase()),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = tag.uppercase(),
            modifier = Modifier.clearAndSetSemantics {},
            color = AnuarioColors.Pergamino,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp
        )
    }
}
