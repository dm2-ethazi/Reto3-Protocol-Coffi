package com.protocolcoffi.anuario.data

import java.util.UUID
import com.protocolcoffi.anuario.media.PortraitProcessor
import com.protocolcoffi.anuario.media.VideoValidator
import java.time.Clock
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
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
 * `Authorization: Bearer` (contrato §2, §3). El token solo se adjunta si el destino coincide
 * exactamente con el origen autorizado (esquema, host y puerto) y se prohíbe degradar HTTPS a HTTP.
 */
object ApiHttp {

    private data class Session(val origin: String?, val token: String, val mediaPartition: String = UUID.randomUUID().toString()) {
        override fun toString() = "Session"
    }

    @Volatile
    private var session = Session(null, "")

    internal var token: String
        get() = session.token
        set(value) { session = session.copy(token = value) }

    fun configureSession(baseUrl: String, newToken: String) {
        val origin = SettingsStore.credentialOrigin(baseUrl)
        val clean = newToken.trim()
        val previous = session
        if (previous.origin != origin || previous.token != clean) session = Session(origin, clean)
    }

    internal val mediaPartition: String get() = session.mediaPartition

    internal fun isAuthorizedUrl(url: HttpUrl): Boolean =
        session.origin == SettingsStore.credentialOrigin(url)

    internal fun tokenFor(url: HttpUrl): String {
        val active = session
        return if (active.origin == SettingsStore.credentialOrigin(url)) active.token else ""
    }

    internal fun authHeadersFor(url: String): Map<String, String> {
        val value = url.toHttpUrlOrNull()?.let(::tokenFor).orEmpty()
        if (value.isEmpty() || SettingsStore.sanitizeToken(value) != value) return emptyMap()
        return mapOf("Authorization" to "Bearer $value")
    }

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor { chain ->
                val request = chain.request()
                val builder = request.newBuilder()
                val value = tokenFor(request.url)
                if (request.tag(ExplicitAuthorization::class.java) == null && value.isNotEmpty()) {
                    try {
                        builder.header("Authorization", "Bearer $value")
                    } catch (_: IllegalArgumentException) {
                        throw IOException("Token no válido")
                    }
                }
                chain.proceed(builder.build())
            }
            .addNetworkInterceptor { chain ->
                val request = chain.request()
                val header = request.header("Authorization")
                if (header != null && header != authHeadersFor(request.url.toString())["Authorization"]) {
                    throw IOException("Credencial no autorizada para la solicitud")
                }
                chain.proceed(request)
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
        val safePage = page.coerceIn(1, MAX_PAGE_NUMBER)
        val safeSize = size.coerceIn(1, MAX_PAGE_SIZE)
        val cleanQuery = query.trim().filter { !it.isISOControl() }.take(MAX_QUERY_LENGTH)
        val url = buildUrl(baseUrl, listOf("characters")) {
            if (cleanQuery.isNotEmpty()) addQueryParameter("q", cleanQuery)
            if (!house.isNullOrBlank()) addQueryParameter("house", house.trim())
            addQueryParameter("page", safePage.toString())
            addQueryParameter("size", safeSize.toString())
        }
        val body = execute(Request.Builder().url(url).get().build())
        try {
            parseCharacterPage(body, maxItems = safeSize).copy(page = safePage)
        } catch (_: JSONException) {
            throw ApiException("INTERNAL_ERROR", 200, null, "JSON inesperado")
        }
    }

    suspend fun getCharacter(baseUrl: String, slug: String): Personaje =
        withContext(Dispatchers.IO) {
            val safeSlug = requireValidSegment(slug)
            val body = execute(
                Request.Builder().url(buildUrl(baseUrl, listOf("characters", safeSlug))).get().build()
            )
            try {
                parsePersonaje(body)
            } catch (_: JSONException) {
                throw ApiException("INTERNAL_ERROR", 200, null, "JSON inesperado")
            }
        }

    /**
     * `PUT /characters/{slug}/portrait` con el binario y el origen `camara`/`galeria`.
     */
    suspend fun uploadPortrait(
        baseUrl: String,
        slug: String,
        file: File,
        mime: String,
        origen: String? = null
    ): PortraitUpload = withContext(Dispatchers.IO) {
        val safeSlug = requireValidSegment(slug)
        if (!file.isFile || file.length() <= 0L) {
            throw ApiException("VALIDATION_ERROR", 0, null, "Imagen ilegible")
        }
        if (file.length() > PortraitProcessor.MAX_BYTES) {
            throw ApiException("PAYLOAD_TOO_LARGE", 413, null, "Imagen demasiado grande")
        }
        if (mime != "image/jpeg" && mime != "image/png") {
            throw ApiException("UNSUPPORTED_MEDIA_TYPE", 415, null, "Tipo no admitido")
        }
        val url = buildUrl(baseUrl, listOf("characters", safeSlug, "portrait")) {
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
        val safeSlug = requireValidSegment(slug)
        val total = file.length()
        if (!file.isFile || total <= 0L) {
            throw ApiException("VALIDATION_ERROR", 0, null, "Vídeo ilegible")
        }
        if (total > VideoValidator.MAX_ORIGINAL_BYTES) {
            throw ApiException("PAYLOAD_TOO_LARGE", 413, null, "Vídeo demasiado grande")
        }
        val target = buildUrl(baseUrl, listOf("uploads")).toHttpUrlOrNull()
            ?: throw ApiException("VALIDATION_ERROR", 0, null, "URL no válida")
        val token = ApiHttp.tokenFor(target)
        currentCoroutineContext().ensureActive()
        // Completar el POST permite conocer el ID y borrarlo si se cancela durante la apertura.
        val session = withContext(NonCancellable) {
            openUpload(baseUrl, safeSlug, total, token)
        }
        val effectiveChunkSize = session.chunkSize.coerceIn(MIN_CHUNK_BYTES, DEFAULT_CHUNK_BYTES)
        val expectedChunks = (total + effectiveChunkSize - 1L) / effectiveChunkSize
        if (expectedChunks > MAX_UPLOAD_CHUNKS) {
            withContext(NonCancellable) { runCatching { discardUpload(baseUrl, session.subidaId, token) } }
            throw ApiException("PAYLOAD_TOO_LARGE", 413, null, "Vídeo demasiado grande")
        }
        try {
            currentCoroutineContext().ensureActive()
            var offset = 0L
            RandomAccessFile(file, "r").use { raf ->
                while (offset < total) {
                    currentCoroutineContext().ensureActive()
                    val length = minOf(effectiveChunkSize.toLong(), total - offset).toInt()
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
                    .url(buildUrl(baseUrl, listOf("characters", safeSlug, "video")))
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
                is FileNotFoundException -> ApiException("VALIDATION_ERROR", 0, null, "Vídeo ilegible")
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
        val safeSlug = requireValidSegment(slug)
        val name = nombreLugar.trim().filter { !it.isISOControl() }
        if (!latitud.isFinite() || !longitud.isFinite() ||
            latitud !in -90.0..90.0 || longitud !in -180.0..180.0 ||
            name.length !in 3..100
        ) {
            throw ApiException("VALIDATION_ERROR", 0, null, "Ubicación no válida")
        }
        val json = JSONObject()
            .put("latitud", latitud)
            .put("longitud", longitud)
            .put("nombre_lugar", name)
        val request = Request.Builder()
            .url(buildUrl(baseUrl, listOf("characters", safeSlug, "location")))
            .put(json.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val body = execute(request)
        val ubicacion = body.optJSONObject("ubicacion")
        Ubicacion(
            latitud = ubicacion?.number("latitud")?.takeIf { it in -90.0..90.0 } ?: latitud,
            longitud = ubicacion?.number("longitud")?.takeIf { it in -180.0..180.0 } ?: longitud,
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
                .url(buildUrl(baseUrl, listOf("uploads")))
                .post(json.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build(),
            token = token,
            timeoutSeconds = SESSION_CALL_TIMEOUT_SECONDS
        )
        val rawId = body.text("subida_id")
            ?: throw ApiException("INTERNAL_ERROR", 201, null, "Sin subida_id en la sesión")
        val id = requireValidSegment(rawId)
        return UploadSession(
            subidaId = id,
            chunkSize = body.number("chunk_size")?.toInt()
                ?.takeIf { it in MIN_CHUNK_BYTES..DEFAULT_CHUNK_BYTES }
                ?: DEFAULT_CHUNK_BYTES
        )
    }

    private suspend fun putChunk(
        baseUrl: String, subidaId: String, offset: Long, bytes: ByteArray, token: String
    ) {
        val url = buildUrl(baseUrl, listOf("uploads", subidaId)) {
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
            Request.Builder().url(buildUrl(baseUrl, listOf("uploads", subidaId))).delete().build(),
            token = token,
            timeoutSeconds = SESSION_CALL_TIMEOUT_SECONDS
        )
    }

    private fun buildUrl(
        baseUrl: String,
        segments: List<String>,
        block: HttpUrl.Builder.() -> Unit = {}
    ): String {
        requireValidBaseUrl(baseUrl)
        val base = SettingsStore.normalizeBaseUrl(baseUrl)
        val url = base.toHttpUrlOrNull()
            ?: throw ApiException("VALIDATION_ERROR", 0, null, "URL no válida")
        return url.newBuilder().apply {
            segments.forEach { addPathSegment(it) }
            block()
        }.build().toString()
    }

    private fun requireValidBaseUrl(baseUrl: String) {
        if (baseUrl.isNotBlank() && !SettingsStore.isValidBaseUrl(baseUrl)) {
            throw ApiException("VALIDATION_ERROR", 0, null, "URL base inválida")
        }
    }

    private fun requireValidSegment(raw: String): String {
        val value = raw.trim()
        if (!isValidPathSegment(value)) {
            throw ApiException("VALIDATION_ERROR", 0, null, "Identificador no válido")
        }
        return value
    }

    private suspend fun execute(
        request: Request,
        requireAuth: Boolean = true,
        token: String? = null,
        timeoutSeconds: Long? = null
    ): JSONObject = suspendCancellableCoroutine { continuation ->
        val authenticated = request.newBuilder()
            .tag(ExplicitAuthorization::class.java, ExplicitAuthorization)
        val currentToken = ApiHttp.tokenFor(request.url)
        val requestToken = token ?: currentToken
        if (requireAuth && (!ApiHttp.isAuthorizedUrl(request.url) || requestToken != currentToken)) {
            continuation.resumeWithException(ApiException("UNAUTHORIZED", 401, null, "Conexión no autorizada"))
            return@suspendCancellableCoroutine
        }
        if (requireAuth && requestToken.isNotEmpty()) {
            try {
                authenticated.header("Authorization", "Bearer $requestToken")
            } catch (_: IllegalArgumentException) {
                continuation.resumeWithException(ApiException("UNAUTHORIZED", 401, null, "Token no válido"))
                return@suspendCancellableCoroutine
            }
        }
        val call = client.newCall(authenticated.build())
        val timeout = timeoutSeconds ?: if (request.method == "GET") 35L else 150L
        call.timeout().timeout(timeout, TimeUnit.SECONDS)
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
                    val parsed = response.use { parseResponse(it, requireAuth, requestToken) }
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
        val body = try {
            readBoundedBody(response)
        } catch (e: ApiException) {
            if (response.isSuccessful) throw e
            ""
        }
        val raw = body.takeIf(::hasBoundedJsonNesting).orEmpty()
        if (!response.isSuccessful) {
            val error = runCatching { JSONObject(raw) }.getOrNull()
            val retryAfter = if (response.code == 429) {
                parseRetryAfterSeconds(response.header("Retry-After"))
            } else {
                null
            }
            val code = error?.text("code") ?: when (response.code) {
                401 -> if (requireAuth) "UNAUTHORIZED" else "INTERNAL_ERROR"
                403 -> "FORBIDDEN"
                404 -> "NOT_FOUND"
                413 -> "PAYLOAD_TOO_LARGE"
                415 -> "UNSUPPORTED_MEDIA_TYPE"
                422 -> "VALIDATION_ERROR"
                429 -> "RATE_LIMITED"
                else -> "INTERNAL_ERROR"
            }
            throw ApiException(
                code = sanitizeErrorMessage(code, token),
                httpStatus = response.code,
                requestId = error?.text("request_id")?.let { sanitizeErrorMessage(it, token) },
                message = sanitizeErrorMessage(error?.text("message") ?: response.message, token),
                retryAfterSeconds = retryAfter
            )
        }
        if (body.isBlank()) return JSONObject()
        if (raw.isEmpty()) throw ApiException("INTERNAL_ERROR", response.code, null, "JSON demasiado anidado")
        return try {
            JSONObject(raw)
        } catch (_: JSONException) {
            throw ApiException("INTERNAL_ERROR", response.code, null, "Respuesta no es JSON")
        }
    }

    private fun readBoundedBody(response: Response): String {
        val body = response.body ?: return ""
        val declared = body.contentLength()
        if (declared > MAX_JSON_RESPONSE_BYTES) {
            throw ApiException("INTERNAL_ERROR", response.code, null, "Respuesta demasiado grande")
        }
        val source = body.source()
        if (source.request(MAX_JSON_RESPONSE_BYTES + 1L)) {
            throw ApiException("INTERNAL_ERROR", response.code, null, "Respuesta demasiado grande")
        }
        return source.buffer.readUtf8()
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
        const val MAX_QUERY_LENGTH = 100

        private const val DEFAULT_PAGE_SIZE = 25
        private const val MAX_PAGE_SIZE = 100
        internal const val MAX_PAGE_NUMBER = 1000
        private const val SESSION_CALL_TIMEOUT_SECONDS = 15L
        private const val DEFAULT_CHUNK_BYTES = 5 * 1024 * 1024
        internal const val MIN_CHUNK_BYTES = 64 * 1024
        private const val MAX_UPLOAD_CHUNKS = 500
        internal const val MAX_JSON_RESPONSE_BYTES = 4L * 1024L * 1024L
        internal const val MAX_RATE_LIMIT_SECONDS = 86_400

        internal fun parseRetryAfterSeconds(header: String?, clock: Clock = Clock.systemUTC()): Int {
            val value = header?.trim()
            val seconds = value?.toLongOrNull() ?: value?.let {
                runCatching {
                    val deadline = ZonedDateTime.parse(it, DateTimeFormatter.RFC_1123_DATE_TIME)
                    deadline.toEpochSecond() - clock.instant().epochSecond
                }.getOrNull()
            }
            return (seconds ?: 15L).coerceIn(2L, MAX_RATE_LIMIT_SECONDS.toLong()).toInt()
        }
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaTypeOrNull()
        private val OCTET_MEDIA_TYPE = "application/octet-stream".toMediaTypeOrNull()

        internal fun hasBoundedJsonNesting(raw: String): Boolean {
            var depth = 0
            var quoted = false
            var escaped = false
            for (char in raw) {
                when {
                    escaped -> escaped = false
                    quoted && char == '\\' -> escaped = true
                    char == '"' -> quoted = !quoted
                    !quoted && (char == '[' || char == '{') -> {
                        if (++depth > 64) return false
                    }
                    !quoted && (char == ']' || char == '}') -> if (--depth < 0) return false
                }
            }
            return true
        }

        internal fun isValidPathSegment(segment: String): Boolean {
            if (segment.isEmpty() || segment.length > 128) return false
            if (segment == "." || segment == "..") return false
            return segment.none { ch ->
                ch == '/' || ch == '\\' || ch == '?' || ch == '#' || ch == '%' ||
                    ch.isWhitespace() || ch.isISOControl()
            }
        }
    }
}
