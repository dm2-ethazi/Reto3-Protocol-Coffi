package com.protocolcoffi.anuario.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.WifiFind
import androidx.compose.material3.Icon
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
import com.protocolcoffi.anuario.ui.AppViewModel
import com.protocolcoffi.anuario.ui.components.DangerButton
import com.protocolcoffi.anuario.ui.components.HealthLayersPanel
import com.protocolcoffi.anuario.ui.components.LoadingIndicator
import com.protocolcoffi.anuario.ui.components.PrimaryButton
import com.protocolcoffi.anuario.ui.components.SectionCard
import com.protocolcoffi.anuario.ui.components.SettingsLanguageDropdown
import com.protocolcoffi.anuario.ui.components.TokenSecurityBadge
import com.protocolcoffi.anuario.ui.components.verticalScrollbar
import com.protocolcoffi.anuario.ui.state.AppState
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import com.protocolcoffi.anuario.ui.theme.AnuarioRadius
import com.protocolcoffi.anuario.ui.theme.AnuarioStroke
import com.protocolcoffi.anuario.ui.theme.AnuarioTextStyles

/**
 * Pantalla de ajustes: cuenta activa con cierre de sesión, selector de 12 idiomas y comprobación
 * del estado del servicio. No muestra ni permite editar direcciones ni tokens.
 */
@Composable
fun SettingsScreen(
    state: AppState,
    vm: AppViewModel,
    modifier: Modifier = Modifier
) {
    val canLogout = !state.loggingOut && !state.uploadingPortrait && !state.uploadingVideo && !state.savingLocation
    val connectionProtected = state.isAuthenticated && state.isTokenEncrypted
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AnuarioColors.Pergamino)
            .verticalScrollbar(scrollState)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Cuenta activa y cierre de sesión
        SectionCard {
            Text(
                text = stringResource(R.string.settings_section_account).uppercase(),
                style = AnuarioTextStyles.Eyebrow,
                modifier = Modifier.semantics { heading() }
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(AnuarioColors.Verde),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Person,
                        contentDescription = null,
                        tint = AnuarioColors.Dorado,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = state.activeAccount ?: stringResource(R.string.meta_no_data),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = AnuarioColors.Tinta
                    )
                    val roleLabel = when (state.activeRole?.lowercase()) {
                        "admin" -> stringResource(R.string.account_role_admin)
                        "basico", "basic", "user" -> stringResource(R.string.account_role_basic)
                        else -> state.activeRole
                    }
                    if (!roleLabel.isNullOrBlank()) {
                        Text(
                            text = roleLabel,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = AnuarioColors.TintaSecundaria
                        )
                    }
                }
            }

            TokenSecurityBadge(
                protected = connectionProtected,
                label = stringResource(
                    if (connectionProtected) R.string.settings_security_active
                    else R.string.settings_security_missing
                )
            )

            if (state.loggingOut) {
                LoadingIndicator(stringResource(R.string.logout_loading))
            }

            DangerButton(
                text = stringResource(R.string.logout_btn),
                icon = Icons.AutoMirrored.Filled.Logout,
                enabled = canLogout,
                onClick = vm::logout,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Idioma
        SectionCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.semantics { heading() }
            ) {
                Icon(
                    imageVector = Icons.Filled.Language,
                    contentDescription = null,
                    tint = AnuarioColors.DoradoOscuro,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = stringResource(R.string.settings_language),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = AnuarioColors.Verde
                )
            }
            SettingsLanguageDropdown(
                selectedTag = state.language,
                onSelectLanguage = vm::setLanguage
            )
        }

        // Estado del servicio
        SectionCard {
            Text(
                text = stringResource(R.string.settings_section_status).uppercase(),
                style = AnuarioTextStyles.Eyebrow,
                modifier = Modifier.semantics { heading() }
            )

            PrimaryButton(
                text = stringResource(R.string.settings_health_btn),
                icon = Icons.Filled.WifiFind,
                onClick = { vm.checkHealth() },
                enabled = !state.checkingHealth,
                modifier = Modifier.fillMaxWidth()
            )

            when {
                state.checkingHealth -> LoadingIndicator(stringResource(R.string.health_checking))

                state.health != null -> HealthLayersPanel(health = state.health)

                state.healthError != null -> Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    shape = RoundedCornerShape(AnuarioRadius.sm),
                    color = AnuarioColors.ErrorFondo,
                    border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.Error.copy(alpha = 0.45f))
                ) {
                    val errorText = if (state.healthError.isRateLimitError) {
                        stringResource(
                            R.string.error_rate_limit_body,
                            (state.healthError.retryAfterSeconds ?: 15).coerceAtLeast(1)
                        )
                    } else {
                        stringResource(R.string.health_fail)
                    }
                    Text(
                        text = errorText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = AnuarioColors.Error,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }
        }

        // Pie de información general
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(AnuarioRadius.md),
            color = AnuarioColors.TarjetaAlt.copy(alpha = 0.7f),
            border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.Divisor)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_footer_title),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AnuarioColors.TintaSecundaria
                )
                Text(
                    text = stringResource(R.string.settings_footer_data),
                    fontSize = 12.sp,
                    color = AnuarioColors.TintaTerciaria
                )
            }
        }
    }
}
