package com.protocolcoffi.anuario.ui.screens

import android.view.View
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.KeyboardType
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WifiFind
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.data.SettingsStore
import com.protocolcoffi.anuario.ui.AppViewModel
import com.protocolcoffi.anuario.ui.a11y.anuarioFocusBorder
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
 * Ajustes pensados para el usuario final: idioma, estado del servicio con protección activa
 * y ajustes avanzados plegables de solo escritura (el token almacenado jamás se muestra).
 */
@Composable
fun SettingsScreen(
    state: AppState,
    vm: AppViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    var advancedExpanded by rememberSaveable { mutableStateOf(!state.hasToken) }
    var apiUrl by remember(state.apiUrl) { mutableStateOf(state.apiUrl) }
    // Campo estrictamente de solo escritura y únicamente en memoria (nunca rememberSaveable).
    var newAccessKey by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }
    var urlError by remember { mutableStateOf(false) }
    var keyError by remember { mutableStateOf(false) }
    val canChangeConnection = !state.uploadingPortrait && !state.uploadingVideo && !state.savingLocation
    val focusedView = LocalView.current

    // Mantener la protección hasta que desaparezca también la animación de salida.
    DisposableEffect(context, focusedView) {
        val window = context.findActivity()?.window
        val hadProtection = window?.attributes?.flags?.and(WindowManager.LayoutParams.FLAG_SECURE) != 0
        val priorAutofill = focusedView.importantForAutofill
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        focusedView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        onDispose {
            focusedView.importantForAutofill = priorAutofill
            if (!hadProtection) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    val dirty = apiUrl.trim() != state.apiUrl || newAccessKey.trim().isNotEmpty()
    val invalidUrlMessage = stringResource(R.string.settings_url_invalid)
    val keyErrorMessage = stringResource(R.string.settings_key_invalid)
    val connectionProtected = state.hasToken && state.isTokenEncrypted

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AnuarioColors.Pergamino)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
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

        // Conexión y estado del servicio
        SectionCard {
            Text(
                text = stringResource(R.string.settings_section_status).uppercase(),
                style = AnuarioTextStyles.Eyebrow,
                modifier = Modifier.semantics { heading() }
            )

            TokenSecurityBadge(
                protected = connectionProtected,
                label = stringResource(
                    if (connectionProtected) R.string.settings_security_active
                    else R.string.settings_security_missing
                )
            )

            PrimaryButton(
                text = stringResource(R.string.settings_health_btn),
                icon = Icons.Filled.WifiFind,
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

        // Ajustes avanzados (plegados por defecto; clave estrictamente de solo escritura)
        SectionCard {
            val toggleLabel = stringResource(
                if (advancedExpanded) R.string.settings_advanced_collapse
                else R.string.settings_advanced_expand
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(AnuarioRadius.sm))
                    .anuarioFocusBorder(RoundedCornerShape(AnuarioRadius.sm))
                    .clickable(
                        role = Role.Button,
                        onClickLabel = toggleLabel,
                        onClick = {
                            if (advancedExpanded) {
                                newAccessKey = ""
                                keyError = false
                                focusManager.clearFocus()
                            }
                            advancedExpanded = !advancedExpanded
                        }
                    )
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Tune,
                    contentDescription = null,
                    tint = AnuarioColors.DoradoOscuro,
                    modifier = Modifier.size(18.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.settings_section_advanced),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = AnuarioColors.Verde,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        text = stringResource(R.string.settings_advanced_subtitle),
                        fontSize = 12.sp,
                        color = AnuarioColors.TintaSecundaria
                    )
                }
                Icon(
                    imageVector = if (advancedExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = AnuarioColors.Verde,
                    modifier = Modifier.size(22.dp)
                )
            }

            AnimatedVisibility(visible = advancedExpanded) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        FieldLabel(stringResource(R.string.settings_api_url))
                        AnuarioTextField(
                            value = apiUrl,
                            onValueChange = { raw ->
                                apiUrl = raw.filter { !it.isISOControl() }
                                    .take(SettingsStore.MAX_URL_LENGTH)
                                urlError = false
                                saved = false
                            },
                            placeholder = SettingsStore.DEFAULT_API_URL,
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
                        FieldLabel(stringResource(R.string.settings_token_new))
                        AnuarioTextField(
                            value = newAccessKey,
                            onValueChange = { raw ->
                                newAccessKey = raw.take(SettingsStore.MAX_TOKEN_LENGTH + 1)
                                keyError = false
                                saved = false
                            },
                            placeholder = stringResource(R.string.settings_token_new_placeholder),
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardType = KeyboardType.Password,
                            isError = keyError,
                            errorDescription = keyErrorMessage,
                            contentDescriptionLabel = stringResource(R.string.settings_token_new)
                        )
                        if (keyError) {
                            Text(
                                text = keyErrorMessage,
                                color = AnuarioColors.Error,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                            )
                        }
                        Text(
                            text = stringResource(R.string.settings_token_hint),
                            fontSize = 12.sp,
                            color = AnuarioColors.TintaTerciaria
                        )
                    }

                    PrimaryButton(
                        text = stringResource(R.string.settings_save_btn),
                        icon = Icons.Filled.Save,
                        enabled = canChangeConnection && (dirty || urlError),
                        onClick = {
                            focusManager.clearFocus()
                            if (!SettingsStore.isValidBaseUrl(apiUrl)) {
                                urlError = true
                            } else if (newAccessKey.isNotEmpty() && SettingsStore.sanitizeToken(newAccessKey).isEmpty()) {
                                keyError = true
                            } else {
                                val normalized = SettingsStore.normalizeBaseUrl(apiUrl)
                                val pendingKey = newAccessKey.trim().takeIf { it.isNotEmpty() }
                                if (vm.saveSettings(normalized, pendingKey)) {
                                    apiUrl = normalized
                                    newAccessKey = ""
                                    saved = true
                                } else {
                                    urlError = true
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (saved && !dirty) {
                        Surface(
                            shape = RoundedCornerShape(AnuarioRadius.sm),
                            color = AnuarioColors.VerdeFondo,
                            border = BorderStroke(
                                AnuarioStroke.hairline,
                                AnuarioColors.Verde.copy(alpha = 0.35f)
                            ),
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

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
