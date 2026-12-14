package com.protocolcoffi.anuario.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Recorte 1:1 + reescalado + compresión del autorretrato antes de enviarlo.
 * Reglas del contrato §4.7: JPEG/PNG, lado >= 512 px y máximo 8 MB.
 */
object PortraitProcessor {

    const val MIN_SIDE = 512
    const val MAX_BYTES = 8L * 1024L * 1024L
    const val TARGET_SIDE = 1024

    data class Processed(
        val file: File,
        val nombre: String,
        val mime: String,
        val ancho: Int,
        val alto: Int,
        val bytes: Long
    ) {
        val megabytes: String
            get() {
                val value = bytes / 1048576.0
                return if (value < 0.1) "<0.1" else String.format(java.util.Locale.US, "%.1f", value)
            }
    }

    sealed interface Result {
        data class Ok(val processed: Processed) : Result
        data class TooSmall(val side: Int) : Result
        data class TooLarge(val megabytes: String) : Result
        data object Unsupported : Result
        data class Failed(val message: String) : Result
    }

    fun process(context: Context, uri: Uri, zoom: Float, displayName: String?): Result {
        val resolver = context.contentResolver
        val declaredMime = resolver.getType(uri)

        val sniff = ByteArray(12)
        val sniffed = runCatching {
            resolver.openInputStream(uri)?.use { it.read(sniff) } ?: 0
        }.getOrDefault(0)
        if (sniffed <= 0) return Result.Failed("No se pudo leer la imagen")

        val detected = detectMime(sniff) ?: return Result.Unsupported
        // El contrato solo acepta JPEG/PNG: WebP se transcodifica a JPEG antes de subir.
        val mime = if (detected == "image/webp") "image/jpeg" else detected
        if (declaredMime != null && !declaredMime.startsWith("image/")) {
            // El servidor valida el MIME real, no la extensión: aquí igual.
            return Result.Unsupported
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        }.getOrElse { return Result.Failed(it.message ?: "Imagen ilegible") }

        val sourceShort = min(bounds.outWidth, bounds.outHeight)
        if (sourceShort <= 0) return Result.Failed("Imagen ilegible")

        val cropFactor = 1f / zoom.coerceIn(1f, 2f)
        val effectiveSide = (sourceShort * cropFactor).roundToInt()
        if (effectiveSide < MIN_SIDE) return Result.TooSmall(effectiveSide)

        var sample = 1
        while (sourceShort / (sample * 2) >= TARGET_SIDE) sample *= 2
        val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = runCatching {
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOptions) }
        }.getOrNull() ?: return Result.Failed("No se pudo decodificar la imagen")

        val rotation = runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                when (ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        }.getOrDefault(0f)

        val rotated = if (rotation != 0f) {
            Bitmap.createBitmap(
                bitmap, 0, 0, bitmap.width, bitmap.height,
                Matrix().apply { postRotate(rotation) }, true
            )
        } else {
            bitmap
        }

        val side = (min(rotated.width, rotated.height) * cropFactor).roundToInt()
            .coerceAtMost(TARGET_SIDE)
        val left = (rotated.width - side) / 2
        val top = (rotated.height - side) / 2
        val cropped = Bitmap.createBitmap(rotated, left, top, side, side)

        val dir = File(context.cacheDir, "capturas").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val output = File(dir, if (mime == "image/png") "autorretrato.png" else "autorretrato.jpg")
        val format = if (mime == "image/png") Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        FileOutputStream(output).use { stream ->
            cropped.compress(format, 88, stream)
        }

        if (output.length() > MAX_BYTES) {
            val mb = String.format(java.util.Locale.US, "%.1f", output.length() / 1048576.0)
            output.delete()
            return Result.TooLarge(mb)
        }

        val name = displayName
            ?.substringAfterLast('/')
            ?.takeIf { it.isNotBlank() }
            ?: output.name

        return Result.Ok(
            Processed(
                file = output,
                nombre = name,
                mime = mime,
                ancho = cropped.width,
                alto = cropped.height,
                bytes = output.length()
            )
        )
    }

    /** Cabeceras reales: JPEG (FF D8 FF), PNG (89 50 4E 47) y WebP (RIFF....WEBP). */
    private fun detectMime(header: ByteArray): String? {
        if (header.size >= 3 &&
            header[0] == 0xFF.toByte() &&
            header[1] == 0xD8.toByte() &&
            header[2] == 0xFF.toByte()
        ) return "image/jpeg"
        if (header.size >= 8 &&
            header[0] == 0x89.toByte() && header[1] == 0x50.toByte() &&
            header[2] == 0x4E.toByte() && header[3] == 0x47.toByte()
        ) return "image/png"
        if (header.size >= 12 &&
            header[0] == 'R'.code.toByte() && header[1] == 'I'.code.toByte() &&
            header[2] == 'F'.code.toByte() && header[3] == 'F'.code.toByte() &&
            header[8] == 'W'.code.toByte() && header[9] == 'E'.code.toByte() &&
            header[10] == 'B'.code.toByte() && header[11] == 'P'.code.toByte()
        ) return "image/webp"
        return null
    }
}
