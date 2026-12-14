package com.protocolcoffi.anuario.ui.components

import androidx.compose.ui.semantics.clearAndSetSemantics
import com.protocolcoffi.anuario.ui.a11y.accessibleFieldSemantics
import androidx.compose.ui.platform.LocalDensity
import android.content.res.Configuration
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.ui.a11y.anuarioFocusBorder
import com.protocolcoffi.anuario.ui.a11y.rememberReducedMotion
import com.protocolcoffi.anuario.ui.navigation.TabId
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import com.protocolcoffi.anuario.ui.theme.AnuarioElevation
import com.protocolcoffi.anuario.ui.theme.AnuarioStroke

/**
 * Barra inferior de navegación en pergamino elevado con filete dorado superior.
 *
 * Usa `selectable` + [Role.Tab] dentro de `selectableGroup` con objetivos táctiles ≥ 52 dp.
 */
@Composable
fun BottomNav(current: TabId, onSelect: (TabId) -> Unit) {
    Surface(
        color = AnuarioColors.TarjetaElevada,
        shadowElevation = AnuarioElevation.dock
    ) {
        Column {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(AnuarioStroke.hairline)
                    .background(AnuarioColors.Dorado.copy(alpha = 0.50f))
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup()
                    .navigationBarsPadding()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .padding(horizontal = 6.dp, vertical = 6.dp)
            ) {
                BottomItem(
                    tab = TabId.ANUARIO,
                    label = stringResource(R.string.tab_anuario),
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    iconOutline = Icons.AutoMirrored.Outlined.MenuBook,
                    current = current,
                    onSelect = onSelect
                )
                BottomItem(
                    tab = TabId.RETRATO,
                    label = stringResource(R.string.tab_retrato),
                    icon = Icons.Filled.PhotoCamera,
                    iconOutline = Icons.Outlined.PhotoCamera,
                    current = current,
                    onSelect = onSelect
                )
                BottomItem(
                    tab = TabId.VIDEO,
                    label = stringResource(R.string.tab_video),
                    icon = Icons.Filled.Videocam,
                    iconOutline = Icons.Outlined.Videocam,
                    current = current,
                    onSelect = onSelect
                )
                BottomItem(
                    tab = TabId.GPS,
                    label = stringResource(R.string.tab_gps),
                    icon = Icons.Filled.Place,
                    iconOutline = Icons.Outlined.Place,
                    current = current,
                    onSelect = onSelect
                )
            }
        }
    }
}

@Composable
private fun RowScope.BottomItem(
    tab: TabId,
    label: String,
    icon: ImageVector,
    iconOutline: ImageVector,
    current: TabId,
    onSelect: (TabId) -> Unit
) {
    val active = tab == current
    val colorAnimation = if (rememberReducedMotion()) snap<Color>() else spring<Color>()
    val pillColor by animateColorAsState(
        targetValue = if (active) AnuarioColors.Verde else Color.Transparent,
        animationSpec = colorAnimation,
        label = "bottomNavPill"
    )
    val labelColor by animateColorAsState(
        targetValue = if (active) AnuarioColors.Verde else AnuarioColors.TintaSecundaria,
        animationSpec = colorAnimation,
        label = "bottomNavLabel"
    )

    val config = LocalConfiguration.current
    val landscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE
    val narrowWithLargeText = config.screenWidthDp < 380 && LocalDensity.current.fontScale >= 1.5f
    val captionLabel = if (narrowWithLargeText) {
        when (tab) {
            TabId.ANUARIO -> stringResource(R.string.tab_anuario_compact)
            TabId.RETRATO -> stringResource(R.string.tab_retrato_compact)
            else -> label
        }
    } else {
        label
    }
    val itemModifier = Modifier
        .weight(1f)
        .heightIn(min = 52.dp)
        .clip(RoundedCornerShape(12.dp))
        .anuarioFocusBorder(RoundedCornerShape(12.dp), AnuarioColors.DoradoOscuro)
        .selectable(selected = active, role = Role.Tab, onClick = { onSelect(tab) })
        .accessibleFieldSemantics(label)
        .padding(vertical = 4.dp)
    val symbol: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(pillColor)
                .padding(horizontal = if (landscape) 9.dp else 18.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (active) icon else iconOutline,
                contentDescription = null,
                tint = if (active) AnuarioColors.Pergamino else labelColor,
                modifier = Modifier.size(21.dp)
            )
        }
    }
    val caption: @Composable () -> Unit = {
        Text(
            text = captionLabel,
            modifier = Modifier.clearAndSetSemantics {},
            color = labelColor,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center
        )
    }

    if (landscape) {
        Row(
            modifier = itemModifier.padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
        ) {
            symbol()
            caption()
        }
    } else {
        Column(
            modifier = itemModifier,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)
        ) {
            symbol()
            caption()
        }
    }
}
