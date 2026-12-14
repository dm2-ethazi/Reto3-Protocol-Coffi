package com.protocolcoffi.anuario.ui.state

import com.protocolcoffi.anuario.data.Health
import com.protocolcoffi.anuario.data.Personaje
import com.protocolcoffi.anuario.data.SettingsStore

/**
 * Error de la API ya normalizado para la interfaz.
 *
 * Conserva `code`, estado HTTP y `request_id` del contrato técnico v3.5 (§2.4) para que
 * cualquier pantalla muestre la misma traza sin volver a interpretar el JSON de error.
 */
data class AppError(
    val code: String,
    val httpStatus: Int,
    val requestId: String?,
    val serverMessage: String?
) {
    /** El backend ha rechazado la cabecera `Authorization: Bearer`. */
    val isAuthError: Boolean get() = code == "UNAUTHORIZED" || httpStatus == 401

    /** No se ha podido llegar al backend (sin red, DNS, timeout, URL inválida…). */
    val isNetworkError: Boolean get() = code == "NETWORK_UNAVAILABLE" || httpStatus == 0
}

/**
 * Estado inmutable que consumen todas las pantallas.
 *
 * Hay un único `AppState` para toda la app: la navegación vive en
 * [com.protocolcoffi.anuario.ui.navigation.AppNavigator] y el estado de cámara o GPS es local
 * a cada pantalla, de modo que cambiar de pestaña no arrastra recursos pesados.
 */
data class AppState(
    val apiUrl: String = SettingsStore.DEFAULT_API_URL,
    val token: String = "",
    val language: String = "es",
    val characters: List<Personaje> = emptyList(),
    val total: Int = 0,
    val page: Int = 1,
    val size: Int = PAGE_SIZE,
    val query: String = "",
    val house: String? = null,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: AppError? = null,
    val selectedSlug: String? = null,
    val detail: Personaje? = null,
    val detailLoading: Boolean = false,
    val detailError: AppError? = null,
    val health: Health? = null,
    val healthError: String? = null,
    val checkingHealth: Boolean = false,
    val refreshing: Boolean = false,
    val pickerCharacters: List<Personaje> = emptyList(),
    val pickerLoading: Boolean = false,
    val isTokenEncrypted: Boolean = true,
    val activeVideoUploadCancelable: Boolean = false,
    val houseFilteredLocal: Boolean = false
) {
    override fun toString(): String = "AppState(page=$page, total=$total, loading=$loading)"

    /** Quedan páginas por pedir en el listado actual. */
    val hasMore: Boolean get() = page.toLong() * size < total

    companion object {
        const val PAGE_SIZE = 25
    }
}

/** Resultado de una operación de escritura (subida o guardado) lanzada desde una pantalla. */
sealed interface OpOutcome {
    data object Ok : OpOutcome

    data class Failure(
        val code: String,
        val httpStatus: Int,
        val requestId: String?,
        val serverMessage: String?
    ) : OpOutcome
}
