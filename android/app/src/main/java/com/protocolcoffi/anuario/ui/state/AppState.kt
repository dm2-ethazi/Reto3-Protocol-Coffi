package com.protocolcoffi.anuario.ui.state

import com.protocolcoffi.anuario.data.AnuarioApi
import com.protocolcoffi.anuario.data.Health
import com.protocolcoffi.anuario.data.Personaje
import com.protocolcoffi.anuario.data.SettingsStore

/**
 * Error de la API ya normalizado para la interfaz.
 *
 * La interfaz traduce cada error a mensajes comprensibles para el usuario final; solo muestra
 * una referencia discreta de soporte si el servidor incluye un `request_id` real.
 */
data class AppError(
    val code: String,
    val httpStatus: Int,
    val requestId: String?,
    val serverMessage: String?,
    val retryAfterSeconds: Int? = null
) {
    /** El backend ha rechazado la autenticación del cliente. */
    val isAuthError: Boolean get() = code == "UNAUTHORIZED" || httpStatus == 401 || httpStatus == 403

    /** No se ha podido llegar al backend (sin red, DNS, timeout, URL inválida…). */
    val isNetworkError: Boolean get() = code == "NETWORK_UNAVAILABLE"

    /** El servidor o el cliente limitaron temporalmente las solicitudes repetidas. */
    val isRateLimitError: Boolean get() = code == "RATE_LIMITED" || httpStatus == 429
}

/**
 * Estado inmutable que consumen todas las pantallas.
 *
 * Nunca contiene el token en claro: solo indicadores de estado (`hasToken`, `isTokenEncrypted`)
 * y un contador `authEpoch` para refrescar sesiones multimedia cuando cambian los ajustes.
 */
data class AppState(
    val apiUrl: String = SettingsStore.DEFAULT_API_URL,
    val hasToken: Boolean = false,
    val authEpoch: Int = 0,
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
    val healthError: AppError? = null,
    val checkingHealth: Boolean = false,
    val refreshing: Boolean = false,
    val pickerCharacters: List<Personaje> = emptyList(),
    val pickerLoading: Boolean = false,
    val isTokenEncrypted: Boolean = true,
    val uploadingPortrait: Boolean = false,
    val uploadingVideo: Boolean = false,
    val videoUploadProgress: Float = 0f,
    val activeVideoUploadCancelable: Boolean = false,
    val savingLocation: Boolean = false,
    val houseFilteredLocal: Boolean = false,
    val houseScanHasMore: Boolean = false
) {
    override fun toString(): String = "AppState(page=$page, total=$total, loading=$loading)"

    /** Quedan páginas por pedir en el listado actual. */
    val hasMore: Boolean get() = if (houseFilteredLocal) houseScanHasMore
        else page < AnuarioApi.MAX_PAGE_NUMBER && page.toLong() * size < total

    /** Personaje ya descargado con ese slug, esté en la ficha, el anuario o el selector. */
    fun personaje(slug: String): Personaje? = detail?.takeIf { it.slug == slug }
        ?: characters.firstOrNull { it.slug == slug }
        ?: pickerCharacters.firstOrNull { it.slug == slug }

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
        val serverMessage: String?,
        val retryAfterSeconds: Int? = null
    ) : OpOutcome
}
