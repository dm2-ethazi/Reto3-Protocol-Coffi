package com.protocolcoffi.anuario.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Cliente HTTP único del anuario. Ningún cliente conoce PostgreSQL ni BaseX:
 * todo pasa por /api/v1 con Authorization: Bearer (contrato §2, §3).
 */
object ApiHttp {
    @Volatile
    var token: String = ""

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val builder = chain.request().newBuilder()
                val value = token.trim()
                if (value.isNotEmpty()) builder.header("Authorization", "Bearer $value")
                chain.proceed(builder.build())
            }
            .build()
    }
}

class AnuarioApi {

    suspend fun listCharacters(
        baseUrl: String,
        query: String,
        house: String?,
        page: Int = 1,
        size: Int = 25
    ): CharacterPage = withContext(Dispatchers.IO) {
        val url = buildUrl(baseUrl, "/characters") {
            if (query.isNotBlank()) addQueryParameter("q", query.trim())
            if (!house.isNullOrBlank()) addQueryParameter("house", house)
            addQueryParameter("page", page.toString())
            addQueryParameter("size", size.toString())
        }
        val body = execute(Request.Builder().url(url).get().build())
        try {
            parseCharacterPage(body)
        } catch (e: JSONException) {
            throw ApiException("INTERNAL_ERROR", 200, null, e.message ?: "JSON inesperado")
        }
    }

    suspend fun getCharacter(baseUrl: String, slug: String): Personaje = withContext(Dispatchers.IO) {
        val body = execute(Request.Builder().url(buildUrl(baseUrl, "/characters/$slug")).get().build())
        try {
            parsePersonajeDetalle(body)
        } catch (e: JSONException) {
            throw ApiException("INTERNAL_ERROR", 200, null, e.message ?: "JSON inesperado")
        }
    }

    suspend fun uploadPortrait(
        baseUrl: String,
        slug: String,
        bytes: ByteArray,
        mime: String
    ): PortraitUpload = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(buildUrl(baseUrl, "/characters/$slug/portrait"))
            .put(bytes.toRequestBody(mime.toMediaTypeOrNull()))
            .build()
        val body = execute(request)
        PortraitUpload(
            sha256 = body.text("sha256"),
            ancho = (body.number("ancho") ?: body.number("width"))?.toInt(),
            alto = (body.number("alto") ?: body.number("height"))?.toInt()
        )
    }

    suspend fun uploadVideo(
        baseUrl: String,
        slug: String,
        bytes: ByteArray
    ): VideoUpload = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(buildUrl(baseUrl, "/characters/$slug/video"))
            .put(bytes.toRequestBody("video/mp4".toMediaTypeOrNull()))
            .build()
        val body = execute(request)
        VideoUpload(
            duracionS = (body.number("duracion_s") ?: body.number("duracion"))?.toInt(),
            sha256 = body.text("sha256")
        )
    }

    suspend fun putLocation(
        baseUrl: String,
        slug: String,
        latitud: Double,
        longitud: Double,
        nombreLugar: String
    ): Ubicacion = withContext(Dispatchers.IO) {
        val json = JSONObject()
            .put("latitud", latitud)
            .put("longitud", longitud)
            .put("nombre_lugar", nombreLugar)
        val request = Request.Builder()
            .url(buildUrl(baseUrl, "/characters/$slug/location"))
            .put(json.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val body = execute(request)
        val ubicacion = body.optJSONObject("ubicacion")
        Ubicacion(
            latitud = ubicacion?.number("latitud") ?: latitud,
            longitud = ubicacion?.number("longitud") ?: longitud,
            nombreLugar = ubicacion?.text("nombre_lugar") ?: nombreLugar
        )
    }

    suspend fun health(baseUrl: String): Health = withContext(Dispatchers.IO) {
        val body = execute(
            Request.Builder().url(SettingsStore.healthUrl(baseUrl)).get().build(),
            requireAuth = false
        )
        parseHealth(body)
    }

    fun mediaUrl(baseUrl: String, slug: String, tipo: String): String =
        buildUrl(baseUrl, "/characters/$slug/media/$tipo")

    private fun buildUrl(
        baseUrl: String,
        path: String,
        block: okhttp3.HttpUrl.Builder.() -> Unit = {}
    ): String {
        val base = SettingsStore.normalizeBaseUrl(baseUrl)
        val url = (base + path).toHttpUrlOrNull()
            ?: throw ApiException("VALIDATION_ERROR", 0, null, "URL base inválida: $base")
        return url.newBuilder().apply(block).build().toString()
    }

    private fun execute(request: Request, requireAuth: Boolean = true): JSONObject {
        val response = try {
            ApiHttp.client.newCall(request).execute()
        } catch (e: IOException) {
            throw ApiException(
                code = "NETWORK_UNAVAILABLE",
                httpStatus = 0,
                requestId = null,
                message = e.message ?: "Sin conexión"
            )
        }

        response.use { res ->
            val raw = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                val error = runCatching { JSONObject(raw) }.getOrNull()
                throw ApiException(
                    code = error?.text("code") ?: if (res.code == 401) "UNAUTHORIZED" else "INTERNAL_ERROR",
                    httpStatus = res.code,
                    requestId = error?.text("request_id"),
                    message = error?.text("message") ?: res.message
                )
            }
            if (raw.isBlank()) return JSONObject()
            return try {
                JSONObject(raw)
            } catch (e: JSONException) {
                throw ApiException("INTERNAL_ERROR", res.code, null, "Respuesta no es JSON")
            }
        }
    }

    @Suppress("unused")
    private fun JSONArray.toList(): List<String> = (0 until length()).map { optString(it) }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaTypeOrNull()
    }
}
