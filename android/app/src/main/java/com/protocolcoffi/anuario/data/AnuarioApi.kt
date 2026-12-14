package com.protocolcoffi.anuario.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit

/**
 * Cliente HTTP único del anuario.
 *
 * Ninguna pantalla conoce PostgreSQL ni BaseX: todo pasa por `/api/v1` con
 * `Authorization: Bearer` (contrato §2, §3). Coil reutiliza el mismo [OkHttpClient] para
 * descargar retratos y vídeos con la cabecera ya puesta.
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

/**
 * Endpoints de `/api/v1` y traducción de errores al contrato.
 *
 * Todas las funciones son `suspend` y ejecutan la llamada en [Dispatchers.IO]. El vídeo se
 * envía con la **subida reanudable de 5 MB por trozo** que define el contrato (§4.7):
 * `POST /uploads` abre la sesión, cada `PUT /uploads/{id}?offset=` añade un trozo y
 * `PUT /characters/{slug}/video` publica la sesión ya completa.
 */
class AnuarioApi {

    suspend fun listCharacters(
        baseUrl: String,
        query: String,
        house: String?,
        page: Int = 1,
        size: Int = DEFAULT_PAGE_SIZE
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

    suspend fun getCharacter(baseUrl: String, slug: String): Personaje =
        withContext(Dispatchers.IO) {
            val body = execute(
                Request.Builder().url(buildUrl(baseUrl, "/characters/$slug")).get().build()
            )
            try {
                parsePersonaje(body)
            } catch (e: JSONException) {
                throw ApiException("INTERNAL_ERROR", 200, null, e.message ?: "JSON inesperado")
            }
        }

    /**
     * `PUT /characters/{slug}/portrait` con el binario y el origen `camara`/`galeria`.
     *
     * @param origen valor del enum del contrato (§6.1); `null` deja que el backend use su
     *   valor por defecto.
     */
    suspend fun uploadPortrait(
        baseUrl: String,
        slug: String,
        file: File,
        mime: String,
        origen: String? = null
    ): PortraitUpload = withContext(Dispatchers.IO) {
        val url = buildUrl(baseUrl, "/characters/$slug/portrait") {
            if (origen == ORIGEN_CAMARA || origen == ORIGEN_GALERIA) {
                addQueryParameter("origen", origen)
            }
        }
        val request = Request.Builder()
            .url(url)
            .put(file.asRequestBody(mime.toMediaTypeOrNull()))
            .build()
        val body = execute(request)
        PortraitUpload(
            sha256 = body.text("sha256"),
            ancho = body.number("ancho")?.toInt(),
            alto = body.number("alto")?.toInt()
        )
    }

    /**
     * Sube un MP4 con la sesión reanudable del contrato.
     *
     * @param onProgress fracción `0..1` de bytes confirmados por el servidor.
     */
    suspend fun uploadVideo(
        baseUrl: String,
        slug: String,
        file: File,
        onProgress: (Float) -> Unit = {}
    ): VideoUpload = withContext(Dispatchers.IO) {
        val total = file.length().coerceAtLeast(1L)
        val session = openUpload(baseUrl, slug, total)
        try {
            var offset = 0L
            RandomAccessFile(file, "r").use { raf ->
                while (offset < total) {
                    if (!currentCoroutineContext().isActive) {
                        throw ApiException(
                            "UPLOAD_CANCELLED", 0, null, "Subida cancelada por el usuario"
                        )
                    }
                    val length = minOf(session.chunkSize.toLong(), total - offset).toInt()
                    val buffer = ByteArray(length)
                    raf.seek(offset)
                    raf.readFully(buffer)
                    putChunk(baseUrl, session.subidaId, offset, buffer)
                    offset += length
                    onProgress(offset.toFloat() / total.toFloat())
                }
            }
            val body = execute(
                Request.Builder()
                    .url(buildUrl(baseUrl, "/characters/$slug/video"))
                    .put(
                        JSONObject()
                            .put("subida_id", session.subidaId)
                            .toString()
                            .toRequestBody(JSON_MEDIA_TYPE)
                    )
                    .build()
            )
            VideoUpload(
                duracionS = body.number("duracion_s")?.toInt(),
                sha256 = body.text("sha256")
            )
        } catch (e: Throwable) {
            runCatching { discardUpload(baseUrl, session.subidaId) }
            throw if (e is ApiException) e else networkError(e)
        }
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

    /** `GET /health` vive en la raíz del backend, fuera de `/api/v1`, y no pide token. */
    suspend fun health(baseUrl: String): Health = withContext(Dispatchers.IO) {
        val body = execute(
            Request.Builder().url(SettingsStore.healthUrl(baseUrl)).get().build(),
            requireAuth = false
        )
        parseHealth(body)
    }

    // --- Subida reanudable (§4.7) -----------------------------------------------------

    private fun openUpload(baseUrl: String, slug: String, bytesTotal: Long): UploadSession {
        val json = JSONObject()
            .put("slug", slug)
            .put("tipo", MediaUrls.VIDEO)
            .put("bytes_total", bytesTotal)
        val body = execute(
            Request.Builder()
                .url(buildUrl(baseUrl, "/uploads"))
                .post(json.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
        )
        val id = body.text("subida_id")
            ?: throw ApiException("INTERNAL_ERROR", 201, null, "Sin subida_id en la sesión")
        return UploadSession(
            subidaId = id,
            chunkSize = body.number("chunk_size")?.toInt() ?: DEFAULT_CHUNK_BYTES
        )
    }

    private fun putChunk(baseUrl: String, subidaId: String, offset: Long, bytes: ByteArray) {
        val url = buildUrl(baseUrl, "/uploads/$subidaId") {
            addQueryParameter("offset", offset.toString())
        }
        execute(
            Request.Builder()
                .url(url)
                .put(bytes.toRequestBody(OCTET_MEDIA_TYPE))
                .build()
        )
    }

    private fun discardUpload(baseUrl: String, subidaId: String) {
        execute(
            Request.Builder().url(buildUrl(baseUrl, "/uploads/$subidaId")).delete().build()
        )
    }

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
            throw networkError(e)
        }

        response.use { res ->
            val raw = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                val error = runCatching { JSONObject(raw) }.getOrNull()
                throw ApiException(
                    code = error?.text("code")
                        ?: if (res.code == 401 && requireAuth) "UNAUTHORIZED" else "INTERNAL_ERROR",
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

    private fun networkError(e: Throwable) = ApiException(
        code = "NETWORK_UNAVAILABLE",
        httpStatus = 0,
        requestId = null,
        message = e.message ?: "Sin conexión"
    )

    private data class UploadSession(val subidaId: String, val chunkSize: Int)

    companion object {
        const val ORIGEN_CAMARA = "camara"
        const val ORIGEN_GALERIA = "galeria"

        private const val DEFAULT_PAGE_SIZE = 25
        private const val DEFAULT_CHUNK_BYTES = 5 * 1024 * 1024
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaTypeOrNull()
        private val OCTET_MEDIA_TYPE = "application/octet-stream".toMediaTypeOrNull()
    }
}
