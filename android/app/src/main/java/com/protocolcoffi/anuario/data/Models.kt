package com.protocolcoffi.anuario.data

import org.json.JSONArray
import org.json.JSONObject

/** Varita del personaje: tipo compuesto TIPO_VARITA de PostgreSQL. */
data class Varita(
    val madera: String?,
    val nucleo: String?,
    val longitudCm: Double?
) {
    fun resumen(): String = listOfNotNull(
        madera,
        nucleo,
        longitudCm?.let { "$it cm" }
    ).joinToString(" · ").ifEmpty { "—" }
}

/** Ubicación muggle: tipo compuesto TIPO_UBICACION (latitud, longitud, nombre_lugar). */
data class Ubicacion(
    val latitud: Double,
    val longitud: Double,
    val nombreLugar: String
)

/**
 * Ficha operativa servida por GET /api/v1/characters y /characters/{slug}.
 *
 * Reproduce el schema `Personaje` del contrato. `retratoSha256` no viene en la ficha: se
 * rellena en memoria con la respuesta de `PUT /portrait` para invalidar la caché de Coil.
 */
data class Personaje(
    val slug: String,
    val nombre: String,
    val nombreOriginal: String?,
    val especie: String?,
    val genero: String?,
    val casa: String?,
    val rol: String?,
    val descripcion: String?,
    val patronus: String?,
    val vivo: Boolean?,
    val alias: List<String>,
    val varita: Varita?,
    val ubicacion: Ubicacion?,
    val retratoRef: String?,
    val retratoOrigen: String?,
    val retratoSha256: String?,
    val videoRef: String?,
    val videoDuracionS: Int?,
    val actualizadoEn: String?
) {
    val tieneRetrato: Boolean get() = retratoRef != null || retratoSha256 != null
    val tieneVideo: Boolean get() = videoRef != null || (videoDuracionS ?: 0) > 0
}

data class CharacterPage(
    val items: List<Personaje>,
    val page: Int,
    val size: Int,
    val total: Int
)

/** Una capa de persistencia del backend (`json`, `csv`, `xml`, `binary`, `relational`). */
data class CapaEstado(
    val nombre: String,
    val estado: String,
    val detalle: String?
)

/** Respuesta de `GET /health`: estado global, versión y estado de cada capa. */
data class Health(
    val estado: String,
    val version: String?,
    val capas: List<CapaEstado>
)

data class PortraitUpload(
    val sha256: String?,
    val ancho: Int?,
    val alto: Int?
)

data class VideoUpload(
    val duracionS: Int?,
    val sha256: String?
)

/** Error de la API tal como lo define el contrato: {code, message, request_id}. */
class ApiException(
    code: String,
    val httpStatus: Int,
    requestId: String?,
    message: String,
    val retryAfterSeconds: Int? = null
) : Exception(sanitizeErrorMessage(message)) {
    val code = sanitizeErrorMessage(code)
    val requestId = requestId?.let { sanitizeErrorMessage(it) }
    override val message: String get() = super.message.orEmpty()
}

private const val MAX_ALIAS_ITEMS = 50
private const val MAX_PAGE_ITEMS = 200

internal fun JSONObject.text(name: String): String? {
    if (!has(name) || isNull(name)) return null
    val raw = optString(name).trim()
    return raw.ifEmpty { null }
}

internal fun JSONObject.number(name: String): Double? {
    if (!has(name) || isNull(name)) return null
    return optString(name).trim().toDoubleOrNull()?.takeIf { it.isFinite() }
}

internal fun JSONObject.bool(name: String): Boolean? {
    if (!has(name) || isNull(name)) return null
    return when (val value = opt(name)) {
        is Boolean -> value
        is String -> when (value.trim().lowercase()) {
            "true", "1", "si", "sí", "yes" -> true
            "false", "0", "no" -> false
            else -> null
        }
        else -> null
    }
}

private fun JSONObject.firstArray(vararg names: String): JSONArray? =
    names.firstNotNullOfOrNull { if (optJSONArray(it) != null) optJSONArray(it) else null }

/** Acepta tanto un objeto anidado como claves planas para no atar el cliente a una sola forma. */
private fun parseVarita(json: JSONObject): Varita? {
    val nested = json.optJSONObject("varita") ?: json.optJSONObject("wand")
    if (nested != null) {
        val madera = nested.text("madera") ?: nested.text("wood")
        val nucleo = nested.text("nucleo") ?: nested.text("núcleo") ?: nested.text("core")
        val longitud = nested.number("longitud_cm") ?: nested.number("longitud") ?: nested.number("length")
        return if (madera == null && nucleo == null && longitud == null) null
        else Varita(madera, nucleo, longitud)
    }
    val madera = json.text("varita_madera")
    val nucleo = json.text("varita_nucleo")
    val longitud = json.number("varita_longitud_cm")
    return if (madera == null && nucleo == null && longitud == null) null
    else Varita(madera, nucleo, longitud)
}

private fun parseUbicacion(json: JSONObject): Ubicacion? {
    val nested = json.optJSONObject("ubicacion_favorita")
        ?: json.optJSONObject("ubicacion")
        ?: json.optJSONObject("location")
    val lat: Double
    val lon: Double
    val nombre: String
    if (nested != null) {
        lat = nested.number("latitud") ?: nested.number("lat") ?: return null
        lon = nested.number("longitud") ?: nested.number("lon") ?: return null
        nombre = nested.text("nombre_lugar") ?: nested.text("nombre") ?: return null
    } else {
        lat = json.number("latitud") ?: return null
        lon = json.number("longitud") ?: return null
        nombre = json.text("nombre_lugar") ?: return null
    }
    if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
    return Ubicacion(lat, lon, nombre)
}

internal fun parsePersonaje(json: JSONObject): Personaje {
    val alias = mutableListOf<String>()
    json.firstArray("alias", "alias_names")?.let { array ->
        val limit = minOf(array.length(), MAX_ALIAS_ITEMS)
        for (i in 0 until limit) {
            val value = (array.opt(i) as? String)?.trim().orEmpty()
            if (value.isNotEmpty() && !alias.contains(value)) alias += value
        }
    }
    val casaRaw = json.text("casa") ?: json.text("house")
    val casa = casaRaw?.let { raw ->
        raw.lowercase().replaceFirstChar { it.uppercase() }
    }

    return Personaje(
        slug = json.text("slug") ?: json.text("id") ?: "",
        nombre = json.text("nombre") ?: json.text("name") ?: "",
        nombreOriginal = json.text("nombre_original"),
        especie = json.text("especie"),
        genero = json.text("genero"),
        casa = casa,
        rol = json.text("rol") ?: json.text("role"),
        descripcion = json.text("descripcion") ?: json.text("description"),
        patronus = json.text("patronus"),
        vivo = json.bool("vivo"),
        alias = alias,
        varita = parseVarita(json),
        ubicacion = parseUbicacion(json),
        retratoRef = json.text("retrato_ref"),
        retratoOrigen = json.text("retrato_origen"),
        retratoSha256 = json.text("retrato_sha256"),
        videoRef = json.text("video_ref"),
        videoDuracionS = json.number("video_duracion_s")?.toInt()?.takeIf { it >= 0 },
        actualizadoEn = json.text("actualizado_en")
    )
}

internal fun parseCharacterPage(body: JSONObject, maxItems: Int = 100): CharacterPage {
    val array = body.optJSONArray("items")
        ?: body.optJSONArray("data")
        ?: JSONArray()
    val items = mutableListOf<Personaje>()
    val limit = minOf(array.length(), MAX_PAGE_ITEMS)
    for (i in 0 until limit) {
        val personaje = array.optJSONObject(i)?.let(::parsePersonaje) ?: continue
        if (personaje.slug.isNotBlank() && AnuarioApi.isValidPathSegment(personaje.slug)) {
            items += personaje
        }
    }
    return CharacterPage(
        items = items.distinctBy { it.slug },
        page = body.optInt("page", 1).coerceAtLeast(1),
        size = body.optInt("size", maxItems).coerceIn(1, maxItems),
        total = body.optInt("total", items.size).coerceAtLeast(0)
    )
}

/**
 * Parsea `GET /health`.
 *
 * `capas` es un objeto `{nombre: {estado, detalle}}` en el contrato; se acepta también el
 * formato plano antiguo para no romper contra backends sin actualizar.
 */
internal fun parseHealth(body: JSONObject): Health {
    val estado = body.text("estado") ?: body.text("status") ?: "desconocido"
    val version = body.text("version")
    val layers = mutableListOf<CapaEstado>()
    when (val capas = body.opt("capas")) {
        is JSONObject -> capas.keys().forEach { key ->
            when (val value = capas.opt(key)) {
                is JSONObject -> layers += CapaEstado(
                    nombre = key,
                    estado = value.text("estado") ?: "desconocido",
                    detalle = value.text("detalle")
                )
                is Boolean -> layers += CapaEstado(key, if (value) "ok" else "down", null)
                null, JSONObject.NULL -> Unit
                else -> layers += CapaEstado(key, value.toString(), null)
            }
        }
        is JSONArray -> for (i in 0 until capas.length()) {
            layers += CapaEstado(capas.optString(i), "ok", null)
        }
        is String -> if (capas.isNotBlank()) layers += CapaEstado(capas, "ok", null)
    }
    return Health(estado, version, layers)
}
