package com.protocolcoffi.anuario.ui

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.protocolcoffi.anuario.data.ApiHttp
import com.protocolcoffi.anuario.data.AnuarioApi
import com.protocolcoffi.anuario.data.ApiException
import com.protocolcoffi.anuario.data.CharacterPage
import com.protocolcoffi.anuario.data.Personaje
import com.protocolcoffi.anuario.data.SettingsStore
import com.protocolcoffi.anuario.ui.i18n.AppLanguages
import com.protocolcoffi.anuario.ui.state.AppError
import com.protocolcoffi.anuario.ui.state.AppState
import com.protocolcoffi.anuario.ui.state.OpOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.ceil

/**
 * Fuente única de verdad de la app.
 *
 * Mantiene el estado del listado, la ficha seleccionada, la comprobación de estado del servidor,
 * las escrituras en curso (retrato, vídeo y ubicación) y los controles anti-abuso frente a
 * pulsaciones repetidas o respuestas HTTP 429.
 */
class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = SettingsStore(application)
    private val api = AnuarioApi()

    private val _state: MutableStateFlow<AppState>
    val state: StateFlow<AppState>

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

    @Volatile
    var activePortraitUploadFile: File? = null
        private set

    @Volatile
    var activeVideoUploadFile: File? = null
        private set

    private var lastRefreshMs: Long = 0L
    private var lastHealthCheckMs: Long = 0L
    private var lastDetailSlug: String? = null
    private var lastDetailFetchMs: Long = 0L
    private var rateLimitedUntilMs: Long = 0L
    private var lastHouseScanPage = emptyList<String>()

    /**
     * `sha256` del último retrato subido por esta sesión, por slug, para invalidar Coil.
     */
    private val retratoVersions = mutableMapOf<String, String>()

    init {
        val session = settingsStore.loadIntoSession()
        _state = MutableStateFlow(
            AppState(
                apiUrl = settingsStore.apiUrl,
                hasToken = session.hasToken,
                language = settingsStore.language,
                isTokenEncrypted = session.encrypted
            )
        )
        state = _state.asStateFlow()
        loadCharacters()
    }

    fun loadCharacters(append: Boolean = false, isRefresh: Boolean = false) {
        val snapshot = _state.value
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
                    baseUrl = snapshot.apiUrl,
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
                recordRateLimitIfNeeded(e)
                _state.update {
                    it.copy(loading = false, loadingMore = false, refreshing = false, error = e.toAppError())
                }
            }
        }
    }

    private data class HouseScan(val page: CharacterPage, val hasMore: Boolean)

    /** Busca «Sin casa» en lotes acotados y continúa a petición del usuario. */
    private suspend fun loadWithoutHouse(snapshot: AppState, append: Boolean): HouseScan {
        val matches = mutableListOf<Personaje>()
        var previous = if (append) lastHouseScanPage else emptyList()
        var lastPage = if (append) snapshot.page else 0
        var hasMore = true
        repeat(HOUSE_SCAN_BATCH) {
            if (!hasMore) return@repeat
            val nextPage = lastPage + 1
            val page = api.listCharacters(snapshot.apiUrl, snapshot.query, null, nextPage, AppState.PAGE_SIZE)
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

    fun loadMore() = loadCharacters(append = true)

    fun refreshCharacters() {
        val now = nowMs()
        if (_state.value.refreshing || now - lastRefreshMs < REFRESH_COOLDOWN_MS) return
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

    fun ensurePickerCharacters(query: String = "") {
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
                val page = api.listCharacters(_state.value.apiUrl, value, null, size = 100)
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
                val personaje = api.getCharacter(_state.value.apiUrl, slug).withRetratoVersion()
                lastDetailFetchMs = nowMs()
                _state.update { it.copy(detail = personaje, detailLoading = false, detailError = null) }
            } catch (e: ApiException) {
                recordRateLimitIfNeeded(e)
                _state.update { it.copy(detailLoading = false, detailError = e.toAppError()) }
            }
        }
    }

    /**
     * Guarda la URL del servidor y, solo si el usuario introdujo una clave nueva, sella la nueva
     * credencial en Android Keystore sin mostrar nunca la anterior.
     */
    fun saveSettings(apiUrl: String, newToken: String? = null): Boolean {
        val snapshot = _state.value
        if (snapshot.uploadingPortrait || snapshot.uploadingVideo || snapshot.savingLocation ||
            !SettingsStore.isValidBaseUrl(apiUrl) ||
            ApiHttp.token.takeIf { it.isNotEmpty() }?.let(apiUrl::contains) == true
        ) return false
        if (newToken != null && newToken.isNotBlank() && SettingsStore.sanitizeToken(newToken).isEmpty()) return false
        searchJob?.cancel()
        listJob?.cancel()
        pickerJob?.cancel()
        detailJob?.cancel()
        healthJob?.cancel()
        cancelVideoUpload()
        pickerQuery = null
        lastPickerFailureMs = 0L
        lastDetailSlug = null
        lastDetailFetchMs = 0L
        if (SettingsStore.credentialOrigin(apiUrl) != SettingsStore.credentialOrigin(snapshot.apiUrl)) {
            rateLimitedUntilMs = 0L
        }
        retratoVersions.clear()

        val session = settingsStore.saveConnection(apiUrl, newToken)

        _state.update {
            it.copy(
                apiUrl = settingsStore.apiUrl,
                hasToken = session.hasToken,
                authEpoch = it.authEpoch + 1,
                isTokenEncrypted = session.encrypted,
                characters = emptyList(),
                total = 0,
                selectedSlug = null,
                detail = null,
                detailLoading = false,
                detailError = null,
                pickerCharacters = emptyList(),
                pickerLoading = false,
                health = null,
                healthError = null,
                checkingHealth = false
            )
        }
        loadCharacters()
        return true
    }

    /** Cambia el idioma de la interfaz en caliente (AppCompat per-app locales). */
    fun setLanguage(language: String) {
        val normalized = AppLanguages.normalize(language)
        if (_state.value.language == normalized) return
        settingsStore.language = normalized
        _state.update { it.copy(language = normalized) }
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(normalized))
    }

    /**
     * Sube el autorretrato evitando envíos duplicados concurrentes y protegiendo el archivo activo.
     */
    fun releasePortraitDraft(file: File) {
        if (activePortraitUploadFile == file) deletePortraitAfterUpload = true else file.delete()
    }

    fun releaseVideoDraft(file: File) {
        if (activeVideoUploadFile == file) deleteVideoAfterUpload = true else file.delete()
    }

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
                val result = api.uploadPortrait(_state.value.apiUrl, slug, file, mime, origen)
                result.sha256?.let { retratoVersions[slug] = it }
                refreshAfterCapture(slug)
                OpOutcome.Ok
            } catch (e: ApiException) {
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
     * Sube el vídeo con sesión reanudable conservando el progreso en [AppState] al cambiar de pestaña.
     */
    fun uploadVideo(
        slug: String,
        file: File,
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
        activeVideoUploadFile = file
        _state.update {
            it.copy(
                uploadingVideo = true,
                videoUploadProgress = 0f,
                activeVideoUploadCancelable = true
            )
        }
        videoUploadJob = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val uploadJob = currentCoroutineContext().job
            val outcome = try {
                api.uploadVideo(_state.value.apiUrl, slug, file) { fraction ->
                    val clamped = fraction.coerceIn(0f, 1f)
                    viewModelScope.launch {
                        if (uploadJob.isActive) {
                            _state.update { it.copy(videoUploadProgress = clamped) }
                            onProgress(clamped)
                        }
                    }
                }
                _state.update { it.copy(activeVideoUploadCancelable = false, videoUploadProgress = 1f) }
                refreshAfterCapture(slug)
                OpOutcome.Ok
            } catch (e: CancellationException) {
                if (videoUploadJob === currentCoroutineContext().job) {
                    onResult(OpOutcome.Failure("UPLOAD_CANCELLED", 0, null, null))
                }
                throw e
            } catch (e: ApiException) {
                recordRateLimitIfNeeded(e)
                e.toOutcome()
            } finally {
                if (deleteVideoAfterUpload) file.delete()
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
    }

    fun cancelVideoUpload() {
        if (!_state.value.activeVideoUploadCancelable) return
        _state.update { it.copy(activeVideoUploadCancelable = false) }
        videoUploadJob?.cancel()
    }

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
                api.putLocation(_state.value.apiUrl, slug, latitud, longitud, nombreLugar)
                refreshAfterCapture(slug)
                OpOutcome.Ok
            } catch (e: ApiException) {
                recordRateLimitIfNeeded(e)
                e.toOutcome()
            } finally {
                _state.update { it.copy(savingLocation = false) }
            }
            onResult(outcome)
        }
    }

    /** Consulta el estado del servicio con enfriamiento para evitar spam de comprobaciones. */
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
                val health = api.health(_state.value.apiUrl)
                _state.update { it.copy(checkingHealth = false, health = health, healthError = null) }
            } catch (e: ApiException) {
                recordRateLimitIfNeeded(e)
                _state.update { it.copy(checkingHealth = false, healthError = e.toAppError()) }
            }
        }
    }

    private suspend fun refreshAfterCapture(slug: String) {
        val fetched = try {
            api.getCharacter(_state.value.apiUrl, slug)
        } catch (e: ApiException) {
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

    private fun Personaje.withRetratoVersion(): Personaje =
        retratoVersions[slug]?.let { copy(retratoSha256 = it) } ?: this

    private fun recordRateLimitIfNeeded(e: ApiException) {
        if (e.httpStatus == 429 || e.code == "RATE_LIMITED") {
            val seconds = (e.retryAfterSeconds ?: 15).coerceIn(2, AnuarioApi.MAX_RATE_LIMIT_SECONDS)
            rateLimitedUntilMs = maxOf(rateLimitedUntilMs, nowMs() + seconds * 1000L)
        }
    }

    private fun remainingRateLimitSeconds(): Int? {
        val diff = rateLimitedUntilMs - nowMs()
        if (diff <= 0L) return null
        return ceil(diff / 1000.0).toInt().coerceAtLeast(1)
    }

    private fun rateLimitAppError(seconds: Int) = AppError(
        code = "RATE_LIMITED",
        httpStatus = 429,
        requestId = null,
        serverMessage = null,
        retryAfterSeconds = seconds
    )

    private fun sanitizeQuery(raw: String): String =
        raw.filter { !it.isISOControl() }.take(AnuarioApi.MAX_QUERY_LENGTH)

    private fun nowMs(): Long = System.nanoTime() / 1_000_000L

    private fun ApiException.toAppError() =
        AppError(code, httpStatus, requestId, message, retryAfterSeconds)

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
