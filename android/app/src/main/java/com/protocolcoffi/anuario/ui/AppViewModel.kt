package com.protocolcoffi.anuario.ui

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.protocolcoffi.anuario.data.AnuarioApi
import com.protocolcoffi.anuario.data.ApiException
import com.protocolcoffi.anuario.data.Health
import com.protocolcoffi.anuario.data.Personaje
import com.protocolcoffi.anuario.data.SettingsStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class AppError(
    val code: String,
    val httpStatus: Int,
    val requestId: String?,
    val serverMessage: String?
)

data class AppState(
    val apiUrl: String = SettingsStore.DEFAULT_API_URL,
    val token: String = "",
    val language: String = "es",
    val characters: List<Personaje> = emptyList(),
    val total: Int = 0,
    val page: Int = 1,
    val size: Int = 25,
    val query: String = "",
    val house: String? = null,
    val loading: Boolean = false,
    val error: AppError? = null,
    val selectedSlug: String? = null,
    val detail: Personaje? = null,
    val detailLoading: Boolean = false,
    val detailError: AppError? = null,
    val health: Health? = null,
    val healthError: String? = null,
    val checkingHealth: Boolean = false
)

sealed interface OpOutcome {
    data object Ok : OpOutcome
    data class Failure(
        val code: String,
        val httpStatus: Int,
        val requestId: String?,
        val serverMessage: String?
    ) : OpOutcome
}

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

    init {
        MediaUrls.baseUrl = settingsStore.apiUrl
        loadCharacters()
    }

    fun loadCharacters() {
        val snapshot = _state.value
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val houseParam = snapshot.house?.takeIf { it != HOUSE_NONE }
                val page = api.listCharacters(snapshot.apiUrl, snapshot.query, houseParam)
                val items = if (snapshot.house == HOUSE_NONE) {
                    page.items.filter { it.casa == null }
                } else {
                    page.items
                }
                _state.update {
                    it.copy(
                        characters = items,
                        total = page.total,
                        page = page.page,
                        size = page.size,
                        loading = false,
                        error = null,
                        selectedSlug = it.selectedSlug ?: items.firstOrNull()?.slug
                    )
                }
            } catch (e: ApiException) {
                _state.update {
                    it.copy(loading = false, error = e.toAppError())
                }
            }
        }
    }

    fun setQuery(value: String) {
        _state.update { it.copy(query = value) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(300)
            loadCharacters()
        }
    }

    fun setHouse(house: String?) {
        _state.update { it.copy(house = house) }
        searchJob?.cancel()
        loadCharacters()
    }

    fun selectCharacter(slug: String) {
        _state.update { it.copy(selectedSlug = slug) }
    }

    fun openDetail(slug: String) {
        _state.update { st ->
            st.copy(
                selectedSlug = slug,
                detail = st.detail?.takeIf { it.slug == slug } ?: st.characters.firstOrNull { it.slug == slug },
                detailLoading = true,
                detailError = null
            )
        }
        viewModelScope.launch {
            try {
                val personaje = api.getCharacter(_state.value.apiUrl, slug)
                _state.update { it.copy(detail = personaje, detailLoading = false) }
            } catch (e: ApiException) {
                _state.update { it.copy(detailLoading = false, detailError = e.toAppError()) }
            }
        }
    }

    fun saveSettings(apiUrl: String, token: String) {
        settingsStore.apiUrl = apiUrl
        settingsStore.token = token
        MediaUrls.baseUrl = settingsStore.apiUrl
        _state.update { it.copy(apiUrl = settingsStore.apiUrl, token = settingsStore.token) }
        loadCharacters()
    }

    fun setLanguage(language: String) {
        settingsStore.language = language
        _state.update { it.copy(language = language) }
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(language))
    }

    fun uploadPortrait(
        slug: String,
        file: File,
        mime: String,
        origen: String,
        onResult: (OpOutcome) -> Unit
    ) {
        viewModelScope.launch {
            val outcome = try {
                api.uploadPortrait(_state.value.apiUrl, slug, file.readBytes(), mime)
                refreshAfterCapture(slug)
                OpOutcome.Ok
            } catch (e: ApiException) {
                e.toOutcome()
            }
            onResult(outcome)
        }
    }

    fun uploadVideo(slug: String, file: File, onResult: (OpOutcome) -> Unit) {
        viewModelScope.launch {
            val outcome = try {
                api.uploadVideo(_state.value.apiUrl, slug, file.readBytes())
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

    fun checkHealth() {
        viewModelScope.launch {
            _state.update { it.copy(checkingHealth = true, health = null, healthError = null) }
            try {
                val health = api.health(_state.value.apiUrl)
                _state.update { it.copy(checkingHealth = false, health = health) }
            } catch (e: ApiException) {
                _state.update {
                    it.copy(
                        checkingHealth = false,
                        healthError = "${e.code}${e.httpStatus.takeIf { status -> status > 0 }?.let { status -> " ($status)" } ?: ""}"
                    )
                }
            }
        }
    }

    fun mediaUrl(slug: String, tipo: String): String =
        MediaUrls.of(slug, tipo)

    private fun refreshAfterCapture(slug: String) {
        viewModelScope.launch {
            runCatching { api.getCharacter(_state.value.apiUrl, slug) }.onSuccess { personaje ->
                _state.update { st ->
                    st.copy(
                        detail = if (st.detail?.slug == slug) personaje else st.detail,
                        characters = st.characters.map { if (it.slug == slug) personaje else it }
                    )
                }
            }
        }
    }

    private fun ApiException.toAppError() = AppError(code, httpStatus, requestId, message)

    private fun ApiException.toOutcome() = OpOutcome.Failure(code, httpStatus, requestId, message)

    companion object {
        const val HOUSE_NONE = "NONE"
    }
}
