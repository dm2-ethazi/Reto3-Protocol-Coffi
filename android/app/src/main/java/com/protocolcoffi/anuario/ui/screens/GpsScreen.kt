package com.protocolcoffi.anuario.ui.screens

import com.protocolcoffi.anuario.ui.components.LoadingIndicator
import com.protocolcoffi.anuario.ui.components.verticalScrollbar
import kotlinx.coroutines.delay
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.net.Uri
import android.os.Looper
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.media.LocationHelper
import com.protocolcoffi.anuario.ui.AppViewModel
import com.protocolcoffi.anuario.ui.a11y.anuarioFocusBorder
import com.protocolcoffi.anuario.ui.components.ActionButtonRow
import com.protocolcoffi.anuario.ui.components.AnuarioTextField
import com.protocolcoffi.anuario.ui.components.CaptureSubject
import com.protocolcoffi.anuario.ui.components.CharacterPicker
import com.protocolcoffi.anuario.ui.components.Feedback
import com.protocolcoffi.anuario.ui.components.FeedbackCard
import com.protocolcoffi.anuario.ui.components.FieldLabel
import com.protocolcoffi.anuario.ui.components.ParchmentMapCard
import com.protocolcoffi.anuario.ui.components.PermissionPanel
import com.protocolcoffi.anuario.ui.components.PrimaryButton
import com.protocolcoffi.anuario.ui.components.SecondaryButton
import com.protocolcoffi.anuario.ui.components.SectionCard
import com.protocolcoffi.anuario.ui.components.toFeedback
import com.protocolcoffi.anuario.ui.state.AppState
import com.protocolcoffi.anuario.ui.state.GpsDraft
import com.protocolcoffi.anuario.ui.state.OpOutcome
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import com.protocolcoffi.anuario.ui.theme.AnuarioRadius
import com.protocolcoffi.anuario.ui.theme.AnuarioStroke
import com.protocolcoffi.anuario.ui.theme.AnuarioTextStyles
import java.util.Locale

/** Lugar predefinido con sus coordenadas. */
private data class MugglePreset(val nombre: String, val lat: Double, val lon: Double)

private val PRESETS = listOf(
    MugglePreset("Vitoria-Gasteiz", 42.846718, -2.671635),
    MugglePreset("Bilbao · Centro", 43.263012, -2.934985),
    MugglePreset("Puente de Bizkaia", 43.323162, -3.016967),
    MugglePreset("King's Cross · London", 51.53127, -0.126069)
)

/** Escribe la coordenada con seis decimales y punto, sea cual sea el idioma. */
private fun coord(value: Double): String = String.format(Locale.US, "%.6f", value)

/**
 * Atlas de geolocalización muggle: mapa cartográfico editorial en pergamino, lugares
 * destacados con estado activo claro y formulario agrupado de coordenadas WGS84.
 */
@SuppressLint("MissingPermission") // La suscripción comprueba ambos permisos antes de solicitar ubicación.
@Composable
fun GpsScreen(
    state: AppState,
    vm: AppViewModel,
    onOpenDetail: (String) -> Unit,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = false,
    active: Boolean = true,
    lockedSlug: String? = null
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val pickerCharacters = state.pickerCharacters.ifEmpty { state.characters }
    val selectedSlug = lockedSlug ?: state.selectedSlug ?: pickerCharacters.firstOrNull()?.slug
    val personaje = selectedSlug?.let(state::personaje)

    val restoredGps = remember(selectedSlug) {
        state.gpsDraft?.takeIf { it.slug == selectedSlug && it.userEdited }
    }
    var latText by remember { mutableStateOf(restoredGps?.latText ?: "42.846718") }
    var lonText by remember { mutableStateOf(restoredGps?.lonText ?: "-2.671635") }
    var placeName by remember { mutableStateOf(restoredGps?.placeName ?: "Vitoria-Gasteiz") }
    var followGps by remember { mutableStateOf(false) }
    var hasFix by remember { mutableStateOf(false) }
    val waitingForFix = active && followGps && !hasFix
    var feedback by remember { mutableStateOf<Feedback?>(null) }
    val saving = state.savingLocation
    var requestedCoordinates by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var lastGeocodeTapMs by remember { mutableStateOf(0L) }
    var validateForm by remember { mutableStateOf(false) }
    var loadedSlug by remember { mutableStateOf(if (restoredGps != null) selectedSlug else null) }
    var userEdited by remember { mutableStateOf(restoredGps != null) }
    val geocoding = requestedCoordinates != null
    val rangeError = stringResource(R.string.location_range_error)
    val nameError = stringResource(R.string.location_name_error)

    var locationGranted by remember {
        mutableStateOf(hasLocationPermission(context))
    }
    var permissionAsked by remember { mutableStateOf(false) }

    LaunchedEffect(active) {
        if (!active && followGps) followGps = false
    }

    DisposableEffect(lifecycle, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                locationGranted = hasLocationPermission(context)
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        locationGranted = hasLocationPermission(context)
        permissionAsked = true
        hasFix = false
        followGps = locationGranted
    }

    LaunchedEffect(selectedSlug, personaje?.ubicacion) {
        val slugChanged = selectedSlug != loadedSlug
        if (!slugChanged && userEdited) return@LaunchedEffect
        loadedSlug = selectedSlug
        if (slugChanged) {
            userEdited = false
            vm.saveGpsDraft(null)
            followGps = false
            requestedCoordinates = null
            validateForm = false
            feedback = null
        }
        val ubicacion = personaje?.ubicacion
        if (ubicacion != null) {
            latText = coord(ubicacion.latitud)
            lonText = coord(ubicacion.longitud)
            placeName = ubicacion.nombreLugar
        } else if (slugChanged) {
            val preset = PRESETS.first()
            latText = coord(preset.lat)
            lonText = coord(preset.lon)
            placeName = preset.nombre
        }
    }

    LaunchedEffect(selectedSlug, latText, lonText, placeName, userEdited) {
        if (userEdited) {
            vm.saveGpsDraft(
                GpsDraft(
                    slug = selectedSlug,
                    latText = latText,
                    lonText = lonText,
                    placeName = placeName,
                    userEdited = true
                )
            )
        }
    }

    val client = remember(context) { LocationServices.getFusedLocationProviderClient(context) }

    DisposableEffect(client, lifecycle, locationGranted, followGps, active) {
        var listening = false
        var latestFix = 0L

        /** Copia la ubicación recibida al formulario. */
        fun applyLocation(location: Location?) {
            if (!listening || location == null || location.elapsedRealtimeNanos < latestFix) return
            latestFix = location.elapsedRealtimeNanos
            hasFix = true
            latText = coord(location.latitude)
            lonText = coord(location.longitude)
        }

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) = applyLocation(result.lastLocation)
        }

        /** Deja de pedir la ubicación. */
        fun stop() {
            if (!listening) return
            listening = false
            client.removeLocationUpdates(callback)
        }

        /** Empieza a pedir la ubicación. */
        fun start() {
            val permitted = hasLocationPermission(context)
            locationGranted = permitted
            if (!active || !permitted || !followGps || listening) return
            listening = true
            val precise = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
            val priority = if (precise) Priority.PRIORITY_HIGH_ACCURACY else Priority.PRIORITY_BALANCED_POWER_ACCURACY
            /** Avisa de que no hay ubicación disponible. */
            fun unavailable() {
                if (!listening) return
                stop()
                followGps = false
                feedback = Feedback(false, context.getString(R.string.gps_unavailable))
            }
            try {
                val request = LocationRequest.Builder(priority, 2_500L)
                    .setMinUpdateDistanceMeters(5f)
                    .setMaxUpdateDelayMillis(5_000L)
                    .setDurationMillis(120_000L)
                    .build()
                client.requestLocationUpdates(request, callback, Looper.getMainLooper())
                    .addOnFailureListener { unavailable() }
                client.lastLocation.addOnSuccessListener(::applyLocation)
            } catch (_: SecurityException) {
                unavailable()
            }
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> start()
                Lifecycle.Event.ON_STOP -> stop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            stop()
        }
    }

    LaunchedEffect(waitingForFix) {
        if (waitingForFix) {
            delay(30_000)
            followGps = false
            feedback = Feedback(false, context.getString(R.string.gps_unavailable))
        }
    }

    LaunchedEffect(requestedCoordinates) {
        val (lat, lon) = requestedCoordinates ?: return@LaunchedEffect
        val name = LocationHelper.reverseGeocode(context, lat, lon)
        if (name == null) {
            feedback = Feedback(false, context.getString(R.string.geocoder_empty))
        } else {
            placeName = name
        }
        requestedCoordinates = null
    }

    val latValid = LocationHelper.parseCoordinate(latText)?.let { it in -90.0..90.0 } == true
    val lonValid = LocationHelper.parseCoordinate(lonText)?.let { it in -180.0..180.0 } == true
    val nameValid = placeName.trim().length in 3..100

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
        if (lockedSlug != null) {
            if (personaje != null) {
                CaptureSubject(personaje)
            } else if (state.detailLoading) {
                LoadingIndicator(stringResource(R.string.loading_profile))
            }
        } else {
            CharacterPicker(
                characters = pickerCharacters,
                onSearchQueryChange = vm::ensurePickerCharacters,
                loading = state.pickerLoading,
                selectedSlug = selectedSlug,
                onSelect = { slug ->
                    vm.selectCharacter(slug)
                    feedback = null
                },
                label = stringResource(R.string.select_character)
            )
        }

        ParchmentMapCard(
            placeName = placeName,
            latText = latText,
            lonText = lonText,
            locationGranted = locationGranted,
            followGps = followGps,
            reducedMotion = reducedMotion,
            waitingForFix = waitingForFix,
            onToggleFollowGps = {
                userEdited = true
                hasFix = false
                followGps = !followGps
            }
        )

        if (waitingForFix) LoadingIndicator(stringResource(R.string.gps_waiting))

        if (!locationGranted) {
            PermissionPanel(
                title = stringResource(R.string.permission_location_title),
                body = stringResource(R.string.permission_location_body),
                primaryLabel = stringResource(
                    if (permissionAsked) R.string.open_app_settings else R.string.grant_permission
                ),
                onPrimary = {
                    if (permissionAsked) {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null)
                                )
                            )
                        }
                    } else {
                        locationLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    }
                }
            )
        }

        // Lugares destacados (objetivos táctiles >= 48 dp y estado activo inconfundible)
        Column(
            modifier = Modifier.selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FieldLabel(
                text = stringResource(R.string.gps_presets),
                modifier = Modifier.semantics { heading() }
            )
            PRESETS.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { preset ->
                        val active = latText == coord(preset.lat) && lonText == coord(preset.lon)
                        val bg by animateColorAsState(
                            targetValue = if (active) AnuarioColors.VerdeFondo else AnuarioColors.TarjetaElevada,
                            animationSpec = if (reducedMotion) snap<Color>() else spring<Color>(),
                            label = "presetBg"
                        )
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(AnuarioRadius.sm))
                                .anuarioFocusBorder(RoundedCornerShape(AnuarioRadius.sm))
                                .selectable(
                                    selected = active,
                                    role = Role.RadioButton,
                                    onClick = {
                                        userEdited = true
                                        latText = coord(preset.lat)
                                        lonText = coord(preset.lon)
                                        placeName = preset.nombre
                                        requestedCoordinates = null
                                        followGps = false
                                        feedback = null
                                    }
                                ),
                            shape = RoundedCornerShape(AnuarioRadius.sm),
                            color = bg,
                            border = BorderStroke(
                                if (active) AnuarioStroke.accent else AnuarioStroke.hairline,
                                if (active) AnuarioColors.Verde else AnuarioColors.BordeTarjeta
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (active) Icons.Filled.Check else Icons.Filled.Place,
                                    contentDescription = null,
                                    tint = if (active) AnuarioColors.Verde else AnuarioColors.DoradoOscuro,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = preset.nombre,
                                    fontSize = 12.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (active) AnuarioColors.Verde else AnuarioColors.Tinta,
                                    maxLines = if (LocalDensity.current.fontScale >= 1.5f) Int.MAX_VALUE else 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Formulario agrupado de coordenadas y nombre del lugar
        SectionCard {
            Text(
                text = stringResource(R.string.gps_coords_section).uppercase(),
                style = AnuarioTextStyles.Eyebrow,
                modifier = Modifier.semantics { heading() }
            )

            val latField: @Composable (Modifier) -> Unit = { fieldMod ->
                Column(
                    modifier = fieldMod,
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    FieldLabel(stringResource(R.string.latitude_label))
                    AnuarioTextField(
                        value = latText,
                        onValueChange = {
                            userEdited = true
                            latText = it.filter { ch -> !ch.isISOControl() }.take(24)
                            followGps = false
                            requestedCoordinates = null
                        },
                        keyboardType = KeyboardType.Text,
                        tabularDigits = true,
                        isError = validateForm && !latValid,
                        errorDescription = rangeError,
                        contentDescriptionLabel = stringResource(R.string.latitude_label)
                    )
                }
            }
            val lonField: @Composable (Modifier) -> Unit = { fieldMod ->
                Column(
                    modifier = fieldMod,
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    FieldLabel(stringResource(R.string.longitude_label))
                    AnuarioTextField(
                        value = lonText,
                        onValueChange = {
                            userEdited = true
                            lonText = it.filter { ch -> !ch.isISOControl() }.take(24)
                            followGps = false
                            requestedCoordinates = null
                        },
                        keyboardType = KeyboardType.Text,
                        tabularDigits = true,
                        isError = validateForm && !lonValid,
                        errorDescription = rangeError,
                        contentDescriptionLabel = stringResource(R.string.longitude_label)
                    )
                }
            }
            if (LocalDensity.current.fontScale >= 1.5f) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    latField(Modifier.fillMaxWidth())
                    lonField(Modifier.fillMaxWidth())
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    latField(Modifier.weight(1f))
                    lonField(Modifier.weight(1f))
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                FieldLabel(
                    text = stringResource(R.string.place_name_label),
                    trailingText = "${placeName.trim().length} / 100"
                )
                AnuarioTextField(
                    value = placeName,
                    onValueChange = {
                        userEdited = true
                        placeName = it.filter { ch -> !ch.isISOControl() && ch.category != CharCategory.FORMAT }
                            .take(100)
                        requestedCoordinates = null
                    },
                    isError = validateForm && !nameValid,
                    errorDescription = nameError,
                    placeholder = stringResource(R.string.place_name_hint),
                    contentDescriptionLabel = stringResource(R.string.place_name_label)
                )
                Text(
                    text = stringResource(R.string.gps_rules),
                    fontSize = 12.sp,
                    color = AnuarioColors.TintaTerciaria
                )
            }
        }

        feedback?.let { FeedbackCard(it) }
        if (geocoding) LoadingIndicator(stringResource(R.string.finding_place))
        if (saving) LoadingIndicator(stringResource(R.string.saving_location))

        ActionButtonRow { buttonModifier ->
            SecondaryButton(
                text = stringResource(if (geocoding) R.string.suggesting_geocoder else R.string.suggest_geocoder),
                icon = Icons.Filled.Search,
                enabled = !geocoding && !saving && !waitingForFix,
                onClick = {
                    val now = System.nanoTime() / 1_000_000L
                    if (now - lastGeocodeTapMs < 1_500L) return@SecondaryButton
                    val lat = LocationHelper.parseCoordinate(latText)
                    val lon = LocationHelper.parseCoordinate(lonText)
                    if (lat == null || lon == null || !latValid || !lonValid) {
                        validateForm = true
                        feedback = Feedback(false, rangeError)
                    } else {
                        lastGeocodeTapMs = now
                        feedback = null
                        requestedCoordinates = lat to lon
                    }
                },
                modifier = buttonModifier
            )
            PrimaryButton(
                text = stringResource(R.string.save_location_btn),
                icon = Icons.Filled.Save,
                enabled = !saving && !geocoding && !waitingForFix && selectedSlug != null,
                onClick = {
                    validateForm = true
                    when (val result = LocationHelper.validate(latText, lonText, placeName)) {
                        LocationHelper.ValidationResult.InvalidRange -> feedback = Feedback(false, rangeError)
                        LocationHelper.ValidationResult.InvalidName -> feedback = Feedback(false, nameError)
                        is LocationHelper.ValidationResult.Valid -> {
                            val slug = selectedSlug ?: return@PrimaryButton
                            feedback = null
                            vm.saveLocation(slug, result.lat, result.lon, result.name) { outcome ->
                                feedback = outcome.toFeedback(context, context.getString(R.string.location_success))
                                if (outcome == OpOutcome.Ok) onOpenDetail(slug)
                            }
                        }
                    }
                },
                modifier = buttonModifier
            )
        }
    }
}

/** Indica si hay permiso de ubicación, precisa o aproximada. */
private fun hasLocationPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
