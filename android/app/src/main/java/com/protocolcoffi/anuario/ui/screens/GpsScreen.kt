package com.protocolcoffi.anuario.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.ui.AppState
import com.protocolcoffi.anuario.ui.AppViewModel
import com.protocolcoffi.anuario.ui.OpOutcome
import com.protocolcoffi.anuario.ui.components.AnuarioTextField
import com.protocolcoffi.anuario.ui.components.CharacterPicker
import com.protocolcoffi.anuario.ui.components.Feedback
import com.protocolcoffi.anuario.ui.components.FeedbackCard
import com.protocolcoffi.anuario.ui.components.FieldLabel
import com.protocolcoffi.anuario.ui.components.PermissionPanel
import com.protocolcoffi.anuario.ui.components.PrimaryButton
import com.protocolcoffi.anuario.ui.components.SecondaryButton
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private data class MugglePreset(val nombre: String, val lat: Double, val lon: Double)

private val PRESETS = listOf(
    MugglePreset("Vitoria-Gasteiz", 42.846718, -2.671635),
    MugglePreset("Bilbao · Centro", 43.263012, -2.934985),
    MugglePreset("Puente de Bizkaia", 43.323162, -3.016967),
    MugglePreset("King's Cross · London", 51.53127, -0.126069)
)

private fun coord(value: Double): String = String.format(Locale.US, "%.6f", value)

@Composable
fun GpsScreen(
    state: AppState,
    vm: AppViewModel,
    onOpenDetail: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val selectedSlug = state.selectedSlug ?: state.characters.firstOrNull()?.slug
    val personaje = state.characters.firstOrNull { it.slug == selectedSlug }

    var latText by remember { mutableStateOf("42.846718") }
    var lonText by remember { mutableStateOf("-2.671635") }
    var placeName by remember { mutableStateOf("Vitoria-Gasteiz") }
    var followGps by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<Feedback?>(null) }
    var saving by remember { mutableStateOf(false) }

    var locationGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        locationGranted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        followGps = locationGranted
    }

    LaunchedEffect(selectedSlug) {
        val ubicacion = personaje?.ubicacion
        if (ubicacion != null) {
            latText = coord(ubicacion.latitud)
            lonText = coord(ubicacion.longitud)
            placeName = ubicacion.nombreLugar
        }
        followGps = false
        feedback = null
    }

    val followState = rememberUpdatedState(followGps)
    val client = remember { LocationServices.getFusedLocationProviderClient(context) }

    DisposableEffect(locationGranted) {
        if (!locationGranted) {
            onDispose { }
        } else {
            val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2000L).build()
            val callback = object : LocationCallback() {
                override fun onLocationResult(result: LocationResult) {
                    val location = result.lastLocation ?: return
                    if (followState.value) {
                        latText = coord(location.latitude)
                        lonText = coord(location.longitude)
                    }
                }
            }
            runCatching {
                client.requestLocationUpdates(request, callback, Looper.getMainLooper())
            }
            onDispose { runCatching { client.removeLocationUpdates(callback) } }
        }
    }

    fun suggestion() {
        val lat = latText.replace(',', '.').toDoubleOrNull()
        val lon = lonText.replace(',', '.').toDoubleOrNull()
        if (lat == null || lon == null) {
            feedback = Feedback(false, context.getString(R.string.location_range_error))
            return
        }
        scope.launch {
            val name = withContext(Dispatchers.IO) { reverseGeocode(context, lat, lon) }
            if (name == null) {
                feedback = Feedback(false, context.getString(R.string.geocoder_empty))
            } else {
                placeName = name
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CharacterPicker(
            characters = state.characters,
            selectedSlug = selectedSlug,
            onSelect = { slug ->
                vm.selectCharacter(slug)
                feedback = null
            },
            label = stringResource(R.string.select_character)
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(152.dp)
                .background(AnuarioColors.TarjetaAlt, RoundedCornerShape(12.dp))
                .border(1.dp, AnuarioColors.Dorado.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
        ) {
            Canvas(Modifier.fillMaxSize().padding(1.dp)) {
                val color = Color(0x331B1B1B)
                val step = 26.dp.toPx()
                var x = step
                while (x < size.width) {
                    drawLine(color, Offset(x, 0f), Offset(x, size.height), 1f)
                    x += step
                }
                var y = step
                while (y < size.height) {
                    drawLine(color, Offset(0f, y), Offset(size.width, y), 1f)
                    y += step
                }
            }

            Text(
                text = stringResource(R.string.gps_source),
                fontSize = 10.sp,
                color = AnuarioColors.Tinta.copy(alpha = 0.75f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
            )
            Text(
                text = stringResource(R.string.gps_datum),
                fontSize = 10.sp,
                color = AnuarioColors.Tinta.copy(alpha = 0.75f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
            )

            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = AnuarioColors.Verde
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            Icons.Filled.Place,
                            contentDescription = null,
                            tint = AnuarioColors.Dorado,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = placeName.ifBlank { stringResource(R.string.gps_waiting) },
                            color = AnuarioColors.Pergamino,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
                Text(
                    text = "${latText.ifBlank { "—" }}  ·  ${lonText.ifBlank { "—" }}",
                    fontSize = 11.sp,
                    color = AnuarioColors.Tinta.copy(alpha = 0.8f)
                )
            }

            if (locationGranted) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (followGps) AnuarioColors.Verde else AnuarioColors.Tarjeta,
                        onClick = { followGps = !followGps }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Filled.MyLocation,
                                contentDescription = stringResource(R.string.gps_live, ""),
                                tint = if (followGps) AnuarioColors.Pergamino else AnuarioColors.Verde,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = if (followGps) stringResource(R.string.gps_live, "")
                                    .trim().trimEnd('·').trim()
                                else "GPS",
                                color = if (followGps) AnuarioColors.Pergamino else AnuarioColors.Verde,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
        }

        if (!locationGranted) {
            PermissionPanel(
                title = stringResource(R.string.permission_location_title),
                body = stringResource(R.string.permission_location_body),
                primaryLabel = stringResource(R.string.grant_permission),
                onPrimary = {
                    locationLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                    )
                }
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            PRESETS.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    row.forEach { preset ->
                        val active = latText == coord(preset.lat) && lonText == coord(preset.lon)
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(8.dp),
                            color = if (active) AnuarioColors.Tarjeta else AnuarioColors.Tarjeta,
                            border = androidx.compose.foundation.BorderStroke(
                                if (active) 2.dp else 1.dp,
                                if (active) AnuarioColors.Dorado
                                else AnuarioColors.Dorado.copy(alpha = 0.4f)
                            ),
                            onClick = {
                                latText = coord(preset.lat)
                                lonText = coord(preset.lon)
                                placeName = preset.nombre
                                followGps = false
                                feedback = null
                            }
                        ) {
                            Text(
                                text = preset.nombre,
                                fontSize = 11.sp,
                                color = AnuarioColors.Tinta,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 11.dp)
                            )
                        }
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                FieldLabel(stringResource(R.string.latitude_label))
                AnuarioTextField(
                    value = latText,
                    onValueChange = {
                        latText = it
                        followGps = false
                    },
                    keyboardType = KeyboardType.Decimal
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                FieldLabel(stringResource(R.string.longitude_label))
                AnuarioTextField(
                    value = lonText,
                    onValueChange = {
                        lonText = it
                        followGps = false
                    },
                    keyboardType = KeyboardType.Decimal
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            FieldLabel(stringResource(R.string.place_name_label))
            AnuarioTextField(
                value = placeName,
                onValueChange = { placeName = it },
                placeholder = stringResource(R.string.place_name_hint)
            )
            Text(
                text = stringResource(R.string.gps_rules),
                fontSize = 11.sp,
                color = AnuarioColors.Tinta.copy(alpha = 0.7f)
            )
        }

        feedback?.let { FeedbackCard(it) }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton(
                text = stringResource(R.string.suggest_geocoder),
                icon = Icons.Filled.Search,
                onClick = { suggestion() },
                modifier = Modifier.weight(1f)
            )
            PrimaryButton(
                text = stringResource(R.string.save_location_btn),
                icon = Icons.Filled.Save,
                enabled = !saving && selectedSlug != null,
                onClick = {
                    val lat = latText.replace(',', '.').toDoubleOrNull()
                    val lon = lonText.replace(',', '.').toDoubleOrNull()
                    val name = placeName.trim()
                    when {
                        lat == null || lon == null || lat < -90 || lat > 90 || lon < -180 || lon > 180 ->
                            feedback = Feedback(false, context.getString(R.string.location_range_error))
                        name.length !in 3..100 ->
                            feedback = Feedback(false, context.getString(R.string.location_name_error))
                        else -> {
                            val slug = selectedSlug ?: return@PrimaryButton
                            saving = true
                            feedback = null
                            vm.saveLocation(slug, lat, lon, name) { outcome ->
                                saving = false
                                feedback = when (outcome) {
                                    OpOutcome.Ok -> Feedback(
                                        ok = true,
                                        text = context.getString(R.string.location_success)
                                    )
                                    is OpOutcome.Failure -> Feedback(
                                        ok = false,
                                        text = outcome.serverMessage ?: outcome.code,
                                        code = "${outcome.httpStatus} ${outcome.code}" +
                                            (outcome.requestId?.let { " · $it" } ?: "")
                                    )
                                }
                                if (outcome == OpOutcome.Ok) onOpenDetail(slug)
                            }
                        }
                    }
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Suppress("DEPRECATION")
private fun reverseGeocode(context: Context, lat: Double, lon: Double): String? {
    return runCatching {
        val geocoder = Geocoder(context, Locale.getDefault())
        val results = geocoder.getFromLocation(lat, lon, 1)
        val address = results?.firstOrNull()
        address?.let {
            listOfNotNull(it.locality ?: it.subAdminArea, it.countryName)
                .joinToString(", ")
                .ifBlank { it.getAddressLine(0) }
        }
    }.getOrNull()
}
