package com.protocolcoffi.anuario.media

import java.util.concurrent.atomic.AtomicBoolean
import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.Locale
import kotlin.coroutines.resume

/** Utilidades de parseo, validación y geocodificación inversa de coordenadas WGS84. */
object LocationHelper {
    private const val GEOCODE_TIMEOUT_MS = 6000L
    private val decimal = Regex("[+-]?(?:[0-9]+(?:[.,][0-9]*)?|[.,][0-9]+)")

    /** Parsea una coordenada decimal admitiendo punto o coma como separador. */
    fun parseCoordinate(raw: String): Double? {
        val value = raw.trim()
        if (!decimal.matches(value)) return null
        return value.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    /** Resultado de validar latitud, longitud y nombre de lugar muggle. */
    sealed interface ValidationResult {
        /** Ubicación válida. */
        data class Valid(val lat: Double, val lon: Double, val name: String) : ValidationResult
        /** Coordenadas fuera de rango. */
        data object InvalidRange : ValidationResult
        /** Falta el nombre del lugar. */
        data object InvalidName : ValidationResult
    }

    /** Valida el rango geográfico (`[-90, 90]`, `[-180, 180]`) y la longitud del nombre (3..100). */
    fun validate(latRaw: String, lonRaw: String, nameRaw: String): ValidationResult {
        val lat = parseCoordinate(latRaw)
        val lon = parseCoordinate(lonRaw)
        if (lat == null || lon == null || lat !in -90.0..90.0 || lon !in -180.0..180.0) {
            return ValidationResult.InvalidRange
        }
        val name = nameRaw.trim()
        if (name.length !in 3..100) return ValidationResult.InvalidName
        return ValidationResult.Valid(lat, lon, name)
    }

    /** Sugiere un nombre legible para las coordenadas usando [Geocoder] con tiempo límite. */
    suspend fun reverseGeocode(context: Context, lat: Double, lon: Double): String? {
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0 || !Geocoder.isPresent()) return null
        val geocoder = Geocoder(context, Locale.getDefault())
        val address = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                withTimeoutOrNull(GEOCODE_TIMEOUT_MS) {
                    suspendCancellableCoroutine { continuation ->
                        val delivered = AtomicBoolean()
                        /** Entrega el resultado una sola vez. */
                        fun deliver(address: Address?) {
                            if (continuation.isActive && delivered.compareAndSet(false, true)) {
                                continuation.resume(address)
                            }
                        }
                        geocoder.getFromLocation(lat, lon, 1, object : Geocoder.GeocodeListener {
                            override fun onGeocode(addresses: MutableList<Address>) {
                                deliver(addresses.firstOrNull())
                            }

                            override fun onError(errorMessage: String?) {
                                deliver(null)
                            }
                        })
                    }
                }
            } else {
                withContext(Dispatchers.IO) {
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocation(lat, lon, 1)?.firstOrNull()
                }
            }
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: SecurityException) {
            null
        }
        return address?.let {
            listOfNotNull(it.locality ?: it.subAdminArea, it.countryName)
                .filter(String::isNotBlank)
                .distinct()
                .joinToString(", ")
                .ifBlank { it.getAddressLine(0).orEmpty() }
                .takeIf(String::isNotBlank)
        }
    }
}
