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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import com.protocolcoffi.anuario.ui.components.PrimaryButton
import com.protocolcoffi.anuario.ui.components.SectionCard
import com.protocolcoffi.anuario.ui.state.AppState
import com.protocolcoffi.anuario.ui.theme.AnuarioColors

/**
 * Ajustes de conexión, idioma y diagnóstico de `/health`.
 *
 * Antes se guardaba con un `LaunchedEffect` que disparaba una petición por cada pausa al
 * teclear y no daba ninguna confirmación; ahora hay un botón explícito, validación de URL y
 * un mensaje que se anuncia por TalkBack.
 */
@Composable
fun SettingsScreen(
    state: AppState,
    vm: AppViewModel,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    var apiUrl by rememberSaveable { mutableStateOf(state.apiUrl) }
    var token by rememberSaveable { mutableStateOf(state.token) }
    var tokenVisible by rememberSaveable { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    var urlError by remember { mutableStateOf(false) }

    val dirty = apiUrl != state.apiUrl || token != state.token

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionCard {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                FieldLabel(stringResource(R.string.settings_api_url))
                AnuarioTextField(
                    value = apiUrl,
                    onValueChange = {
                        apiUrl = it
                        urlError = false
                        saved = false
                    },
                    placeholder = "http://192.168.1.42:8000/api/v1"
                )
                if (urlError) {
                    Text(
                        text = stringResource(R.string.settings_url_invalid),
                        fontSize = 11.sp,
                        color = AnuarioColors.Error
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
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
                    trailing = {
                        IconButton(
                            onClick = { tokenVisible = !tokenVisible },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = if (tokenVisible) {
                                    Icons.Filled.VisibilityOff
                                } else {
                                    Icons.Filled.Visibility
                                },
                                contentDescription = stringResource(
                                    if (tokenVisible) R.string.token_hide else R.string.token_show
                                ),
                                tint = AnuarioColors.Tinta.copy(alpha = 0.7f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                )
                Text(
                    text = stringResource(R.string.settings_token_hint),
                    fontSize = 11.sp,
                    color = AnuarioColors.Tinta.copy(alpha = 0.7f)
                )
            }

            PrimaryButton(
                text = stringResource(R.string.settings_save_btn),
                icon = Icons.Filled.Save,
                enabled = dirty || urlError,
                onClick = {
                    focusManager.clearFocus()
                    if (apiUrl.isBlank()) {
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
                Text(
                    text = stringResource(R.string.settings_saved),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AnuarioColors.Verde,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
        }

        SectionCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    Icons.Filled.Language,
                    contentDescription = null,
                    tint = AnuarioColors.Dorado,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = stringResource(R.string.settings_language),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AnuarioColors.Verde
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LanguageButton(
                    label = stringResource(R.string.settings_lang_es),
                    active = state.language == "es",
                    onClick = { vm.setLanguage("es") },
                    modifier = Modifier.weight(1f)
                )
                LanguageButton(
                    label = stringResource(R.string.settings_lang_en),
                    active = state.language == "en",
                    onClick = { vm.setLanguage("en") },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        SectionCard {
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        color = AnuarioColors.Verde,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = stringResource(R.string.health_checking),
                        fontSize = 12.sp,
                        color = AnuarioColors.Tinta.copy(alpha = 0.7f)
                    )
                }

                state.health != null -> {
                    Text(
                        text = stringResource(
                            R.string.health_ok,
                            state.health.capas.size,
                            state.health.version ?: stringResource(R.string.meta_no_data)
                        ),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AnuarioColors.Verde,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                    if (state.health.capas.isNotEmpty()) {
                        Text(
                            text = stringResource(
                                R.string.health_layers,
                                state.health.capas.joinToString(" · ") {
                                    "${it.nombre}: ${it.estado}"
                                }
                            ),
                            fontSize = 11.sp,
                            color = AnuarioColors.Tinta.copy(alpha = 0.75f)
                        )
                    }
                }

                state.healthError != null -> Text(
                    text = stringResource(R.string.health_fail, state.healthError.orEmpty()),
                    fontSize = 11.sp,
                    color = AnuarioColors.Error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = stringResource(R.string.settings_footer_build),
                fontSize = 11.sp,
                color = AnuarioColors.Tinta.copy(alpha = 0.7f)
            )
            Text(
                text = stringResource(R.string.settings_footer_data),
                fontSize = 11.sp,
                color = AnuarioColors.Tinta.copy(alpha = 0.7f)
            )
        }
    }
}

/** Botón de idioma como opción seleccionable (`Role.RadioButton`) para TalkBack. */
@Composable
private fun LanguageButton(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.selectable(
            selected = active,
            role = Role.RadioButton,
            onClick = onClick
        ),
        shape = RoundedCornerShape(8.dp),
        color = if (active) AnuarioColors.Verde else AnuarioColors.Tarjeta,
        border = BorderStroke(
            if (active) 2.dp else 1.dp,
            if (active) AnuarioColors.Verde else AnuarioColors.Dorado.copy(alpha = 0.45f)
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (active) AnuarioColors.Verde else AnuarioColors.Tarjeta)
                .padding(horizontal = 10.dp, vertical = 13.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = if (active) AnuarioColors.Pergamino else AnuarioColors.Tinta,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
