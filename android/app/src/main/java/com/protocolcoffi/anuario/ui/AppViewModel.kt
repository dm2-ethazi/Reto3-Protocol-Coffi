package com.protocolcoffi.anuario.ui

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.protocolcoffi.anuario.data.AnuarioApi
import com.protocolcoffi.anuario.data.ApiException
import com.protocolcoffi.anuario.data.MediaUrls
import com.protocolcoffi.anuario.data.Personaje
import com.protocolcoffi.anuario.data.SettingsStore
import com.protocolcoffi.anuario.ui.state.AppError
import com.protocolcoffi.anuario.ui.state.AppState
import com.protocolcoffi.anuario.ui.state.OpOutcome
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

/**
 * Fuente única de verdad de la app.
 *
 * Mantiene el estado del listado, la ficha seleccionada, la comprobación de `/health` y los
 * ajustes de conexión. Toda la red se ejecuta en [viewModelScope] y cada petición nueva
 * cancela la anterior para que una respuesta lenta no sobrescriba una búsqueda más reciente.
 */
class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = SettingsStore(application)
    private val api = AnuarioApi()

    private val _state = MutableStateFlow(
        AppState(
            apiUrl = settingsStore.apiUrl,
            token = settingsStore.token,
            language = settingsStore.language
        )
    )
    val state: StateFlow<AppState> = _state.asStateFlow()

    private var searchJob: Job? = null
    private var listJob: Job? = null
    private var detailJob: Job? = null

    /**
     * `sha256` del último retrato subido por esta sesión, por slug.
     *
     * La ficha del contrato no devuelve el hash del retrato, así que se conserva aquí para
     * que Coil no reutilice la imagen anterior con la misma URL `/media/retrato`.
     */
    private val retratoVersions = mutableMapOf<String, String>()

    init {
        MediaUrls.baseUrl = settingsStore.apiUrl
        loadCharacters()
    }

    /**
     * Carga el listado del anuario.
     *
     * @param append `true` para pedir la página siguiente y añadirla a las tarjetas ya visibles.
     */
    fun loadCharacters(append: Boolean = false) {
        val snapshot = _state.value
        listJob?.cancel()
        listJob = viewModelScope.launch {
            _state.update { it.copy(loading = true, loadingMore = append, error = null) }
            try {
                val nextPage = if (append) snapshot.page + 1 else 1
                val houseParam = snapshot.house?.takeIf { it != HOUSE_NONE }
                val page = api.listCharacters(
                    baseUrl = snapshot.apiUrl,
                    query = snapshot.query,
                    house = houseParam,
                    page = nextPage,
                    size = AppState.PAGE_SIZE
                )
                val incoming = if (snapshot.house == HOUSE_NONE) {
                    page.items.filter { it.casa == null }
                } else {
                    page.items
                }
                _state.update { current ->
                    val merged = if (append) {
                        (current.characters + incoming).distinctBy { it.slug }
                    } else {
                        incoming
                    }
                    current.copy(
                        characters = merged,
                        total = page.total,
                        page = nextPage,
                        size = page.size,
                        loading = false,
                        loadingMore = false,
                        error = null,
                        selectedSlug = current.selectedSlug
                            ?.takeIf { slug -> merged.any { it.slug == slug } }
                            ?: merged.firstOrNull()?.slug
                    )
                }
            } catch (e: ApiException) {
                _state.update {
                    it.copy(loading = false, loadingMore = false, error = e.toAppError())
                }
            }
        }
    }

    /** Pide la página siguiente del listado actual. */
    fun loadMore() {
        if (_state.value.loading || _state.value.loadingMore || !_state.value.hasMore) return
        loadCharacters(append = true)
    }

    /** Búsqueda con retardo de 300 ms para no lanzar una petición por pulsación. */
    fun setQuery(value: String) {
        _state.update { it.copy(query = value) }
        searchJob?.cancel()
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

    /** Abre la ficha y refresca sus datos desde la API. */
    fun openDetail(slug: String) {
        _state.update { st ->
            st.copy(
                selectedSlug = slug,
                detail = st.detail?.takeIf { it.slug == slug }
                    ?: st.characters.firstOrNull { it.slug == slug },
                detailLoading = true,
                detailError = null
            )
        }
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            try {
                val personaje = api.getCharacter(_state.value.apiUrl, slug).withRetratoVersion()
                _state.update { it.copy(detail = personaje, detailLoading = false) }
            } catch (e: ApiException) {
                _state.update { it.copy(detailLoading = false, detailError = e.toAppError()) }
            }
        }
    }

    /** Guarda URL y token y vuelve a consultar el anuario con la nueva conexión. */
    fun saveSettings(apiUrl: String, token: String) {
        settingsStore.apiUrl = apiUrl
        settingsStore.token = token
        MediaUrls.baseUrl = settingsStore.apiUrl
        _state.update {
            it.copy(
                apiUrl = settingsStore.apiUrl,
                token = settingsStore.token,
                health = null,
                healthError = null
            )
        }
        loadCharacters()
    }

    /** Cambia el idioma de la interfaz en caliente (AppCompat per-app locales). */
    fun setLanguage(language: String) {
        settingsStore.language = language
        _state.update { it.copy(language = language) }
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(language))
    }

    /**
     * Sube el autorretrato indicando en el contrato si viene de cámara o de galería.
     *
     * @param origen `camara` o `galeria` (`?origen=` de `PUT /characters/{slug}/portrait`).
     */
    fun uploadPortrait(
        slug: String,
        file: File,
        mime: String,
        origen: String?,
        onResult: (OpOutcome) -> Unit
    ) {
        viewModelScope.launch {
            val outcome = try {
                val result = api.uploadPortrait(_state.value.apiUrl, slug, file, mime, origen)
                result.sha256?.let { retratoVersions[slug] = it }
                refreshAfterCapture(slug)
                OpOutcome.Ok
            } catch (e: ApiException) {
                e.toOutcome()
            }
            onResult(outcome)
        }
    }

    /**
     * Sube el vídeo con la sesión reanudable de 5 MB por trozo.
     *
     * @param onProgress fracción `0..1` ya confirmada por el servidor.
     */
    fun uploadVideo(
        slug: String,
        file: File,
        onProgress: (Float) -> Unit = {},
        onResult: (OpOutcome) -> Unit
    ) {
        viewModelScope.launch {
            val outcome = try {
                api.uploadVideo(_state.value.apiUrl, slug, file, onProgress)
                refreshAfterCapture(slug)
                OpOutcome.Ok
            } catch (e: ApiException) {
                e.toOutcome()
            }
            onResult(outcome)
        }
    }

    fun saveLocation(
        slug: String,
        latitud: Double,
        longitud: Double,
        nombreLugar: String,
        onResult: (OpOutcome) -> Unit
    ) {
        viewModelScope.launch {
            val outcome = try {
                api.putLocation(_state.value.apiUrl, slug, latitud, longitud, nombreLugar)
                refreshAfterCapture(slug)
                OpOutcome.Ok
            } catch (e: ApiException) {
                e.toOutcome()
            }
            onResult(outcome)
        }
    }

    /** Consulta `GET /health` (fuera de `/api/v1`) y expone estado y capas. */
    fun checkHealth() {
        viewModelScope.launch {
            _state.update { it.copy(checkingHealth = true, health = null, healthError = null) }
            try {
                val health = api.health(_state.value.apiUrl)
                _state.update { it.copy(checkingHealth = false, health = health) }
            } catch (e: ApiException) {
                val detail = buildString {
                    append(e.code)
                    if (e.httpStatus > 0) append(" (").append(e.httpStatus).append(')')
                }
                _state.update { it.copy(checkingHealth = false, healthError = detail) }
            }
        }
    }

    /**
     * Refresca la ficha tras una escritura para que el nuevo retrato, vídeo o ubicación
     * aparezcan sin reiniciar la app.
     */
    private suspend fun refreshAfterCapture(slug: String) {
        runCatching { api.getCharacter(_state.value.apiUrl, slug) }
            .onSuccess { fetched ->
                val personaje = fetched.withRetratoVersion()
                _state.update { st ->
                    st.copy(
                        detail = if (st.detail?.slug == slug) personaje else st.detail,
                        characters = st.characters.map { if (it.slug == slug) personaje else it }
                    )
                }
            }
    }

    /** Aplica el `sha256` del retrato subido para versionar la caché de Coil. */
    private fun Personaje.withRetratoVersion(): Personaje =
        retratoVersions[slug]?.let { copy(retratoSha256 = it) } ?: this

    private fun ApiException.toAppError() = AppError(code, httpStatus, requestId, message)

    private fun ApiException.toOutcome() = OpOutcome.Failure(code, httpStatus, requestId, message)

    companion object {
        const val HOUSE_NONE = "NONE"
        private const val SEARCH_DEBOUNCE_MS = 300L
    }
}
