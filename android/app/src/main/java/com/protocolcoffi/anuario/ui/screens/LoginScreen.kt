package com.protocolcoffi.anuario.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.protocolcoffi.anuario.BuildConfig
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.data.AnuarioApi
import com.protocolcoffi.anuario.ui.a11y.accessibleFieldSemantics
import com.protocolcoffi.anuario.ui.a11y.anuarioFocusBorder
import com.protocolcoffi.anuario.ui.components.AnuarioTextField
import com.protocolcoffi.anuario.ui.components.Feedback
import com.protocolcoffi.anuario.ui.components.FeedbackCard
import com.protocolcoffi.anuario.ui.components.FieldLabel
import com.protocolcoffi.anuario.ui.components.LoadingIndicator
import com.protocolcoffi.anuario.ui.components.PrimaryButton
import com.protocolcoffi.anuario.ui.components.SectionCard
import com.protocolcoffi.anuario.ui.components.Watermark
import com.protocolcoffi.anuario.ui.components.verticalScrollbar
import com.protocolcoffi.anuario.ui.state.AppState
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import com.protocolcoffi.anuario.ui.theme.AnuarioRadius
import com.protocolcoffi.anuario.ui.theme.AnuarioStroke

/**
 * Pantalla de inicio de sesión con usuario y contraseña (`recordar: true`).
 *
 * La contraseña solo existe en memoria mientras se envía y nunca se guarda en disco ni en
 * `rememberSaveable`. Cuando la sesión caduca con HTTP 401 se muestra un aviso claro y, si hay
 * capturas pendientes, se informa de que se conservan.
 */
@Composable
fun LoginScreen(
    state: AppState,
    onLogin: (usuario: String, password: String) -> Unit,
    onClearError: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    var username by rememberSaveable { mutableStateOf("") }
    // La contraseña vive estrictamente en memoria y se limpia al salir o enviar.
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var triedSubmit by remember { mutableStateOf(false) }

    DisposableEffect(context) {
        val window = context.findLoginActivity()?.window
        val hadProtection = window?.attributes?.flags?.and(WindowManager.LayoutParams.FLAG_SECURE) != 0
        if (!BuildConfig.DEBUG) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            password = ""
            if (!BuildConfig.DEBUG && !hadProtection) {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }

    val usernameError = triedSubmit && username.trim().isEmpty()
    val passwordError = triedSubmit && password.isEmpty()
    val requiredMessage = stringResource(R.string.login_required_field)

    /** Envía los datos de acceso. */
    fun submit() {
        triedSubmit = true
        val cleanUser = username.trim()
        if (cleanUser.isEmpty() || password.isEmpty() || state.loggingIn) return
        focusManager.clearFocus()
        val secret = password
        password = ""
        onLogin(cleanUser, secret)
    }

    val loginErrorFeedback = state.loginError?.let { err ->
        val text = when {
            err.isAuthError -> stringResource(R.string.login_invalid_credentials)
            err.isRateLimitError -> stringResource(
                R.string.error_rate_limit_body,
                (err.retryAfterSeconds ?: 15).coerceAtLeast(1)
            )
            err.isNetworkError -> stringResource(R.string.error_network_body)
            err.code == "VALIDATION_ERROR" -> stringResource(R.string.login_required_field)
            else -> stringResource(R.string.error_generic_body)
        }
        Feedback(ok = false, text = text, reference = err.requestId?.takeIf { it.isNotBlank() })
    }

    val scrollState = rememberScrollState()
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AnuarioColors.Pergamino),
        contentAlignment = Alignment.TopCenter
    ) {
        Watermark()
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize()
                .verticalScrollbar(scrollState)
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (state.sessionExpiredNotice) {
                SessionExpiredCard(hasPendingContent = state.hasPendingCaptureContent)
            }

            SectionCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(AnuarioColors.Verde),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = null,
                            tint = AnuarioColors.Dorado,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.login_title),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = AnuarioColors.Verde,
                            modifier = Modifier.semantics { heading() }
                        )
                        Text(
                            text = stringResource(R.string.login_subtitle),
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = AnuarioColors.TintaSecundaria
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FieldLabel(stringResource(R.string.login_username_label))
                    AnuarioTextField(
                        value = username,
                        onValueChange = { raw ->
                            username = raw.filter { !it.isISOControl() && !it.isWhitespace() }
                                .take(AnuarioApi.MAX_USERNAME_LENGTH)
                            onClearError()
                        },
                        placeholder = stringResource(R.string.login_username_placeholder),
                        enabled = !state.loggingIn,
                        imeAction = ImeAction.Next,
                        onImeAction = { focusManager.moveFocus(FocusDirection.Down) },
                        isError = usernameError,
                        contentDescriptionLabel = stringResource(R.string.login_username_label),
                        errorDescription = requiredMessage
                    )
                    if (usernameError) {
                        Text(
                            text = requiredMessage,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = AnuarioColors.Error,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FieldLabel(stringResource(R.string.login_password_label))
                    val togglePasswordLabel = stringResource(
                        if (passwordVisible) R.string.login_hide_password_cd
                        else R.string.login_show_password_cd
                    )
                    AnuarioTextField(
                        value = password,
                        onValueChange = { raw ->
                            password = raw.take(AnuarioApi.MAX_PASSWORD_LENGTH)
                            onClearError()
                        },
                        placeholder = stringResource(R.string.login_password_placeholder),
                        keyboardType = KeyboardType.Password,
                        visualTransformation = if (passwordVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        enabled = !state.loggingIn,
                        imeAction = ImeAction.Done,
                        onImeAction = ::submit,
                        isError = passwordError,
                        contentDescriptionLabel = stringResource(R.string.login_password_label),
                        errorDescription = requiredMessage,
                        trailing = {
                            IconButton(
                                onClick = { passwordVisible = !passwordVisible },
                                enabled = !state.loggingIn,
                                modifier = Modifier
                                    .anuarioFocusBorder(CircleShape, AnuarioColors.DoradoOscuro)
                                    .accessibleFieldSemantics(togglePasswordLabel)
                            ) {
                                Icon(
                                    imageVector = if (passwordVisible) {
                                        Icons.Filled.VisibilityOff
                                    } else {
                                        Icons.Filled.Visibility
                                    },
                                    contentDescription = null,
                                    tint = AnuarioColors.TintaSecundaria,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    )
                    if (passwordError) {
                        Text(
                            text = requiredMessage,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = AnuarioColors.Error,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                        )
                    }
                }

                loginErrorFeedback?.let { FeedbackCard(it) }

                if (state.loggingIn) {
                    LoadingIndicator(stringResource(R.string.login_loading))
                }

                PrimaryButton(
                    text = stringResource(R.string.login_submit_btn),
                    icon = Icons.AutoMirrored.Filled.Login,
                    enabled = !state.loggingIn,
                    onClick = ::submit,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/** Aviso de sesión caducada; indica si se conserva contenido sin enviar. */
@Composable
private fun SessionExpiredCard(hasPendingContent: Boolean) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(AnuarioRadius.md),
        color = AnuarioColors.AvisoFondo,
        border = BorderStroke(AnuarioStroke.accent, AnuarioColors.Dorado)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(AnuarioColors.Verde.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Info,
                    contentDescription = null,
                    tint = AnuarioColors.Verde,
                    modifier = Modifier.size(17.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(R.string.session_expired_title),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = AnuarioColors.Tinta,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    text = stringResource(
                        if (hasPendingContent) R.string.session_expired_preserved
                        else R.string.session_expired_body
                    ),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = AnuarioColors.TintaSecundaria
                )
            }
        }
    }
}

/** Busca la actividad que contiene este contexto, aunque esté envuelto. */
private tailrec fun Context.findLoginActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findLoginActivity()
    else -> null
}
