package com.protocolcoffi.anuario.data

import com.protocolcoffi.anuario.BuildConfig
import com.protocolcoffi.anuario.media.PortraitProcessor
import com.protocolcoffi.anuario.media.VideoValidator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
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
import java.time.Clock
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Marca las peticiones que llevan su propia cabecera de autorización. */
private object ExplicitAuthorization

/**
 * Redacta tokens, contraseñas y direcciones del servidor en cualquier texto de error para que
 * nunca se filtren en pantalla ni en trazas.
 */
internal fun sanitizeErrorMessage(
    message: String,
    token: String = ApiHttp.token,
    extraSecrets: Collection<String> = emptyList()
): String {
    var result = message
    val secrets = buildList {
        token.trim().takeIf { it.isNotEmpty() }?.let(::add)
        extraSecrets.forEach { secret -> secret.trim().takeIf { it.isNotEmpty() }?.let(::add) }
    }
    secrets.forEach { secret ->
        result = result.replace(secret, "[redactado]")
    }
    val urlFragments = buildSet {
        add(BuildConfig.API_URL)
        add(MediaUrls.baseUrl)
        add(SettingsStore.DEFAULT_API_URL)
        ApiHttp.activeOrigin?.let(::add)
    }.flatMap { raw ->
        val trimmed = raw.trim().trimEnd('/')
        val host = trimmed.toHttpUrlOrNull()?.host
        listOfNotNull(trimmed.takeIf { it.isNotEmpty() }, host?.takeIf { it.isNotEmpty() })
    }.distinct().sortedByDescending { it.length }

    urlFragments.forEach { fragment ->
        result = result.replace(fragment, "[servidor]", ignoreCase = true)
    }
    return result
}

/**
 * Cliente HTTP único del anuario.
 *
 * Ninguna pantalla conoce PostgreSQL ni BaseX: todo pasa por `/api/v1` con
 * `Authorization: Bearer`. El token solo se adjunta si el destino coincide exactamente con el
 * origen autorizado (esquema, host y puerto) y se prohíbe seguir redirecciones o degradar HTTPS.
 */
object ApiHttp {

    /** Sesión activa en memoria; su texto nunca muestra el token. */
    private data class Session(
        val origin: String?,
        val token: String,
        val mediaPartition: String = UUID.randomUUID().toString()
    ) {
        override fun toString() = "Session"
    }

    @Volatile
    private var session = Session(null, "")

    internal val activeOrigin: String?
        get() = session.origin

    internal var token: String
        get() = session.token
        set(value) {
            session = session.copy(token = value)
        }

    /** Fija el origen autorizado y el token de sesión activo en memoria. */
    fun configureSession(baseUrl: String, newToken: String) {
        val origin = SettingsStore.credentialOrigin(baseUrl)
        val clean = newToken.trim()
        val previous = session
        if (previous.origin != origin || previous.token != clean) {
            session = Session(origin, clean)
        }
    }

    internal val mediaPartition: String get() = session.mediaPartition

    /** Indica si la dirección es de la API y puede llevar la sesión. */
    internal fun isAuthorizedUrl(url: HttpUrl): Boolean =
        session.origin == SettingsStore.credentialOrigin(url)

    /** Sesión que corresponde a la dirección, o nada si es ajena. */
    internal fun tokenFor(url: HttpUrl): String {
        val active = session
        return if (active.origin == SettingsStore.credentialOrigin(url)) active.token else ""
    }

    /** Cabeceras de acceso para la dirección. */
    internal fun authHeadersFor(url: String): Map<String, String> {
        val value = url.toHttpUrlOrNull()?.let(::tokenFor).orEmpty()
        if (value.isEmpty() || SettingsStore.sanitizeToken(value) != value) return emptyMap()
        return mapOf("Authorization" to "Bearer $value")
    }

    /** Cliente [OkHttpClient] compartido para API, Coil y ExoPlayer. */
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
 * Todas las funciones son `suspend` y ejecutan la llamada en [Dispatchers.IO]. El acceso usa
 * sesiones emitidas por `POST /auth/token` (`recordar: true`) y revocables con `POST /auth/logout`.
 * El vídeo utiliza subida reanudable de 5 MB por trozo (`POST /uploads`, `GET /uploads/{id}`,
 * `PUT /uploads/{id}?offset=` y `PUT /characters/{slug}/video`) con reintentos de espera creciente.
 */
class AnuarioApi(private val client: OkHttpClient = ApiHttp.client) {

    /**
     * Inicia sesión mediante `POST /api/v1/auth/token` con `recordar: true` por defecto.
     *
     * La contraseña nunca se guarda ni se expone en errores.
     */
    suspend fun login(
        baseUrl: String,
        usuario: String,
        password: String,
        recordar: Boolean = true
    ): AuthSession = withContext(Dispatchers.IO) {
        val cleanUser = usuario.trim()
        if (cleanUser.isEmpty() || cleanUser.length > MAX_USERNAME_LENGTH ||
            cleanUser.any { it.isWhitespace() || it.isISOControl() } ||
            password.isEmpty() || password.length > MAX_PASSWORD_LENGTH
        ) {
            throw ApiException("VALIDATION_ERROR", 422, null, "Credenciales no válidas")
        }
        val payload = JSONObject()
            .put("usuario", cleanUser)
            .put("password", password)
            .put("recordar", recordar)
            .toString()
        val request = Request.Builder()
            .url(buildUrl(baseUrl, listOf("auth", "token")))
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val body = execute(
            request = request,
            requireAuth = false,
            timeoutSeconds = SESSION_CALL_TIMEOUT_SECONDS,
            extraSecrets = listOf(password)
        )
        try {
            parseAuthSession(body, cleanUser)
        } catch (_: JSONException) {
            throw ApiException("INTERNAL_ERROR", 200, null, "JSON inesperado")
        }
    }

    /** Revoca la sesión activa en el servidor mediante `POST /api/v1/auth/logout`. */
    suspend fun logout(baseUrl: String): Unit = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(buildUrl(baseUrl, listOf("auth", "logout")))
            .post(ByteArray(0).toRequestBody(null))
            .build()
        execute(request = request, requireAuth = true, timeoutSeconds = SESSION_CALL_TIMEOUT_SECONDS)
    }

    /** Lista personajes paginados mediante `GET /api/v1/characters`. */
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

    /** Obtiene la ficha completa de un personaje mediante `GET /api/v1/characters/{slug}`. */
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
     * Publica un retrato mediante `PUT /characters/{slug}/portrait` con el binario y el origen
     * `camara` o `galeria`.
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

    /** Consulta cuánto lleva recibido una sesión mediante `GET /api/v1/uploads/{id}`. */
    suspend fun getUploadStatus(baseUrl: String, subidaId: String): UploadStatus =
        withContext(Dispatchers.IO) {
            val safeId = requireValidSegment(subidaId)
            val body = execute(
                Request.Builder()
                    .url(buildUrl(baseUrl, listOf("uploads", safeId)))
                    .get()
                    .build(),
                timeoutSeconds = SESSION_CALL_TIMEOUT_SECONDS
            )
            parseUploadStatus(body, safeId)
        }

    /** Descarta en el servidor una subida pendiente mediante `DELETE /api/v1/uploads/{id}`. */
    suspend fun discardUpload(baseUrl: String, subidaId: String): Unit =
        withContext(Dispatchers.IO) {
            val safeId = requireValidSegment(subidaId)
            val target = buildUrl(baseUrl, listOf("uploads", safeId)).toHttpUrlOrNull()
                ?: throw ApiException("VALIDATION_ERROR", 0, null, "URL no válida")
            discardUploadInternal(baseUrl, safeId, ApiHttp.tokenFor(target))
        }

    /**
     * Sube o reanuda un MP4 con la sesión reanudable del contrato y reintentos de espera creciente.
     *
     * Si se corta la red, conserva la sesión en el servidor para reanudarla después consultando
     * `GET /uploads/{id}`. Solo descarta con `DELETE /uploads/{id}` cuando se cancela
     * explícitamente; si el servidor responde 404 (sesión desconocida), abre una nueva y empieza
     * desde cero.
     *
     * @param existingSubidaId identificador de sesión previa a reanudar, o `null` si es nueva.
     * @param existingChunkSize tamaño de trozo recordado de la sesión previa.
     * @param onSessionOpened se invoca al abrir o reiniciar la sesión en el servidor.
     * @param onBytesUploaded notifica los bytes confirmados y el total tras cada avance.
     * @param discardOnCancel decide si una cancelación debe enviar `DELETE /uploads/{id}`.
     * @param retryDelaysMs esperas crecientes entre reintentos ante fallos transitorios de red.
     * @param delayFn función de espera inyectable para pruebas deterministas.
     * @param onProgress fracción `0..1` de bytes confirmados por el servidor.
     */
    suspend fun uploadVideo(
        baseUrl: String,
        slug: String,
        file: File,
        existingSubidaId: String? = null,
        existingChunkSize: Int? = null,
        onSessionOpened: (subidaId: String, chunkSize: Int) -> Unit = { _, _ -> },
        onBytesUploaded: (uploadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
        discardOnCancel: () -> Boolean = { true },
        retryDelaysMs: List<Long> = DEFAULT_RETRY_DELAYS_MS,
        delayFn: suspend (Long) -> Unit = { delay(it) },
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

        var activeSessionId: String? = existingSubidaId?.trim()?.takeIf(::isValidPathSegment)
        var effectiveChunkSize = (existingChunkSize ?: DEFAULT_CHUNK_BYTES)
            .coerceIn(MIN_CHUNK_BYTES, DEFAULT_CHUNK_BYTES)
        var offset = 0L

        /** Avisa del avance de la subida. */
        fun reportProgress(bytes: Long) {
            val clamped = bytes.coerceIn(0L, total)
            onBytesUploaded(clamped, total)
            onProgress(clamped.toFloat() / total.toFloat())
        }

        /** Abre una subida nueva cuando la anterior ya no sirve. */
        suspend fun openFreshSession(): Pair<String, Int> {
            val opened = runWithBackoff(retryDelaysMs, delayFn) {
                // Completar el POST en curso permite registrar o descartar su ID si se cancela justo al abrir.
                withContext(NonCancellable) {
                    openUpload(baseUrl, safeSlug, total, token)
                }
            }
            val chunk = opened.chunkSize.coerceIn(MIN_CHUNK_BYTES, DEFAULT_CHUNK_BYTES)
            val expectedChunks = (total + chunk - 1L) / chunk
            if (expectedChunks > MAX_UPLOAD_CHUNKS) {
                withContext(NonCancellable) {
                    runCatching { discardUploadInternal(baseUrl, opened.subidaId, token) }
                }
                throw ApiException("PAYLOAD_TOO_LARGE", 413, null, "Vídeo demasiado grande")
            }
            activeSessionId = opened.subidaId
            effectiveChunkSize = chunk
            offset = 0L
            onSessionOpened(opened.subidaId, chunk)
            currentCoroutineContext().ensureActive()
            return opened.subidaId to chunk
        }

        try {
            if (activeSessionId != null) {
                val idToResume = activeSessionId!!
                val status = try {
                    runWithBackoff(retryDelaysMs, delayFn) {
                        getUploadStatusInternal(baseUrl, idToResume, token)
                    }
                } catch (e: ApiException) {
                    if (isUnknownUploadSession(e)) null else throw e
                }
                if (status != null) {
                    offset = status.recibido.coerceIn(0L, total)
                    reportProgress(offset)
                } else {
                    openFreshSession()
                }
            } else {
                openFreshSession()
            }

            var sessionRestarts = 0
            RandomAccessFile(file, "r").use { raf ->
                while (offset < total) {
                    currentCoroutineContext().ensureActive()
                    val currentId = activeSessionId ?: openFreshSession().first
                    val length = minOf(effectiveChunkSize.toLong(), total - offset).toInt()
                    val buffer = ByteArray(length)
                    raf.seek(offset)
                    raf.readFully(buffer)

                    var attempt = 0
                    var chunkDone = false
                    while (!chunkDone) {
                        currentCoroutineContext().ensureActive()
                        try {
                            val result = putChunk(baseUrl, currentId, offset, buffer, token)
                            offset = if (result.recibido > offset) {
                                result.recibido.coerceAtMost(total)
                            } else {
                                (offset + length).coerceAtMost(total)
                            }
                            reportProgress(offset)
                            chunkDone = true
                        } catch (e: ApiException) {
                            when {
                                isUnknownUploadSession(e) -> {
                                    if (++sessionRestarts > MAX_SESSION_RESTARTS) throw e
                                    openFreshSession()
                                    reportProgress(0L)
                                    chunkDone = true
                                }

                                e.httpStatus == 400 || e.httpStatus == 409 -> {
                                    // Desajuste de desplazamiento: sincronizar con el servidor antes de seguir.
                                    val synced = try {
                                        getUploadStatusInternal(baseUrl, currentId, token)
                                    } catch (statusErr: ApiException) {
                                        if (isUnknownUploadSession(statusErr)) {
                                            if (++sessionRestarts > MAX_SESSION_RESTARTS) throw statusErr
                                            openFreshSession()
                                            reportProgress(0L)
                                            chunkDone = true
                                            null
                                        } else {
                                            throw statusErr
                                        }
                                    }
                                    if (synced != null) {
                                        val serverOffset = synced.recibido.coerceIn(0L, total)
                                        if (serverOffset != offset) {
                                            offset = serverOffset
                                            reportProgress(offset)
                                            chunkDone = true
                                        } else {
                                            throw e
                                        }
                                    }
                                }

                                isRetryableTransient(e) && attempt < retryDelaysMs.size -> {
                                    delayFn(retryDelaysMs[attempt])
                                    attempt++
                                    // Comprobar si el trozo anterior llegó al servidor antes del corte.
                                    val probe = try {
                                        getUploadStatusInternal(baseUrl, currentId, token)
                                    } catch (probeErr: ApiException) {
                                        if (isUnknownUploadSession(probeErr)) {
                                            if (++sessionRestarts > MAX_SESSION_RESTARTS) throw probeErr
                                            openFreshSession()
                                            reportProgress(0L)
                                            chunkDone = true
                                            null
                                        } else if (isRetryableTransient(probeErr)) {
                                            null
                                        } else {
                                            throw probeErr
                                        }
                                    }
                                    if (probe != null) {
                                        val serverOffset = probe.recibido.coerceIn(0L, total)
                                        if (serverOffset != offset) {
                                            offset = serverOffset
                                            reportProgress(offset)
                                            chunkDone = true
                                        }
                                    }
                                }

                                else -> throw e
                            }
                        }
                    }
                }
            }

            val finalId = checkNotNull(activeSessionId)
            val body = runWithBackoff(retryDelaysMs, delayFn) {
                execute(
                    Request.Builder()
                        .url(buildUrl(baseUrl, listOf("characters", safeSlug, "video")))
                        .put(
                            JSONObject()
                                .put("subida_id", finalId)
                                .toString()
                                .toRequestBody(JSON_MEDIA_TYPE)
                        )
                        .build(),
                    token = token
                )
            }
            VideoUpload(
                duracionS = body.number("duracion_s")?.toInt(),
                sha256 = body.text("sha256")
            )
        } catch (e: CancellationException) {
            val idToDiscard = activeSessionId
            if (idToDiscard != null && discardOnCancel()) {
                withContext(NonCancellable) {
                    runCatching { discardUploadInternal(baseUrl, idToDiscard, token) }
                }
            }
            throw e
        } catch (e: ApiException) {
            throw e
        } catch (_: FileNotFoundException) {
            throw ApiException("VALIDATION_ERROR", 0, null, "Vídeo ilegible")
        } catch (_: IOException) {
            throw networkError()
        }
    }

    /** Actualiza el lugar muggle del personaje mediante `PUT /api/v1/characters/{slug}/location`. */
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

    /** Ejecuta [block] y lo repite tras cada espera de [delaysMs] si el fallo es pasajero. */
    private suspend fun <T> runWithBackoff(
        delaysMs: List<Long>,
        delayFn: suspend (Long) -> Unit,
        block: suspend () -> T
    ): T {
        var attempt = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            try {
                return block()
            } catch (e: ApiException) {
                if (!isRetryableTransient(e) || attempt >= delaysMs.size) throw e
                delayFn(delaysMs[attempt])
                attempt++
            }
        }
    }

    /** Indica si el error es pasajero (red, 408 o 5xx) y conviene reintentar. */
    private fun isRetryableTransient(error: ApiException): Boolean =
        error.code == "NETWORK_UNAVAILABLE" || error.httpStatus == 408 || error.httpStatus in 500..599

    /** Indica si el servidor ya no conoce la subida y hay que abrir otra. */
    private fun isUnknownUploadSession(error: ApiException): Boolean =
        error.httpStatus == 404 || error.httpStatus == 410 ||
            error.code == "MEDIA_NOT_FOUND" || error.code == "NOT_FOUND"

    /** Abre una subida reanudable con `POST /uploads`. */
    private suspend fun openUpload(
        baseUrl: String,
        slug: String,
        bytesTotal: Long,
        token: String
    ): UploadSession {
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

    /** Consulta cuántos bytes de la subida ha recibido el servidor. */
    private suspend fun getUploadStatusInternal(
        baseUrl: String,
        subidaId: String,
        token: String
    ): UploadStatus {
        val body = execute(
            Request.Builder()
                .url(buildUrl(baseUrl, listOf("uploads", subidaId)))
                .get()
                .build(),
            token = token,
            timeoutSeconds = SESSION_CALL_TIMEOUT_SECONDS
        )
        return parseUploadStatus(body, subidaId)
    }

    /** Envía un trozo del vídeo a partir de [offset]. */
    private suspend fun putChunk(
        baseUrl: String,
        subidaId: String,
        offset: Long,
        bytes: ByteArray,
        token: String
    ): UploadStatus {
        val url = buildUrl(baseUrl, listOf("uploads", subidaId)) {
            addQueryParameter("offset", offset.toString())
        }
        val body = execute(
            Request.Builder()
                .url(url)
                .put(bytes.toRequestBody(OCTET_MEDIA_TYPE))
                .build(),
            token = token
        )
        return parseUploadStatus(body, subidaId)
    }

    /** Descarta en el servidor una subida sin publicar. */
    private suspend fun discardUploadInternal(baseUrl: String, subidaId: String, token: String) {
        execute(
            Request.Builder().url(buildUrl(baseUrl, listOf("uploads", subidaId))).delete().build(),
            token = token,
            timeoutSeconds = SESSION_CALL_TIMEOUT_SECONDS
        )
    }

    /** Compone una URL de la API codificando cada segmento de la ruta. */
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

    /** Rechaza una dirección base no válida antes de enviar nada. */
    private fun requireValidBaseUrl(baseUrl: String) {
        if (baseUrl.isNotBlank() && !SettingsStore.isValidBaseUrl(baseUrl)) {
            throw ApiException("VALIDATION_ERROR", 0, null, "URL base inválida")
        }
    }

    /** Devuelve el identificador limpio o falla si no sirve como segmento de la ruta. */
    private fun requireValidSegment(raw: String): String {
        val value = raw.trim()
        if (!isValidPathSegment(value)) {
            throw ApiException("VALIDATION_ERROR", 0, null, "Identificador no válido")
        }
        return value
    }

    /** Ejecuta la petición, cancelable, y devuelve su JSON o lanza [ApiException]. */
    private suspend fun execute(
        request: Request,
        requireAuth: Boolean = true,
        token: String? = null,
        timeoutSeconds: Long? = null,
        extraSecrets: Collection<String> = emptyList()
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
                    val parsed = response.use { parseResponse(it, requestToken, extraSecrets) }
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

    /** Convierte la respuesta en JSON o en un [ApiException] sin datos sensibles. */
    private fun parseResponse(
        response: Response,
        token: String,
        extraSecrets: Collection<String>
    ): JSONObject {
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
                401 -> "UNAUTHORIZED"
                403 -> "FORBIDDEN"
                404 -> "NOT_FOUND"
                413 -> "PAYLOAD_TOO_LARGE"
                415 -> "UNSUPPORTED_MEDIA_TYPE"
                422 -> "VALIDATION_ERROR"
                429 -> "RATE_LIMITED"
                else -> "INTERNAL_ERROR"
            }
            throw ApiException(
                code = sanitizeErrorMessage(code, token, extraSecrets),
                httpStatus = response.code,
                requestId = error?.text("request_id")?.let { sanitizeErrorMessage(it, token, extraSecrets) },
                message = sanitizeErrorMessage(error?.text("message") ?: response.message, token, extraSecrets),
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

    /** Lee el cuerpo sin superar el tamaño máximo permitido para una respuesta JSON. */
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

    /** Error común cuando no se puede contactar con el servidor. */
    private fun networkError() = ApiException(
        code = "NETWORK_UNAVAILABLE",
        httpStatus = 0,
        requestId = null,
        message = "Sin conexión con el servidor"
    )

    /** Subida abierta en el servidor y tamaño de trozo que admite. */
    private data class UploadSession(val subidaId: String, val chunkSize: Int)

    companion object {
        const val ORIGEN_CAMARA = "camara"
        const val ORIGEN_GALERIA = "galeria"
        const val MAX_QUERY_LENGTH = 100
        const val MAX_USERNAME_LENGTH = 120
        const val MAX_PASSWORD_LENGTH = 256

        private const val DEFAULT_PAGE_SIZE = 25
        private const val MAX_PAGE_SIZE = 100
        internal const val MAX_PAGE_NUMBER = 1000
        private const val SESSION_CALL_TIMEOUT_SECONDS = 15L
        internal const val DEFAULT_CHUNK_BYTES = 5 * 1024 * 1024
        internal const val MIN_CHUNK_BYTES = 64 * 1024
        private const val MAX_UPLOAD_CHUNKS = 500
        private const val MAX_SESSION_RESTARTS = 2
        internal const val MAX_JSON_RESPONSE_BYTES = 4L * 1024L * 1024L
        internal const val MAX_RATE_LIMIT_SECONDS = 86_400

        /** Esperas crecientes por defecto entre reintentos de red en subidas (1 s, 2 s, 4 s). */
        internal val DEFAULT_RETRY_DELAYS_MS = listOf(1_000L, 2_000L, 4_000L)

        /** Parsea la cabecera `Retry-After` en segundos o fecha HTTP acotada a un rango seguro. */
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

        /** Comprueba que el JSON recibido no supera un anidamiento seguro antes de parsearlo. */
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

        /** Valida que un segmento de ruta (`slug`, `subida_id`) no contenga saltos ni caracteres reservados. */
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
