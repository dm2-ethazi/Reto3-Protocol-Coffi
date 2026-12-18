package com.protocolcoffi.anuario.ui

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.protocolcoffi.anuario.data.AnuarioApi
import com.protocolcoffi.anuario.data.ApiException
import com.protocolcoffi.anuario.data.CharacterPage
import com.protocolcoffi.anuario.data.PendingUploadStore
import com.protocolcoffi.anuario.data.PendingVideoUpload
import com.protocolcoffi.anuario.data.Personaje
import com.protocolcoffi.anuario.data.SettingsStore
import com.protocolcoffi.anuario.ui.i18n.AppLanguages
import com.protocolcoffi.anuario.ui.state.AppError
import com.protocolcoffi.anuario.ui.state.AppState
import com.protocolcoffi.anuario.ui.state.GpsDraft
import com.protocolcoffi.anuario.ui.state.OpOutcome
import com.protocolcoffi.anuario.ui.state.PortraitDraft
import com.protocolcoffi.anuario.ui.state.VideoDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.ceil

/**
 * Fuente única de verdad de la app.
 *
 * Coordina la sesión cifrada (inicio, cierre y caducidad ante 401 conservando borradores),
 * el listado del anuario, la ficha seleccionada, las escrituras en curso, la reanudación
 * persistente de subidas de vídeo y los controles frente a respuestas HTTP 429.
 */
class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = SettingsStore(application)
    private val pendingUploadStore = PendingUploadStore(application)
    private val api = AnuarioApi()
    private val apiUrl: String get() = settingsStore.apiUrl

    private val _state: MutableStateFlow<AppState>
    val state: StateFlow<AppState>

    private var authJob: Job? = null
    private var searchJob: Job? = null
    private var listJob: Job? = null
    private var detailJob: Job? = null
    private var pickerJob: Job? = null
    private var pickerQuery: String? = null
    private var lastPickerFailureMs: Long = 0L
    private var healthJob: Job? = null
    private var portraitUploadJob: Job? = null
    private var videoUploadJob: Job? = null
    private var locationSaveJob: Job? = null
    private var deletePortraitAfterUpload = false
    private var deleteVideoAfterUpload = false
    private var discardServerSessionOnCancel = true
    private var lastExpiredAccount: String? = null

    /** Archivo de retrato que está siendo enviado en este momento. */
    @Volatile
    var activePortraitUploadFile: File? = null
        private set

    /** Archivo de vídeo que está siendo enviado en este momento. */
    @Volatile
    var activeVideoUploadFile: File? = null
        private set

    private var lastRefreshMs: Long = 0L
    private var lastHealthCheckMs: Long = 0L
    private var lastDetailSlug: String? = null
    private var lastDetailFetchMs: Long = 0L
    private var rateLimitedUntilMs: Long = 0L
    private var lastHouseScanPage = emptyList<String>()

    /** `sha256` del último retrato subido por esta sesión, por slug, para invalidar Coil. */
    private val retratoVersions = mutableMapOf<String, String>()

    init {
        val session = settingsStore.loadIntoSession()
        val pending = if (session.isAuthenticated) {
            pendingUploadStore.load(expectedAccount = session.account)
        } else {
            null
        }
        _state = MutableStateFlow(
            AppState(
                isAuthenticated = session.isAuthenticated,
                activeAccount = session.account,
                activeRole = session.role,
                isTokenEncrypted = session.encrypted,
                language = settingsStore.language,
                pendingVideoUpload = pending
            )
        )
        state = _state.asStateFlow()
        if (session.isAuthenticated) {
            loadCharacters()
        }
    }

    /**
     * Inicia sesión contra `POST /auth/token` con `recordar: true` y cifra la sesión en Keystore.
     *
     * La contraseña nunca se guarda en el estado ni en disco.
     */
    fun login(usuario: String, password: String) {
        if (authJob?.isActive == true) return
        val cleanUser = usuario.trim()
        if (cleanUser.isEmpty() || password.isEmpty()) {
            _state.update {
                it.copy(
                    loginError = AppError("VALIDATION_ERROR", 422, null, null)
                )
            }
            return
        }
        remainingRateLimitSeconds()?.let { wait ->
            _state.update { it.copy(loginError = rateLimitAppError(wait)) }
            return
        }
        _state.update { it.copy(loggingIn = true, loginError = null) }
        authJob = viewModelScope.launch {
            try {
                val auth = api.login(apiUrl, cleanUser, password, recordar = true)
                val status = settingsStore.saveSession(auth)
                val switchedUser = lastExpiredAccount != null && lastExpiredAccount != status.account
                if (switchedUser) {
                    clearInMemoryDrafts(deleteFiles = true)
                }
                lastExpiredAccount = null
                val pending = pendingUploadStore.load(expectedAccount = status.account)
                _state.update { current ->
                    current.copy(
                        isAuthenticated = status.isAuthenticated,
                        activeAccount = status.account,
                        activeRole = status.role,
                        isTokenEncrypted = status.encrypted,
                        loggingIn = false,
                        loginError = null,
                        sessionExpiredNotice = false,
                        authEpoch = current.authEpoch + 1,
                        pendingVideoUpload = pending,
                        portraitDraft = if (switchedUser) null else current.portraitDraft,
                        videoDraft = if (switchedUser) null else current.videoDraft,
                        gpsDraft = if (switchedUser) null else current.gpsDraft,
                        error = null,
                        detailError = null
                    )
                }
                loadCharacters()
            } catch (e: ApiException) {
                recordRateLimitIfNeeded(e)
                _state.update {
                    it.copy(
                        loggingIn = false,
                        loginError = e.toAppError()
                    )
                }
            }
        }
    }

    /** Limpia el error visible en la pantalla de inicio de sesión cuando la persona edita. */
    fun clearLoginError() {
        if (_state.value.loginError != null) {
            _state.update { it.copy(loginError = null) }
        }
    }

    /**
     * Cierra la sesión activa llamando a `POST /auth/logout` y limpia los datos locales.
     */
    fun logout() {
        if (_state.value.loggingOut) return
        authJob?.cancel()
        cancelReadJobs()
        discardServerSessionOnCancel = false
        videoUploadJob?.cancel()
        portraitUploadJob?.cancel()
        locationSaveJob?.cancel()
        _state.update { it.copy(loggingOut = true) }
        authJob = viewModelScope.launch {
            try {
                runCatching { api.logout(apiUrl) }
            } finally {
                clearInMemoryDrafts(deleteFiles = true)
                settingsStore.clearSession()
                retratoVersions.clear()
                pickerQuery = null
                lastPickerFailureMs = 0L
                lastDetailSlug = null
                lastDetailFetchMs = 0L
                lastExpiredAccount = null
                _state.update { current ->
                    AppState(
                        isAuthenticated = false,
                        isTokenEncrypted = false,
                        language = current.language,
                        authEpoch = current.authEpoch + 1,
                        logoutEpoch = current.logoutEpoch + 1
                    )
                }
            }
        }
    }

    /**
     * Reacciona a un 401 recibido en cualquier punto (incluida la reproducción de medios):
     * borra la sesión, vuelve al inicio con un aviso y conserva los borradores pendientes.
     */
    fun onSessionUnauthorized() {
        if (!_state.value.isAuthenticated) return
        handleUnauthorized()
    }

    /** Carga la primera página o añade la siguiente página del anuario. */
    fun loadCharacters(append: Boolean = false, isRefresh: Boolean = false) {
        val snapshot = _state.value
        if (!snapshot.isAuthenticated) return
        if (append && (snapshot.loading || snapshot.loadingMore || snapshot.refreshing ||
                searchJob?.isActive == true || !snapshot.hasMore)
        ) return
        val remainingRateLimit = remainingRateLimitSeconds()
        if (remainingRateLimit != null) {
            _state.update {
                it.copy(
                    loading = false,
                    loadingMore = false,
                    refreshing = false,
                    error = rateLimitAppError(remainingRateLimit)
                )
            }
            return
        }
        listJob?.cancel()
        _state.update {
            it.copy(
                loading = !append && (!isRefresh || it.characters.isEmpty()),
                loadingMore = append,
                refreshing = isRefresh,
                error = null
            )
        }
        listJob = viewModelScope.launch {
            try {
                val localFilter = snapshot.house == HOUSE_NONE
                val scan = if (localFilter) loadWithoutHouse(snapshot, append) else null
                val page = scan?.page ?: api.listCharacters(
                    baseUrl = apiUrl,
                    query = snapshot.query,
                    house = snapshot.house,
                    page = if (append) snapshot.page + 1 else 1,
                    size = AppState.PAGE_SIZE
                )
                _state.update { current ->
                    val merged = if (append) {
                        (current.characters + page.items)
                    } else {
                        page.items
                    }.distinctBy { it.slug }.map { it.withRetratoVersion() }
                    current.copy(
                        characters = merged,
                        total = if (scan != null || (append && merged.size == current.characters.size)) {
                            merged.size
                        } else {
                            page.total
                        },
                        page = page.page,
                        size = page.size,
                        loading = false,
                        loadingMore = false,
                        refreshing = false,
                        houseFilteredLocal = localFilter,
                        houseScanHasMore = scan?.hasMore == true,
                        error = null,
                        selectedSlug = current.selectedSlug?.takeIf { slug ->
                            merged.any { it.slug == slug } || current.pickerCharacters.any { it.slug == slug }
                        } ?: merged.firstOrNull()?.slug
                    )
                }
            } catch (e: ApiException) {
                if (e.isSessionUnauthorized()) {
                    handleUnauthorized()
                    return@launch
                }
                recordRateLimitIfNeeded(e)
                _state.update {
                    it.copy(loading = false, loadingMore = false, refreshing = false, error = e.toAppError())
                }
            }
        }
    }

    /** Resultado parcial de la búsqueda «Sin casa» y si quedan páginas por revisar. */
    private data class HouseScan(val page: CharacterPage, val hasMore: Boolean)

    /** Busca «Sin casa» en lotes acotados y continúa a petición de la persona usuaria. */
    private suspend fun loadWithoutHouse(snapshot: AppState, append: Boolean): HouseScan {
        val matches = mutableListOf<Personaje>()
        var previous = if (append) lastHouseScanPage else emptyList()
        var lastPage = if (append) snapshot.page else 0
        var hasMore = true
        repeat(HOUSE_SCAN_BATCH) {
            if (!hasMore) return@repeat
            val nextPage = lastPage + 1
            val page = api.listCharacters(apiUrl, snapshot.query, null, nextPage, AppState.PAGE_SIZE)
            val signature = page.items.map { it.slug }
            if (signature.isEmpty() || signature == previous) {
                hasMore = false
                return@repeat
            }
            previous = signature
            lastPage = nextPage
            matches += page.items.filter { it.casa == null }
            hasMore = nextPage < AnuarioApi.MAX_PAGE_NUMBER && nextPage.toLong() * page.size < page.total
        }
        lastHouseScanPage = previous
        return HouseScan(CharacterPage(matches, lastPage.coerceAtLeast(1), AppState.PAGE_SIZE, matches.size), hasMore)
    }

    /** Solicita la siguiente página de resultados del anuario. */
    fun loadMore() = loadCharacters(append = true)

    /** Refresca el listado del anuario aplicando enfriamiento frente a gestos repetidos. */
    fun refreshCharacters() {
        val now = nowMs()
        if (!_state.value.isAuthenticated || _state.value.refreshing || now - lastRefreshMs < REFRESH_COOLDOWN_MS) return
        lastRefreshMs = now
        searchJob?.cancel()
        loadCharacters(isRefresh = true)
    }

    /** Limpia búsqueda y filtro de casa en una única solicitud. */
    fun clearFilters() {
        val current = _state.value
        if (current.query.isEmpty() && current.house == null) return
        searchJob?.cancel()
        listJob?.cancel()
        _state.update {
            it.copy(query = "", house = null, loadingMore = false, refreshing = false)
        }
        loadCharacters()
    }

    /** Carga la lista de personajes para el selector de las pantallas de captura. */
    fun ensurePickerCharacters(query: String = "") {
        if (!_state.value.isAuthenticated) return
        val value = sanitizeQuery(query)
        if (pickerQuery == value) return
        if (value.isEmpty() && nowMs() - lastPickerFailureMs < PICKER_ERROR_COOLDOWN_MS &&
            _state.value.pickerCharacters.isEmpty()
        ) return
        if (remainingRateLimitSeconds() != null) return
        pickerJob?.cancel()
        pickerQuery = value
        _state.update {
            val reuse = value.isEmpty() && it.pickerCharacters.isEmpty() &&
                it.query.isBlank() && it.house == null && !it.loading && it.error == null
            it.copy(
                pickerCharacters = if (reuse) it.characters else it.pickerCharacters,
                pickerLoading = true
            )
        }
        pickerJob = viewModelScope.launch {
            try {
                if (value.isNotEmpty()) delay(SEARCH_DEBOUNCE_MS)
                val page = api.listCharacters(apiUrl, value, null, size = 100)
                _state.update {
                    val selected = it.selectedSlug?.let { slug ->
                        it.pickerCharacters.firstOrNull { character -> character.slug == slug }
                            ?: it.characters.firstOrNull { character -> character.slug == slug }
                            ?: it.detail?.takeIf { character -> character.slug == slug }
                    }
                    val results = page.items + listOfNotNull(selected)
                    it.copy(
                        pickerCharacters = results.distinctBy { character -> character.slug }
                            .map { character -> character.withRetratoVersion() },
                        pickerLoading = false
                    )
                }
            } catch (e: ApiException) {
                if (e.isSessionUnauthorized()) {
                    handleUnauthorized()
                    return@launch
                }
                recordRateLimitIfNeeded(e)
                pickerQuery = null
                lastPickerFailureMs = nowMs()
                _state.update { it.copy(pickerLoading = false) }
            }
        }
    }

    /** Búsqueda acotada y con retardo de 300 ms para no lanzar una petición por pulsación. */
    fun setQuery(value: String) {
        val clean = sanitizeQuery(value)
        if (_state.value.query == clean) return
        searchJob?.cancel()
        listJob?.cancel()
        _state.update { it.copy(query = clean, loadingMore = false, refreshing = false) }
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            loadCharacters()
        }
    }

    /** Filtra el anuario por casa de Hogwarts o por personajes sin casa. */
    fun setHouse(house: String?) {
        if (_state.value.house == house) return
        _state.update { it.copy(house = house) }
        searchJob?.cancel()
        loadCharacters()
    }

    /** Selección local (pestañas de captura) sin abrir la ficha. */
    fun selectCharacter(slug: String) {
        _state.update { it.copy(selectedSlug = slug) }
    }

    /** Abre la ficha y refresca sus datos desde la API evitando solicitudes duplicadas inmediatas. */
    fun openDetail(slug: String, force: Boolean = false) {
        if (!_state.value.isAuthenticated) return
        val now = nowMs()
        val existingDetail = _state.value.detail?.takeIf { it.slug == slug }
        val sameRecent = !force &&
            lastDetailSlug == slug &&
            existingDetail != null &&
            _state.value.detailError == null &&
            (detailJob?.isActive == true || now - lastDetailFetchMs < DETAIL_FRESHNESS_MS)
        if (sameRecent) {
            _state.update { it.copy(selectedSlug = slug) }
            return
        }

        val remainingRateLimit = remainingRateLimitSeconds()
        if (remainingRateLimit != null) {
            _state.update { st ->
                st.copy(
                    selectedSlug = slug,
                    detail = st.detail?.takeIf { it.slug == slug }
                        ?: st.characters.firstOrNull { it.slug == slug }
                        ?: st.pickerCharacters.firstOrNull { it.slug == slug },
                    detailLoading = false,
                    detailError = rateLimitAppError(remainingRateLimit)
                )
            }
            return
        }

        lastDetailSlug = slug
        _state.update { st ->
            st.copy(
                selectedSlug = slug,
                detail = st.detail?.takeIf { it.slug == slug }
                    ?: st.characters.firstOrNull { it.slug == slug }
                    ?: st.pickerCharacters.firstOrNull { it.slug == slug },
                detailLoading = true,
                detailError = null
            )
        }
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            try {
                val personaje = api.getCharacter(apiUrl, slug).withRetratoVersion()
                lastDetailFetchMs = nowMs()
                _state.update { it.copy(detail = personaje, detailLoading = false, detailError = null) }
            } catch (e: ApiException) {
                if (e.isSessionUnauthorized()) {
                    handleUnauthorized()
                    return@launch
                }
                recordRateLimitIfNeeded(e)
                _state.update { it.copy(detailLoading = false, detailError = e.toAppError()) }
            }
        }
    }

    /** Cambia el idioma de la interfaz en caliente (AppCompat per-app locales). */
    fun setLanguage(language: String) {
        val normalized = AppLanguages.normalize(language)
        if (_state.value.language == normalized) return
        settingsStore.language = normalized
        _state.update { it.copy(language = normalized) }
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(normalized))
    }

    // --- Conservación de borradores ante caducidad de sesión (401) -------------------

    /** Guarda el borrador actual de autorretrato en memoria para conservarlo ante un 401. */
    fun savePortraitDraft(draft: PortraitDraft?) {
        _state.update { it.copy(portraitDraft = draft) }
    }

    /** Descarta el borrador de autorretrato y borra su archivo temporal si no se está subiendo. */
    fun clearPortraitDraft(deleteFile: Boolean = true) {
        val current = _state.value.portraitDraft
        _state.update { it.copy(portraitDraft = null) }
        if (deleteFile && current != null) {
            val file = File(current.filePath)
            if (file != activePortraitUploadFile) file.delete()
        }
    }

    /** Guarda el borrador de vídeo en memoria para conservarlo ante un 401. */
    fun saveVideoDraft(draft: VideoDraft?) {
        _state.update { it.copy(videoDraft = draft) }
    }

    /** Descarta el borrador de vídeo en memoria y borra su temporal si no está en subida. */
    fun clearVideoDraft(deleteFile: Boolean = true) {
        val current = _state.value.videoDraft
        _state.update { it.copy(videoDraft = null) }
        if (deleteFile && current != null) {
            val file = File(current.filePath)
            if (file != activeVideoUploadFile && _state.value.pendingVideoUpload?.filePath != current.filePath) {
                file.delete()
            }
        }
    }

    /** Guarda el borrador de coordenadas y nombre de lugar para conservarlo ante un 401. */
    fun saveGpsDraft(draft: GpsDraft?) {
        _state.update { it.copy(gpsDraft = draft) }
    }

    /** Protege el archivo de retrato si se está subiendo o lo borra si ya no se usa. */
    fun releasePortraitDraft(file: File) {
        val preserved = _state.value.portraitDraft?.filePath == file.absolutePath
        if (preserved) return
        if (activePortraitUploadFile == file) deletePortraitAfterUpload = true else file.delete()
    }

    /** Protege el archivo de vídeo si está en subida o pendiente, o lo borra si ya no se usa. */
    fun releaseVideoDraft(file: File) {
        val preserved = _state.value.videoDraft?.filePath == file.absolutePath ||
            _state.value.pendingVideoUpload?.filePath == file.absolutePath
        if (preserved) return
        if (activeVideoUploadFile == file) deleteVideoAfterUpload = true else file.delete()
    }

    /** Sube el autorretrato evitando envíos duplicados concurrentes y protegiendo el archivo activo. */
    fun uploadPortrait(
        slug: String,
        file: File,
        mime: String,
        origen: String?,
        onResult: (OpOutcome) -> Unit
    ) {
        if (portraitUploadJob?.isCompleted == false) {
            onResult(OpOutcome.Failure("UPLOAD_IN_PROGRESS", 0, null, null))
            return
        }
        remainingRateLimitSeconds()?.let { wait ->
            onResult(OpOutcome.Failure("RATE_LIMITED", 429, null, null, wait))
            return
        }
        activePortraitUploadFile = file
        _state.update { it.copy(uploadingPortrait = true) }
        portraitUploadJob = viewModelScope.launch {
            val outcome = try {
                val result = api.uploadPortrait(apiUrl, slug, file, mime, origen)
                result.sha256?.let { retratoVersions[slug] = it }
                clearPortraitDraft(deleteFile = true)
                refreshAfterCapture(slug)
                OpOutcome.Ok
            } catch (e: ApiException) {
                if (e.isSessionUnauthorized()) {
                    handleUnauthorized()
                    return@launch
                }
                recordRateLimitIfNeeded(e)
                e.toOutcome()
            } finally {
                if (deletePortraitAfterUpload) file.delete()
                deletePortraitAfterUpload = false
                activePortraitUploadFile = null
                _state.update { it.copy(uploadingPortrait = false) }
            }
            onResult(outcome)
        }
    }

    /**
     * Inicia la subida reanudable de un vídeo, copiando el archivo al almacén persistente para
     * poder continuarla incluso tras cortes de red o reinicios de la app.
     */
    fun uploadVideo(
        slug: String,
        file: File,
        durationS: Int = 0,
        onProgress: (Float) -> Unit = {},
        onResult: (OpOutcome) -> Unit
    ) {
        if (videoUploadJob?.isCompleted == false) {
            onResult(OpOutcome.Failure("UPLOAD_IN_PROGRESS", 0, null, null))
            return
        }
        remainingRateLimitSeconds()?.let { wait ->
            onResult(OpOutcome.Failure("RATE_LIMITED", 429, null, null, wait))
            return
        }
        videoUploadJob = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val managedFile = try {
                withContext(Dispatchers.IO) { pendingUploadStore.prepareManagedFile(file) }
            } catch (_: IOException) {
                onResult(OpOutcome.Failure("VALIDATION_ERROR", 0, null, null))
                return@launch
            }
            val characterName = _state.value.personaje(slug)?.nombre
            val pending = PendingVideoUpload(
                slug = slug,
                characterName = characterName,
                filePath = managedFile.absolutePath,
                fileSize = managedFile.length(),
                durationS = durationS,
                subidaId = null,
                chunkSize = AnuarioApi.DEFAULT_CHUNK_BYTES,
                uploadedBytes = 0L,
                ownerAccount = _state.value.activeAccount
            )
            // Sustituye cualquier pendiente previa si la persona inicia una subida nueva.
            val previous = _state.value.pendingVideoUpload
            if (previous != null && previous.filePath != managedFile.absolutePath) {
                previous.subidaId?.let { oldId -> runCatching { api.discardUpload(apiUrl, oldId) } }
                pendingUploadStore.clear(deleteFile = true)
            }
            pendingUploadStore.save(pending)
            _state.update { it.copy(pendingVideoUpload = pending) }
            executeResumableVideoUpload(pending, onProgress, onResult)
        }
    }

    /**
     * Continúa la subida pendiente guardada en disco consultando `GET /uploads/{id}` para retomar
     * desde los bytes ya recibidos por el servidor.
     */
    fun resumeVideoUpload(
        onProgress: (Float) -> Unit = {},
        onResult: (OpOutcome) -> Unit = {}
    ) {
        if (videoUploadJob?.isCompleted == false) {
            onResult(OpOutcome.Failure("UPLOAD_IN_PROGRESS", 0, null, null))
            return
        }
        val pending = _state.value.pendingVideoUpload
            ?: pendingUploadStore.load(expectedAccount = _state.value.activeAccount)
            ?: return
        remainingRateLimitSeconds()?.let { wait ->
            onResult(OpOutcome.Failure("RATE_LIMITED", 429, null, null, wait))
            return
        }
        val file = File(pending.filePath)
        if (!file.isFile || file.length() <= 0L) {
            pendingUploadStore.clear(deleteFile = true)
            _state.update { it.copy(pendingVideoUpload = null) }
            onResult(OpOutcome.Failure("VALIDATION_ERROR", 0, null, null))
            return
        }
        videoUploadJob = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            executeResumableVideoUpload(pending, onProgress, onResult)
        }
    }

    /** Sube el vídeo por trozos, guarda el avance y lo retoma si se interrumpe. */
    private suspend fun executeResumableVideoUpload(
        initial: PendingVideoUpload,
        onProgress: (Float) -> Unit,
        onResult: (OpOutcome) -> Unit
    ) {
        val uploadJob = currentCoroutineContext().job
        val file = File(initial.filePath)
        activeVideoUploadFile = file
        discardServerSessionOnCancel = true
        _state.update {
            it.copy(
                uploadingVideo = true,
                videoUploadProgress = initial.progress,
                activeVideoUploadCancelable = true,
                pendingVideoUpload = initial
            )
        }
        var clearPendingOnFinish = false
        val outcome = try {
            api.uploadVideo(
                baseUrl = apiUrl,
                slug = initial.slug,
                file = file,
                existingSubidaId = initial.subidaId,
                existingChunkSize = initial.chunkSize,
                onSessionOpened = { newId, chunkSize ->
                    val updated = pendingUploadStore.updateSession(newId, chunkSize, uploadedBytes = 0L)
                        ?: initial.copy(subidaId = newId, chunkSize = chunkSize, uploadedBytes = 0L)
                    viewModelScope.launch {
                        if (uploadJob.isActive) {
                            _state.update { it.copy(pendingVideoUpload = updated) }
                        }
                    }
                },
                onBytesUploaded = { uploadedBytes, _ ->
                    val updated = pendingUploadStore.updateProgress(uploadedBytes)
                    if (updated != null) {
                        viewModelScope.launch {
                            if (uploadJob.isActive) {
                                _state.update { it.copy(pendingVideoUpload = updated) }
                            }
                        }
                    }
                },
                discardOnCancel = { discardServerSessionOnCancel }
            ) { fraction ->
                val clamped = fraction.coerceIn(0f, 1f)
                viewModelScope.launch {
                    if (uploadJob.isActive) {
                        _state.update { it.copy(videoUploadProgress = clamped) }
                        onProgress(clamped)
                    }
                }
            }
            clearPendingOnFinish = true
            _state.update { it.copy(activeVideoUploadCancelable = false, videoUploadProgress = 1f) }
            clearVideoDraft(deleteFile = true)
            refreshAfterCapture(initial.slug)
            OpOutcome.Ok
        } catch (e: CancellationException) {
            if (discardServerSessionOnCancel) {
                pendingUploadStore.clear(deleteFile = true)
                _state.update { it.copy(pendingVideoUpload = null) }
                if (videoUploadJob === currentCoroutineContext().job) {
                    onResult(OpOutcome.Failure("UPLOAD_CANCELLED", 0, null, null))
                }
            }
            throw e
        } catch (e: ApiException) {
            if (e.isSessionUnauthorized()) {
                handleUnauthorized()
                return
            }
            recordRateLimitIfNeeded(e)
            e.toOutcome()
        } finally {
            if (clearPendingOnFinish) {
                pendingUploadStore.clear(deleteFile = true)
                _state.update { it.copy(pendingVideoUpload = null) }
            }
            if (deleteVideoAfterUpload && _state.value.pendingVideoUpload?.filePath != file.absolutePath) {
                file.delete()
            }
            deleteVideoAfterUpload = false
            activeVideoUploadFile = null
            _state.update {
                it.copy(
                    uploadingVideo = false,
                    videoUploadProgress = 0f,
                    activeVideoUploadCancelable = false
                )
            }
        }
        onResult(outcome)
    }

    /** Cancela una subida de vídeo en curso y descarta su sesión en el servidor y en disco. */
    fun cancelVideoUpload() {
        if (!_state.value.activeVideoUploadCancelable) return
        discardServerSessionOnCancel = true
        _state.update { it.copy(activeVideoUploadCancelable = false) }
        videoUploadJob?.cancel()
    }

    /** Descarta una subida pendiente pausada (envía `DELETE /uploads/{id}` y limpia disco). */
    fun discardPendingVideoUpload() {
        if (_state.value.uploadingVideo) {
            cancelVideoUpload()
            return
        }
        val pending = _state.value.pendingVideoUpload ?: return
        pendingUploadStore.clear(deleteFile = true)
        _state.update { it.copy(pendingVideoUpload = null) }
        val subidaId = pending.subidaId ?: return
        viewModelScope.launch {
            runCatching { api.discardUpload(apiUrl, subidaId) }
        }
    }

    /** Guarda el lugar muggle de un personaje mediante `PUT /characters/{slug}/location`. */
    fun saveLocation(
        slug: String,
        latitud: Double,
        longitud: Double,
        nombreLugar: String,
        onResult: (OpOutcome) -> Unit
    ) {
        if (locationSaveJob?.isCompleted == false) {
            onResult(OpOutcome.Failure("UPLOAD_IN_PROGRESS", 0, null, null))
            return
        }
        remainingRateLimitSeconds()?.let { wait ->
            onResult(OpOutcome.Failure("RATE_LIMITED", 429, null, null, wait))
            return
        }
        _state.update { it.copy(savingLocation = true) }
        locationSaveJob = viewModelScope.launch {
            val outcome = try {
                api.putLocation(apiUrl, slug, latitud, longitud, nombreLugar)
                saveGpsDraft(null)
                refreshAfterCapture(slug)
                OpOutcome.Ok
            } catch (e: ApiException) {
                if (e.isSessionUnauthorized()) {
                    handleUnauthorized()
                    return@launch
                }
                recordRateLimitIfNeeded(e)
                e.toOutcome()
            } finally {
                _state.update { it.copy(savingLocation = false) }
            }
            onResult(outcome)
        }
    }

    /** Consulta el estado del servicio (`GET /health`) con enfriamiento frente a pulsaciones repetidas. */
    fun checkHealth() {
        val now = nowMs()
        if (_state.value.checkingHealth) return
        if (lastHealthCheckMs != 0L && now - lastHealthCheckMs < HEALTH_COOLDOWN_MS) return
        remainingRateLimitSeconds()?.let { wait ->
            _state.update {
                it.copy(checkingHealth = false, health = null, healthError = rateLimitAppError(wait))
            }
            return
        }
        lastHealthCheckMs = now
        healthJob?.cancel()
        healthJob = viewModelScope.launch {
            _state.update { it.copy(checkingHealth = true, health = null, healthError = null) }
            try {
                val health = api.health(apiUrl)
                _state.update { it.copy(checkingHealth = false, health = health, healthError = null) }
            } catch (e: ApiException) {
                recordRateLimitIfNeeded(e)
                _state.update { it.copy(checkingHealth = false, healthError = e.toAppError()) }
            }
        }
    }

    /** Cierra la sesión local tras un 401 y conserva los borradores de la cuenta. */
    private fun handleUnauthorized() {
        cancelReadJobs()
        discardServerSessionOnCancel = false
        videoUploadJob?.cancel()
        val previousAccount = _state.value.activeAccount
        if (previousAccount != null) {
            lastExpiredAccount = previousAccount
        }
        settingsStore.clearSession()
        pickerQuery = null
        lastPickerFailureMs = 0L
        lastDetailSlug = null
        lastDetailFetchMs = 0L
        _state.update { current ->
            current.copy(
                isAuthenticated = false,
                activeAccount = null,
                activeRole = null,
                isTokenEncrypted = false,
                loggingIn = false,
                loggingOut = false,
                loginError = null,
                sessionExpiredNotice = true,
                authEpoch = current.authEpoch + 1,
                characters = emptyList(),
                total = 0,
                loading = false,
                loadingMore = false,
                refreshing = false,
                error = null,
                detail = null,
                detailLoading = false,
                detailError = null,
                pickerCharacters = emptyList(),
                pickerLoading = false,
                uploadingPortrait = false,
                uploadingVideo = false,
                videoUploadProgress = 0f,
                activeVideoUploadCancelable = false,
                savingLocation = false
            )
        }
    }

    /** Cancela las lecturas en curso. */
    private fun cancelReadJobs() {
        searchJob?.cancel()
        listJob?.cancel()
        pickerJob?.cancel()
        detailJob?.cancel()
        healthJob?.cancel()
    }

    /** Vacía los borradores en memoria y, si se pide, borra sus archivos. */
    private fun clearInMemoryDrafts(deleteFiles: Boolean) {
        val current = _state.value
        if (deleteFiles) {
            current.portraitDraft?.filePath?.let { File(it).delete() }
            current.videoDraft?.filePath?.let { path ->
                if (current.pendingVideoUpload?.filePath != path) File(path).delete()
            }
        }
        _state.update { it.copy(portraitDraft = null, videoDraft = null, gpsDraft = null) }
    }

    /** Recarga la ficha después de guardar una foto, un vídeo o un lugar. */
    private suspend fun refreshAfterCapture(slug: String) {
        val fetched = try {
            api.getCharacter(apiUrl, slug)
        } catch (e: ApiException) {
            if (e.isSessionUnauthorized()) {
                handleUnauthorized()
                return
            }
            recordRateLimitIfNeeded(e)
            return
        }
        val personaje = fetched.withRetratoVersion()
        lastDetailSlug = slug
        lastDetailFetchMs = nowMs()
        _state.update { st ->
            st.copy(
                detail = if (st.detail?.slug == slug) personaje else st.detail,
                characters = st.characters.map { if (it.slug == slug) personaje else it },
                pickerCharacters = st.pickerCharacters.map { if (it.slug == slug) personaje else it }
            )
        }
    }

    /** Indica si el servidor ha rechazado la sesión. */
    private fun ApiException.isSessionUnauthorized(): Boolean =
        httpStatus == 401 || code == "UNAUTHORIZED"

    /** Aplica la última versión conocida del retrato para no mostrar el anterior. */
    private fun Personaje.withRetratoVersion(): Personaje =
        retratoVersions[slug]?.let { copy(retratoSha256 = it) } ?: this

    /** Anota hasta cuándo hay que esperar si el servidor limita las peticiones. */
    private fun recordRateLimitIfNeeded(e: ApiException) {
        if (e.httpStatus == 429 || e.code == "RATE_LIMITED") {
            val seconds = (e.retryAfterSeconds ?: 15).coerceIn(2, AnuarioApi.MAX_RATE_LIMIT_SECONDS)
            rateLimitedUntilMs = maxOf(rateLimitedUntilMs, nowMs() + seconds * 1000L)
        }
    }

    /** Segundos que faltan para volver a pedir datos, o `null` si ya se puede. */
    private fun remainingRateLimitSeconds(): Int? {
        val diff = rateLimitedUntilMs - nowMs()
        if (diff <= 0L) return null
        return ceil(diff / 1000.0).toInt().coerceAtLeast(1)
    }

    /** Error que se muestra mientras dura el límite de peticiones. */
    private fun rateLimitAppError(seconds: Int) = AppError(
        code = "RATE_LIMITED",
        httpStatus = 429,
        requestId = null,
        serverMessage = null,
        retryAfterSeconds = seconds
    )

    /** Quita los caracteres de control de la búsqueda y limita su longitud. */
    private fun sanitizeQuery(raw: String): String =
        raw.filter { !it.isISOControl() }.take(AnuarioApi.MAX_QUERY_LENGTH)

    /** Reloj monótono en milisegundos: no cambia si se ajusta la hora. */
    private fun nowMs(): Long = System.nanoTime() / 1_000_000L

    /** Convierte el error de la API en el que muestran las pantallas. */
    private fun ApiException.toAppError() =
        AppError(code, httpStatus, requestId, message, retryAfterSeconds)

    /** Convierte el error de la API en el resultado fallido de una operación. */
    private fun ApiException.toOutcome() =
        OpOutcome.Failure(code, httpStatus, requestId, message, retryAfterSeconds)

    companion object {
        const val HOUSE_NONE = HouseFilter.NONE
        private const val SEARCH_DEBOUNCE_MS = 300L
        private const val REFRESH_COOLDOWN_MS = 1_200L
        private const val HEALTH_COOLDOWN_MS = 2_000L
        private const val DETAIL_FRESHNESS_MS = 2_500L
        private const val PICKER_ERROR_COOLDOWN_MS = 3_000L
        private const val HOUSE_SCAN_BATCH = 4
    }
}
