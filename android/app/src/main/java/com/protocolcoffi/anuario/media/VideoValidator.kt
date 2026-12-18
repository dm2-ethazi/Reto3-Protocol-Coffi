package com.protocolcoffi.anuario.media

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.util.Locale

/** Valida duración (≤ 60 s), tamaño (≤ 200 MB) y pista de vídeo antes de subir clips MP4. */
object VideoValidator {
    const val MAX_DURATION_MS = 60_000L
    const val MAX_DURATION_TOLERANCE_MS = MAX_DURATION_MS
    const val MAX_ORIGINAL_BYTES = 200L * 1024L * 1024L
    private const val MIN_FREE_STORAGE_BYTES = 32L * 1024L * 1024L

    /** Metadatos de un vídeo local ya comprobado y listo para enviarse. */
    data class ValidatedVideo(
        val file: File,
        val durationS: Int,
        val bytes: Long,
        val megabytes: String,
        val displayName: String
    )

    /** Resultado de validar o importar un vídeo desde cámara o galería. */
    sealed interface Result {
        /** El vídeo cumple los límites. */
        data class Ok(val video: ValidatedVideo) : Result
        /** El vídeo dura demasiado. */
        data class TooLong(val durationS: Int) : Result
        /** El vídeo ocupa demasiado. */
        data class TooLarge(val megabytes: String) : Result
        /** El vídeo no se puede leer. */
        data class Unreadable(val message: String) : Result
    }

    /** Resultado de comprobar los límites. */
    internal enum class ValidationStatus { OK, TOO_LONG, TOO_LARGE, UNREADABLE }

    /** Comprueba duración y tamaño. */
    internal fun validateMetrics(durationMs: Long, bytes: Long): ValidationStatus = when {
        bytes > MAX_ORIGINAL_BYTES -> ValidationStatus.TOO_LARGE
        durationMs <= 0 || bytes <= 0 -> ValidationStatus.UNREADABLE
        durationMs > MAX_DURATION_TOLERANCE_MS -> ValidationStatus.TOO_LONG
        else -> ValidationStatus.OK
    }

    /** Inspecciona un archivo local de vídeo con [MediaMetadataRetriever]. */
    fun validateLocalFile(file: File, displayName: String? = null): Result = try {
        inspect(file, displayName)
    } catch (_: Exception) {
        unreadable()
    }

    /** Comprueba tamaño, formato y duración del archivo de vídeo. */
    private fun inspect(file: File, displayName: String?): Result {
        if (!file.isFile) return unreadable()
        val bytes = file.length()
        if (bytes > MAX_ORIGINAL_BYTES) return Result.TooLarge(formatMegabytes(bytes))
        if (bytes <= 0) return unreadable()

        val retriever = MediaMetadataRetriever()
        val durationMs = try {
            retriever.setDataSource(file.absolutePath)
            if (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) != "yes") {
                return unreadable()
            }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: return unreadable()
        } finally {
            retriever.release()
        }
        val durationS = ((durationMs.coerceAtLeast(1) - 1) / 1000 + 1)
            .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return when (validateMetrics(durationMs, bytes)) {
            ValidationStatus.OK -> Result.Ok(
                ValidatedVideo(file, durationS, bytes, formatMegabytes(bytes),
                    displayName?.takeIf { it.isNotBlank() } ?: file.name)
            )
            ValidationStatus.TOO_LONG -> Result.TooLong(durationS)
            ValidationStatus.TOO_LARGE -> Result.TooLarge(formatMegabytes(bytes))
            ValidationStatus.UNREADABLE -> unreadable()
        }
    }

    /** Copia y lee el vídeo en el hilo del llamante. Usar Dispatchers.IO desde la UI. */
    suspend fun importFromUri(
        context: Context,
        uri: Uri,
        displayName: String? = null
    ): Result {
        var output: File? = null
        var keep = false
        try {
            // Rechaza vídeos de > 200 MB antes de copiar un solo byte a caché.
            val declaredSize = queryUriSize(context, uri)
            if (declaredSize != null && declaredSize > MAX_ORIGINAL_BYTES) {
                return Result.TooLarge(formatMegabytes(declaredSize))
            }

            val directory = File(context.cacheDir, "videos").apply { mkdirs() }

            val requiredSpace = (declaredSize ?: (64L * 1024L * 1024L)) + MIN_FREE_STORAGE_BYTES
            if (directory.usableSpace < requiredSpace) {
                return unreadable()
            }

            val file = File.createTempFile("video_gallery_${System.currentTimeMillis()}_", ".mp4", directory)
            output = file
            val input = context.contentResolver.openInputStream(uri) ?: return unreadable()
            val importContext = currentCoroutineContext()
            input.use {
                file.outputStream().buffered().use { stream ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var bytes = 0L
                    while (true) {
                        importContext.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        bytes += count
                        if (bytes > MAX_ORIGINAL_BYTES) return Result.TooLarge(formatMegabytes(bytes))
                        stream.write(buffer, 0, count)
                    }
                }
            }
            return validateLocalFile(file, displayName).also { keep = it is Result.Ok }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return unreadable()
        } finally {
            if (!keep) output?.delete()
        }
    }


    /** Tamaño del contenido elegido, si el proveedor lo informa. */
    private fun queryUriSize(context: Context, uri: Uri): Long? = runCatching {
        if (uri.scheme == "file") {
            return@runCatching uri.path?.let { File(it).takeIf(File::isFile)?.length() }
        }
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (index >= 0 && !cursor.isNull(index)) cursor.getLong(index) else null
            } else null
        }
    }.getOrNull()

    /** Tamaño en megabytes para mostrar. */
    fun formatMegabytes(bytes: Long): String =
        String.format(Locale.US, "%.1f", bytes / 1048576.0)

    /** Duración en minutos y segundos para mostrar. */
    fun formatClock(seconds: Int): String {
        val elapsed = seconds.coerceAtLeast(0)
        return String.format(Locale.US, "%02d:%02d", elapsed / 60, elapsed % 60)
    }

    /** Resultado común para un vídeo que no se puede leer. */
    private fun unreadable() = Result.Unreadable("No se pudo leer el vídeo")
}
