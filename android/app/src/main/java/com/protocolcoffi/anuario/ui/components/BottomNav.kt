package com.protocolcoffi.anuario.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.ui.navigation.TabId
import com.protocolcoffi.anuario.ui.theme.AnuarioColors

/**
 * Barra inferior de navegación.
 *
 * Usa `selectable` con [Role.Tab] y un `selectableGroup`, de modo que TalkBack anuncia
 * «pestaña, seleccionada» y el lector puede saltar entre pestañas con gestos.
 */
@Composable
fun BottomNav(current: TabId, onSelect: (TabId) -> Unit) {
    Surface(color = AnuarioColors.Tarjeta) {
        Column {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(AnuarioColors.Dorado.copy(alpha = 0.45f))
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup()
                    .navigationBarsPadding()
                    .padding(vertical = 4.dp)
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
    val pillColor by animateColorAsState(
        targetValue = if (active) AnuarioColors.Verde else Color.Transparent,
        label = "bottomNavPill"
    )
    val contentColor by animateColorAsState(
        targetValue = if (active) AnuarioColors.Verde else AnuarioColors.Tinta.copy(alpha = 0.72f),
        label = "bottomNavContent"
    )

    Column(
        modifier = Modifier
            .weight(1f)
            .selectable(
                selected = active,
                role = Role.Tab,
                onClick = { onSelect(tab) }
            )
            .padding(top = 5.dp, bottom = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(pillColor)
                .padding(horizontal = 17.dp, vertical = 4.dp)
        ) {
            Icon(
                imageVector = if (active) icon else iconOutline,
                contentDescription = null,
                tint = if (active) AnuarioColors.Pergamino else contentColor,
                modifier = Modifier.size(20.dp)
            )
        }
        Text(
            text = label,
            color = contentColor,
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}
