package com.protocolcoffi.anuario.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private object ExplicitAuthorization

internal fun sanitizeErrorMessage(message: String, token: String = ApiHttp.token): String {
    val secret = token.trim()
    return if (secret.isEmpty()) message else message.replace(secret, "[redactado]")
}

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
                if (chain.request().tag(ExplicitAuthorization::class.java) == null && value.isNotEmpty()) {
                    try {
                        builder.header("Authorization", "Bearer $value")
                    } catch (_: IllegalArgumentException) {
                        throw IOException("Token no válido")
                    }
                }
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
class AnuarioApi(private val client: OkHttpClient = ApiHttp.client) {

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
        } catch (_: JSONException) {
            throw ApiException("INTERNAL_ERROR", 200, null, "JSON inesperado")
        }
    }

    suspend fun getCharacter(baseUrl: String, slug: String): Personaje =
        withContext(Dispatchers.IO) {
            val body = execute(
                Request.Builder().url(buildUrl(baseUrl, "/characters/$slug")).get().build()
            )
            try {
                parsePersonaje(body)
            } catch (_: JSONException) {
                throw ApiException("INTERNAL_ERROR", 200, null, "JSON inesperado")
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
        val total = file.length()
        if (!file.isFile || total <= 0) {
            throw ApiException("VALIDATION_ERROR", 0, null, "Vídeo ilegible")
        }
        val token = ApiHttp.token.trim()
        currentCoroutineContext().ensureActive()
        // Completar el POST permite conocer el ID y borrarlo si se cancela durante la apertura.
        val session = withContext(NonCancellable) {
            openUpload(baseUrl, slug, total, token)
        }
        try {
            currentCoroutineContext().ensureActive()
            var offset = 0L
            RandomAccessFile(file, "r").use { raf ->
                while (offset < total) {
                    currentCoroutineContext().ensureActive()
                    val length = minOf(session.chunkSize.toLong(), total - offset).toInt()
                    val buffer = ByteArray(length)
                    raf.seek(offset)
                    raf.readFully(buffer)
                    putChunk(baseUrl, session.subidaId, offset, buffer, token)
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
                    .build(),
                token = token
            )
            VideoUpload(
                duracionS = body.number("duracion_s")?.toInt(),
                sha256 = body.text("sha256")
            )
        } catch (e: Exception) {
            withContext(NonCancellable) {
                runCatching { discardUpload(baseUrl, session.subidaId, token) }
            }
            throw when (e) {
                is CancellationException, is ApiException -> e
                else -> networkError()
            }
        }
    }

    suspend fun putLocation(
        baseUrl: String,
        slug: String,
        latitud: Double,
        longitud: Double,
        nombreLugar: String
    ): Ubicacion = withContext(Dispatchers.IO) {
        val name = nombreLugar.trim()
        if (latitud !in -90.0..90.0 || longitud !in -180.0..180.0 || name.length !in 3..100) {
            throw ApiException("VALIDATION_ERROR", 0, null, "Ubicación no válida")
        }
        val json = JSONObject()
            .put("latitud", latitud)
            .put("longitud", longitud)
            .put("nombre_lugar", name)
        val request = Request.Builder()
            .url(buildUrl(baseUrl, "/characters/$slug/location"))
            .put(json.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val body = execute(request)
        val ubicacion = body.optJSONObject("ubicacion")
        Ubicacion(
            latitud = ubicacion?.number("latitud") ?: latitud,
            longitud = ubicacion?.number("longitud") ?: longitud,
            nombreLugar = ubicacion?.text("nombre_lugar") ?: name
        )
    }

    /** `GET /health` vive en la raíz del backend, fuera de `/api/v1`, y no pide token. */
    suspend fun health(baseUrl: String): Health = withContext(Dispatchers.IO) {
        requireValidBaseUrl(baseUrl)
        val body = execute(
            Request.Builder().url(SettingsStore.healthUrl(baseUrl)).get().build(),
            requireAuth = false
        )
        parseHealth(body)
    }

    // --- Subida reanudable (§4.7) -----------------------------------------------------

    private suspend fun openUpload(baseUrl: String, slug: String, bytesTotal: Long, token: String): UploadSession {
        val json = JSONObject()
            .put("slug", slug)
            .put("tipo", MediaUrls.VIDEO)
            .put("bytes_total", bytesTotal)
        val body = execute(
            Request.Builder()
                .url(buildUrl(baseUrl, "/uploads"))
                .post(json.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build(),
            token = token,
            timeoutSeconds = SESSION_CALL_TIMEOUT_SECONDS
        )
        val id = body.text("subida_id")
            ?: throw ApiException("INTERNAL_ERROR", 201, null, "Sin subida_id en la sesión")
        return UploadSession(
            subidaId = id,
            chunkSize = body.number("chunk_size")?.toInt()?.takeIf { it in 1..DEFAULT_CHUNK_BYTES }
                ?: DEFAULT_CHUNK_BYTES
        )
    }

    private suspend fun putChunk(
        baseUrl: String, subidaId: String, offset: Long, bytes: ByteArray, token: String
    ) {
        val url = buildUrl(baseUrl, "/uploads/$subidaId") {
            addQueryParameter("offset", offset.toString())
        }
        execute(
            Request.Builder()
                .url(url)
                .put(bytes.toRequestBody(OCTET_MEDIA_TYPE))
                .build(),
            token = token
        )
    }

    private suspend fun discardUpload(baseUrl: String, subidaId: String, token: String) {
        execute(
            Request.Builder().url(buildUrl(baseUrl, "/uploads/$subidaId")).delete().build(),
            token = token,
            timeoutSeconds = SESSION_CALL_TIMEOUT_SECONDS
        )
    }

    private fun buildUrl(
        baseUrl: String,
        path: String,
        block: okhttp3.HttpUrl.Builder.() -> Unit = {}
    ): String {
        requireValidBaseUrl(baseUrl)
        val base = SettingsStore.normalizeBaseUrl(baseUrl)
        val url = (base + path).toHttpUrlOrNull()
            ?: throw ApiException("VALIDATION_ERROR", 0, null, "URL no válida")
        return url.newBuilder().apply(block).build().toString()
    }

    private fun requireValidBaseUrl(baseUrl: String) {
        if (baseUrl.isNotBlank() && !SettingsStore.isValidBaseUrl(baseUrl)) {
            throw ApiException("VALIDATION_ERROR", 0, null, "URL base inválida")
        }
    }

    private suspend fun execute(
        request: Request,
        requireAuth: Boolean = true,
        token: String = ApiHttp.token.trim(),
        timeoutSeconds: Long? = null
    ): JSONObject = suspendCancellableCoroutine { continuation ->
        val authenticated = request.newBuilder()
            .tag(ExplicitAuthorization::class.java, ExplicitAuthorization)
        if (requireAuth && token.isNotEmpty()) {
            try {
                authenticated.header("Authorization", "Bearer $token")
            } catch (_: IllegalArgumentException) {
                continuation.resumeWithException(ApiException("UNAUTHORIZED", 401, null, "Token no válido"))
                return@suspendCancellableCoroutine
            }
        }
        val call = client.newCall(authenticated.build())
        timeoutSeconds?.let { call.timeout().timeout(it, TimeUnit.SECONDS) }
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) {
                    continuation.resumeWithException(networkError())
                }
            }

            override fun onResponse(call: Call, response: Response) {
                if (!continuation.isActive) {
                    response.close()
                    return
                }
                try {
                    val parsed = response.use { parseResponse(it, requireAuth, token) }
                    if (continuation.isActive) {
                        continuation.resume(parsed)
                    }
                } catch (_: IOException) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(networkError())
                    }
                } catch (e: ApiException) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(e)
                    }
                }
            }
        })
    }

    private fun parseResponse(response: Response, requireAuth: Boolean, token: String): JSONObject {
        val raw = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
            val error = runCatching { JSONObject(raw) }.getOrNull()
            val code = error?.text("code")
                ?: if (response.code == 401 && requireAuth) "UNAUTHORIZED" else "INTERNAL_ERROR"
            throw ApiException(
                code = sanitizeErrorMessage(code, token),
                httpStatus = response.code,
                requestId = error?.text("request_id")?.let { sanitizeErrorMessage(it, token) },
                message = sanitizeErrorMessage(error?.text("message") ?: response.message, token)
            )
        }
        if (raw.isBlank()) return JSONObject()
        return try {
            JSONObject(raw)
        } catch (_: JSONException) {
            throw ApiException("INTERNAL_ERROR", response.code, null, "Respuesta no es JSON")
        }
    }

    private fun networkError() = ApiException(
        code = "NETWORK_UNAVAILABLE",
        httpStatus = 0,
        requestId = null,
        message = "Sin conexión con el servidor"
    )

    private data class UploadSession(val subidaId: String, val chunkSize: Int)

    companion object {
        const val ORIGEN_CAMARA = "camara"
        const val ORIGEN_GALERIA = "galeria"

        private const val DEFAULT_PAGE_SIZE = 25
        private const val SESSION_CALL_TIMEOUT_SECONDS = 15L
        private const val DEFAULT_CHUNK_BYTES = 5 * 1024 * 1024
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaTypeOrNull()
        private val OCTET_MEDIA_TYPE = "application/octet-stream".toMediaTypeOrNull()
    }
}
