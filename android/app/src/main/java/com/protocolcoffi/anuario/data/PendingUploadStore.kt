package com.protocolcoffi.anuario.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Metadatos de una subida de vídeo pendiente guardada en disco para reanudarla tras cortes
 * de red o reinicios de la app.
 */
data class PendingVideoUpload(
    val slug: String,
    val characterName: String?,
    val filePath: String,
    val fileSize: Long,
    val durationS: Int,
    val subidaId: String?,
    val chunkSize: Int,
    val uploadedBytes: Long,
    val ownerAccount: String? = null
) {
    /** Fracción `0..1` ya confirmada por el servidor. */
    val progress: Float
        get() = if (fileSize <= 0L) 0f else (uploadedBytes.toFloat() / fileSize.toFloat()).coerceIn(0f, 1f)
}

/**
 * Almacén persistente de subidas de vídeo reanudables.
 *
 * Copia el clip pendiente a un directorio interno fuera de la caché (`filesDir/pending_uploads`)
 * y guarda su referencia (`slug`, fichero, `subida_id`, progreso) en `SharedPreferences` excluidas
 * de las copias de seguridad de Android.
 */
class PendingUploadStore internal constructor(
    private val prefs: SharedPreferences,
    private val pendingDir: File
) {
    /** Crea el almacén usando las preferencias privadas y `filesDir/pending_uploads`. */
    constructor(context: Context) : this(
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
        pendingDir = File(context.applicationContext.filesDir, DIR_NAME)
    )

    /**
     * Asegura que [source] reside dentro del directorio persistente de subidas pendientes.
     *
     * Si ya se encuentra gestionado por este almacén, se reutiliza sin duplicarlo.
     */
    @Throws(IOException::class)
    fun prepareManagedFile(source: File): File {
        val canonicalDir = pendingDir.apply { mkdirs() }.canonicalFile
        val canonicalSource = source.canonicalFile
        if (canonicalSource.parentFile == canonicalDir && canonicalSource.isFile) {
            return canonicalSource
        }
        val target = File(canonicalDir, "video_${UUID.randomUUID()}.mp4")
        source.copyTo(target, overwrite = true)
        return target
    }

    /** Persiste la subida pendiente actual. */
    fun save(upload: PendingVideoUpload) {
        val json = JSONObject()
            .put("slug", upload.slug)
            .put("file_path", upload.filePath)
            .put("file_size", upload.fileSize)
            .put("duration_s", upload.durationS)
            .put("chunk_size", upload.chunkSize)
            .put("uploaded_bytes", upload.uploadedBytes.coerceIn(0L, upload.fileSize.coerceAtLeast(0L)))
            .apply {
                upload.characterName?.takeIf { it.isNotBlank() }?.let { put("character_name", it) }
                upload.subidaId?.takeIf { it.isNotBlank() }?.let { put("subida_id", it) }
                upload.ownerAccount?.takeIf { it.isNotBlank() }?.let { put("owner_account", it) }
            }
            .toString()
        prefs.edit().putString(KEY_PENDING_VIDEO, json).apply()
    }

    /** Actualiza el `subida_id`, el tamaño de trozo y los bytes confirmados de la subida guardada. */
    fun updateSession(subidaId: String, chunkSize: Int, uploadedBytes: Long = 0L): PendingVideoUpload? {
        val current = loadRaw() ?: return null
        val updated = current.copy(
            subidaId = subidaId,
            chunkSize = chunkSize,
            uploadedBytes = uploadedBytes.coerceIn(0L, current.fileSize.coerceAtLeast(0L))
        )
        save(updated)
        return updated
    }

    /** Actualiza los bytes confirmados de la subida guardada. */
    fun updateProgress(uploadedBytes: Long): PendingVideoUpload? {
        val current = loadRaw() ?: return null
        val updated = current.copy(
            uploadedBytes = uploadedBytes.coerceIn(0L, current.fileSize.coerceAtLeast(0L))
        )
        save(updated)
        return updated
    }

    /**
     * Carga la subida pendiente si el archivo sigue intacto y pertenece a [expectedAccount]
     * (cuando se indica una cuenta activa).
     */
    fun load(expectedAccount: String? = null): PendingVideoUpload? {
        val pending = loadRaw() ?: return null
        val file = File(pending.filePath)
        if (!file.isFile || file.length() <= 0L || file.length() != pending.fileSize) {
            clear(deleteFile = true)
            return null
        }
        if (!expectedAccount.isNullOrBlank() &&
            !pending.ownerAccount.isNullOrBlank() &&
            pending.ownerAccount != expectedAccount
        ) {
            return null
        }
        return pending
    }

    /** Limpia el registro guardado y borra el clip gestionado si [deleteFile] es `true`. */
    fun clear(deleteFile: Boolean = true) {
        val current = loadRaw()
        prefs.edit().remove(KEY_PENDING_VIDEO).apply()
        if (deleteFile && current != null) {
            deleteManagedFile(File(current.filePath))
        }
    }

    /** Elimina archivos huérfanos en `pending_uploads` que no correspondan a la subida activa. */
    fun cleanupOrphans() {
        if (!pendingDir.isDirectory) return
        val activeCanonical = loadRaw()?.filePath?.let { runCatching { File(it).canonicalFile }.getOrNull() }
        pendingDir.listFiles()?.forEach { file ->
            if (file.isFile) {
                val canonical = runCatching { file.canonicalFile }.getOrNull()
                if (canonical != activeCanonical) {
                    file.delete()
                }
            }
        }
    }

    /** Lee la subida guardada sin comprobar todavía si su archivo sigue disponible. */
    private fun loadRaw(): PendingVideoUpload? {
        val raw = prefs.getString(KEY_PENDING_VIDEO, null) ?: return null
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val slug = json.text("slug")?.takeIf(AnuarioApi::isValidPathSegment) ?: return null
        val filePath = json.text("file_path") ?: return null
        val fileSize = json.longNumber("file_size")?.takeIf { it > 0L } ?: return null
        val durationS = json.longNumber("duration_s")?.toInt()?.coerceAtLeast(0) ?: 0
        val chunkSize = json.longNumber("chunk_size")?.toInt()
            ?.coerceIn(AnuarioApi.MIN_CHUNK_BYTES, AnuarioApi.DEFAULT_CHUNK_BYTES)
            ?: AnuarioApi.DEFAULT_CHUNK_BYTES
        val uploadedBytes = (json.longNumber("uploaded_bytes") ?: 0L).coerceIn(0L, fileSize)
        return PendingVideoUpload(
            slug = slug,
            characterName = json.text("character_name"),
            filePath = filePath,
            fileSize = fileSize,
            durationS = durationS,
            subidaId = json.text("subida_id")?.takeIf(AnuarioApi::isValidPathSegment),
            chunkSize = chunkSize,
            uploadedBytes = uploadedBytes,
            ownerAccount = json.text("owner_account")
        )
    }

    /** Borra el archivo solo si está dentro de la carpeta de subidas pendientes. */
    private fun deleteManagedFile(file: File) {
        runCatching {
            val canonicalDir = pendingDir.canonicalFile
            val canonicalFile = file.canonicalFile
            if (canonicalFile.parentFile == canonicalDir && canonicalFile.isFile) {
                canonicalFile.delete()
            }
        }
    }

    companion object {
        private const val PREFS_NAME = "anuario_pending_uploads"
        private const val DIR_NAME = "pending_uploads"
        private const val KEY_PENDING_VIDEO = "pending_video_upload"
    }
}
