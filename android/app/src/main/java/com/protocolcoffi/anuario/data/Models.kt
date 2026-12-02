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

/** Ficha operativa servida por GET /api/v1/characters y /characters/{slug}. */
data class Personaje(
    val slug: String,
    val nombre: String,
    val nombreOriginal: String?,
    val casa: String?,
    val rol: String?,
    val descripcion: String?,
    val vivo: Boolean?,
    val alias: List<String>,
    val varita: Varita?,
    val ubicacion: Ubicacion?,
    val retratoRef: String?,
    val retratoOrigen: String?,
    val retratoSha256: String?,
    val videoRef: String?,
    val videoDuracionS: Int?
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

data class Health(
    val estado: String,
    val capas: List<String>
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
    val code: String,
    val httpStatus: Int,
    val requestId: String?,
    override val message: String
) : Exception(message)

internal fun JSONObject.text(name: String): String? {
    if (!has(name) || isNull(name)) return null
    val raw = optString(name).trim()
    return raw.ifEmpty { null }
}

internal fun JSONObject.number(name: String): Double? {
    if (!has(name) || isNull(name)) return null
    if (opt(name) is Number) return optDouble(name)
    return optString(name).trim().toDoubleOrNull()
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
    val madera = json.text("varita_madera") ?: return null
    return Varita(
        madera = madera,
        nucleo = json.text("varita_nucleo"),
        longitudCm = json.number("varita_longitud_cm")
    )
}

private fun parseUbicacion(json: JSONObject): Ubicacion? {
    val nested = json.optJSONObject("ubicacion_favorita")
        ?: json.optJSONObject("ubicacion")
        ?: json.optJSONObject("location")
    if (nested != null) {
        val lat = nested.number("latitud") ?: nested.number("lat") ?: return null
        val lon = nested.number("longitud") ?: nested.number("lon") ?: return null
        val nombre = nested.text("nombre_lugar") ?: nested.text("nombre") ?: return null
        return Ubicacion(lat, lon, nombre)
    }
    val lat = json.number("latitud") ?: return null
    val lon = json.number("longitud") ?: return null
    val nombre = json.text("nombre_lugar") ?: return null
    return Ubicacion(lat, lon, nombre)
}

internal fun parsePersonaje(json: JSONObject): Personaje {
    val alias = mutableListOf<String>()
    json.firstArray("alias", "alias_names")?.let { array ->
        for (i in 0 until array.length()) {
            val value = array.optString(i).trim()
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
        casa = casa,
        rol = json.text("rol") ?: json.text("role"),
        descripcion = json.text("descripcion") ?: json.text("description"),
        vivo = json.bool("vivo"),
        alias = alias,
        varita = parseVarita(json),
        ubicacion = parseUbicacion(json),
        retratoRef = json.text("retrato_ref"),
        retratoOrigen = json.text("retrato_origen"),
        retratoSha256 = json.text("retrato_sha256"),
        videoRef = json.text("video_ref"),
        videoDuracionS = (json.number("video_duracion_s") ?: json.number("duracion_s"))?.toInt()
    )
}

internal fun parseCharacterPage(body: JSONObject): CharacterPage {
    val array = body.optJSONArray("items")
        ?: body.optJSONArray("data")
        ?: JSONArray()
    val items = mutableListOf<Personaje>()
    for (i in 0 until array.length()) {
        array.optJSONObject(i)?.let { items += parsePersonaje(it) }
    }
    return CharacterPage(
        items = items,
        page = body.optInt("page", 1).coerceAtLeast(1),
        size = body.optInt("size", items.size.coerceAtLeast(1)),
        total = body.optInt("total", items.size)
    )
}

internal fun parsePersonajeDetalle(body: JSONObject): Personaje {
    val wrapped = body.optJSONObject("item") ?: body.optJSONObject("data") ?: body
    return parsePersonaje(wrapped)
}

internal fun parseHealth(body: JSONObject): Health {
    val estado = body.text("estado") ?: body.text("status") ?: "desconocido"
    val layers = mutableListOf<String>()
    val capas = body.opt("capas")
    when (capas) {
        is JSONObject -> capas.keys().forEach { key ->
            val value = capas.opt(key)
            layers += if (value is Boolean) "$key: ${if (value) "ok" else "error"}" else "$key: $value"
        }
        is JSONArray -> for (i in 0 until capas.length()) layers += capas.optString(i)
        is String -> if (capas.isNotBlank()) layers += capas
    }
    return Health(estado, layers)
}
