package com.protocolcoffi.anuario.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.data.SettingsStore
import com.protocolcoffi.anuario.ui.AppViewModel
import com.protocolcoffi.anuario.ui.components.AnuarioTextField
import com.protocolcoffi.anuario.ui.components.FieldLabel
import com.protocolcoffi.anuario.ui.components.HealthLayersPanel
import com.protocolcoffi.anuario.ui.components.PrimaryButton
import com.protocolcoffi.anuario.ui.components.SectionCard
import com.protocolcoffi.anuario.ui.components.SegmentOption
import com.protocolcoffi.anuario.ui.components.SegmentedControl
import com.protocolcoffi.anuario.ui.components.TokenSecurityBadge
import com.protocolcoffi.anuario.ui.state.AppState
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import com.protocolcoffi.anuario.ui.theme.AnuarioRadius
import com.protocolcoffi.anuario.ui.theme.AnuarioStroke
import com.protocolcoffi.anuario.ui.theme.AnuarioTextStyles

/**
 * Ajustes de conexión, idioma ES/EN y panel visual de diagnóstico de las 5 capas `/health`.
 */
@Composable
fun SettingsScreen(
    state: AppState,
    vm: AppViewModel,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    var apiUrl by rememberSaveable { mutableStateOf(state.apiUrl) }
    var token by remember(state.token) { mutableStateOf(state.token) }
    var tokenVisible by rememberSaveable { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    var urlError by remember { mutableStateOf(false) }

    val dirty = apiUrl != state.apiUrl || token != state.token
    val invalidUrlMessage = stringResource(R.string.settings_url_invalid)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AnuarioColors.Pergamino)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Tarjeta de conexión (URL + Token + Keystore)
        SectionCard {
            Text(
                text = stringResource(R.string.settings_section_connection).uppercase(),
                style = AnuarioTextStyles.Eyebrow,
                modifier = Modifier.semantics { heading() }
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FieldLabel(stringResource(R.string.settings_api_url))
                AnuarioTextField(
                    value = apiUrl,
                    onValueChange = {
                        apiUrl = it
                        urlError = false
                        saved = false
                    },
                    placeholder = "https://coffi-relay.coffi-anuario.workers.dev/api/v1",
                    isError = urlError,
                    contentDescriptionLabel = stringResource(R.string.settings_api_url),
                    errorDescription = invalidUrlMessage
                )
                if (urlError) {
                    Text(
                        text = invalidUrlMessage,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = AnuarioColors.Error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FieldLabel(stringResource(R.string.settings_token))
                AnuarioTextField(
                    value = token,
                    onValueChange = {
                        token = it
                        saved = false
                    },
                    visualTransformation = if (tokenVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    contentDescriptionLabel = stringResource(R.string.settings_token),
                    trailing = {
                        IconButton(onClick = { tokenVisible = !tokenVisible }) {
                            Icon(
                                imageVector = if (tokenVisible) {
                                    Icons.Filled.VisibilityOff
                                } else {
                                    Icons.Filled.Visibility
                                },
                                contentDescription = stringResource(
                                    if (tokenVisible) R.string.token_hide else R.string.token_show
                                ),
                                tint = AnuarioColors.TintaSecundaria,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                )
                TokenSecurityBadge(
                    encrypted = state.isTokenEncrypted,
                    label = stringResource(
                        if (state.isTokenEncrypted) R.string.settings_token_encrypted
                        else R.string.settings_token_unencrypted
                    )
                )
                Text(
                    text = stringResource(R.string.settings_token_hint),
                    fontSize = 12.sp,
                    color = AnuarioColors.TintaTerciaria
                )
            }

            PrimaryButton(
                text = stringResource(R.string.settings_save_btn),
                icon = Icons.Filled.Save,
                enabled = dirty || urlError,
                onClick = {
                    focusManager.clearFocus()
                    if (!SettingsStore.isValidBaseUrl(apiUrl)) {
                        urlError = true
                    } else {
                        val normalized = SettingsStore.normalizeBaseUrl(apiUrl)
                        apiUrl = normalized
                        token = token.trim()
                        vm.saveSettings(normalized, token)
                        saved = true
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            if (saved && !dirty) {
                Surface(
                    shape = RoundedCornerShape(AnuarioRadius.sm),
                    color = AnuarioColors.VerdeFondo,
                    border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.Verde.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { liveRegion = LiveRegionMode.Polite }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = AnuarioColors.Verde,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.settings_saved),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AnuarioColors.Verde
                        )
                    }
                }
            }
        }

        // Tarjeta de idioma con selector segmentado accesible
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
            SegmentedControl(
                options = listOf(
                    SegmentOption("es", stringResource(R.string.settings_lang_es)),
                    SegmentOption("en", stringResource(R.string.settings_lang_en))
                ),
                selected = state.language,
                onSelect = vm::setLanguage,
                role = Role.RadioButton
            )
        }

        // Tarjeta de diagnóstico visual de las 5 capas de persistencia
        SectionCard {
            Text(
                text = stringResource(R.string.settings_section_diagnostics).uppercase(),
                style = AnuarioTextStyles.Eyebrow,
                modifier = Modifier.semantics { heading() }
            )
            PrimaryButton(
                text = stringResource(R.string.settings_health_btn),
                icon = Icons.Filled.Layers,
                onClick = { vm.checkHealth() },
                enabled = !state.checkingHealth,
                modifier = Modifier.fillMaxWidth()
            )
            when {
                state.checkingHealth -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        color = AnuarioColors.Verde,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.health_checking),
                        fontSize = 13.sp,
                        color = AnuarioColors.TintaSecundaria
                    )
                }

                state.health != null -> HealthLayersPanel(health = state.health)

                state.healthError != null -> Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    shape = RoundedCornerShape(AnuarioRadius.sm),
                    color = AnuarioColors.ErrorFondo,
                    border = BorderStroke(AnuarioStroke.hairline, AnuarioColors.Error.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = stringResource(R.string.health_fail, state.healthError.orEmpty()),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = AnuarioColors.Error,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }
        }

        // Pie de arquitectura y contrato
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
                    text = stringResource(R.string.settings_footer_build),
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
