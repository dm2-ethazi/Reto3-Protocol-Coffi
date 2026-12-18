package com.protocolcoffi.anuario.ui.state

import com.protocolcoffi.anuario.data.AnuarioApi
import com.protocolcoffi.anuario.data.Health
import com.protocolcoffi.anuario.data.PendingVideoUpload
import com.protocolcoffi.anuario.data.Personaje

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

    /** No se ha podido llegar al backend (sin red, DNS o tiempo de espera agotado). */
    val isNetworkError: Boolean get() = code == "NETWORK_UNAVAILABLE"

    /** El servidor o el cliente limitaron temporalmente las solicitudes repetidas. */
    val isRateLimitError: Boolean get() = code == "RATE_LIMITED" || httpStatus == 429
}

/** Borrador en memoria de autorretrato para conservarlo si la sesión caduca con 401. */
data class PortraitDraft(
    val slug: String?,
    val filePath: String,
    val name: String,
    val origin: String,
    val zoom: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f
)

/** Borrador en memoria de vídeo capturado antes de iniciar la subida. */
data class VideoDraft(
    val slug: String?,
    val filePath: String,
    val durationS: Int,
    val sizeBytes: Long
)

/** Borrador en memoria del formulario de ubicación muggle para conservarlo tras un 401. */
data class GpsDraft(
    val slug: String?,
    val latText: String,
    val lonText: String,
    val placeName: String,
    val userEdited: Boolean
)

/**
 * Estado inmutable que consumen todas las pantallas.
 *
 * Nunca contiene el token ni la contraseña en claro, ni expone la dirección del servidor: solo
 * indicadores de sesión (`isAuthenticated`, `activeAccount`, `isTokenEncrypted`) y un contador
 * `authEpoch` para invalidar medios al cambiar de sesión.
 */
data class AppState(
    val isAuthenticated: Boolean = false,
    val activeAccount: String? = null,
    val activeRole: String? = null,
    val isTokenEncrypted: Boolean = true,
    val loggingIn: Boolean = false,
    val loggingOut: Boolean = false,
    val loginError: AppError? = null,
    val sessionExpiredNotice: Boolean = false,
    val logoutEpoch: Int = 0,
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
    val uploadingPortrait: Boolean = false,
    val uploadingVideo: Boolean = false,
    val videoUploadProgress: Float = 0f,
    val activeVideoUploadCancelable: Boolean = false,
    val pendingVideoUpload: PendingVideoUpload? = null,
    val portraitDraft: PortraitDraft? = null,
    val videoDraft: VideoDraft? = null,
    val gpsDraft: GpsDraft? = null,
    val savingLocation: Boolean = false,
    val houseFilteredLocal: Boolean = false,
    val houseScanHasMore: Boolean = false
) {
    override fun toString(): String =
        "AppState(authenticated=$isAuthenticated, page=$page, total=$total, loading=$loading)"

    /** Quedan páginas por pedir en el listado actual. */
    val hasMore: Boolean
        get() = if (houseFilteredLocal) houseScanHasMore
        else page < AnuarioApi.MAX_PAGE_NUMBER && page.toLong() * size < total

    /** Indica si hay algún contenido local pendiente (foto, vídeo o ubicación) conservado. */
    val hasPendingCaptureContent: Boolean
        get() = pendingVideoUpload != null || portraitDraft != null || videoDraft != null ||
            (gpsDraft?.userEdited == true)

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
    /** La operación se completó correctamente en el servidor. */
    data object Ok : OpOutcome

    /** La operación falló con un código y estado HTTP normalizados. */
    data class Failure(
        val code: String,
        val httpStatus: Int,
        val requestId: String?,
        val serverMessage: String?,
        val retryAfterSeconds: Int? = null
    ) : OpOutcome
}
