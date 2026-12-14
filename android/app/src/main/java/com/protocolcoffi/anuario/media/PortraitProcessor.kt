package com.protocolcoffi.anuario.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Recorte 1:1 (con zoom y desplazamiento 2D) + reescalado + compresión del autorretrato.
 * Reglas del contrato §4.7: JPEG/PNG, lado >= 512 px y máximo 8 MB.
 *
 * Incluye defensas frente a bombas de descompresión (dimensiones o megapíxeles extremos)
 * y archivos de entrada sobredimensionados.
 */
object PortraitProcessor {

    const val MIN_SIDE = 512
    const val MAX_BYTES = 8L * 1024L * 1024L
    const val TARGET_SIDE = 1024
    const val MAX_ZOOM = 3f

    internal const val MAX_RAW_INPUT_BYTES = 50L * 1024L * 1024L
    internal const val MAX_INPUT_DIMENSION = 16_384
    internal const val MAX_INPUT_PIXELS = 100_000_000L
    internal const val MAX_DECODED_DIMENSION = 4_096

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

        val formatLabel: String
            get() = if (mime == "image/png") "PNG" else "JPEG"
    }

    sealed interface Result {
        data class Ok(val processed: Processed) : Result
        data class TooSmall(val side: Int) : Result
        data class TooLarge(val megabytes: String) : Result
        data object Unsupported : Result
        data class Failed(val message: String) : Result
    }

    internal data class CropRect(val left: Int, val top: Int, val size: Int)

    /**
     * Calcula el rectángulo cuadrado 1:1 exacto.
     *
     * `panX` y `panY` están normalizados en `[-1f, 1f]`:
     * - `0f` centra el encuadre;
     * - `+1f` desplaza la imagen al máximo hacia derecha/abajo (recortando el borde izq./sup.);
     * - `-1f` desplaza la imagen al máximo hacia izquierda/arriba (recortando el borde der./inf.).
     */
    internal fun computeSquareCrop(
        width: Int,
        height: Int,
        zoom: Float,
        panX: Float = 0f,
        panY: Float = 0f
    ): CropRect {
        val minSide = min(width, height)
        if (minSide <= 0) return CropRect(0, 0, 0)
        val scale = if (zoom.isFinite()) zoom.coerceIn(1f, MAX_ZOOM) else 1f
        val side = (minSide / scale).roundToInt().coerceIn(1, minSide)
        val slackX = (width - side).coerceAtLeast(0)
        val slackY = (height - side).coerceAtLeast(0)
        val safePanX = if (panX.isFinite()) panX.coerceIn(-1f, 1f) else 0f
        val safePanY = if (panY.isFinite()) panY.coerceIn(-1f, 1f) else 0f
        val left = ((slackX / 2f) * (1f - safePanX)).roundToInt().coerceIn(0, slackX)
        val top = ((slackY / 2f) * (1f - safePanY)).roundToInt().coerceIn(0, slackY)
        return CropRect(left, top, side)
    }

    internal fun computeOutputSide(cropSide: Int, maxSide: Int = TARGET_SIDE): Int =
        min(cropSide, maxSide)

    internal fun isSafeInputDimensions(width: Int, height: Int): Boolean {
        if (width <= 0 || height <= 0) return false
        if (width > MAX_INPUT_DIMENSION || height > MAX_INPUT_DIMENSION) return false
        return width.toLong() * height.toLong() <= MAX_INPUT_PIXELS
    }

    internal fun computeSampleSize(width: Int, height: Int, zoom: Float): Int {
        val effectiveSide = computeSquareCrop(width, height, zoom).size
        val longestSide = max(width, height)
        var sample = 1
        while (effectiveSide / sample / 2 > TARGET_SIDE || longestSide / sample > MAX_DECODED_DIMENSION) {
            sample *= 2
        }
        return sample
    }

    /** Lee las dimensiones reales tras aplicar la orientación EXIF, sin decodificar píxeles. */
    fun inspectOrientedBounds(context: Context, uri: Uri): Pair<Int, Int>? = runCatching {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (!isSafeInputDimensions(bounds.outWidth, bounds.outHeight)) return@runCatching null
        val orientation = resolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }
        val swapsAxes = orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            orientation == ExifInterface.ORIENTATION_TRANSVERSE
        if (swapsAxes) bounds.outHeight to bounds.outWidth else bounds.outWidth to bounds.outHeight
    }.getOrNull()

    @Synchronized
    fun process(
        context: Context,
        uri: Uri,
        zoom: Float,
        displayName: String?,
        panX: Float = 0f,
        panY: Float = 0f,
        protectedFile: File? = null
    ): Result {
        val resolver = context.contentResolver
        val bitmaps = mutableListOf<Bitmap>()
        var output: File? = null
        var keep = false
        try {
            val declaredSize = queryUriSize(context, uri)
            if (declaredSize != null && declaredSize > MAX_RAW_INPUT_BYTES) {
                return Result.TooLarge(VideoValidator.formatMegabytes(declaredSize))
            }

            val header = resolver.openInputStream(uri)?.use { stream ->
                val bytes = ByteArray(12)
                var length = 0
                while (length < bytes.size) {
                    val count = stream.read(bytes, length, bytes.size - length)
                    if (count < 0) break
                    length += count
                }
                bytes.copyOf(length)
            }
            if (header == null || header.isEmpty()) return Result.Failed("No se pudo leer la imagen")
            val detected = detectMime(header) ?: return Result.Unsupported
            val mime = if (detected == "image/webp") "image/jpeg" else detected

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (!isSafeInputDimensions(bounds.outWidth, bounds.outHeight)) {
                return Result.Failed("Dimensiones de imagen no válidas")
            }
            val effectiveSide = computeSquareCrop(bounds.outWidth, bounds.outHeight, zoom, panX, panY).size
            if (effectiveSide < MIN_SIDE) return Result.TooSmall(effectiveSide)

            val sample = computeSampleSize(bounds.outWidth, bounds.outHeight, zoom)
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                ?: return Result.Failed("No se pudo decodificar la imagen")
            bitmaps += bitmap

            val orientation = runCatching {
                resolver.openInputStream(uri)?.use {
                    ExifInterface(it).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
                    )
                }
            }.getOrNull()
            val matrix = exifMatrix(orientation)
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated !== bitmap) bitmaps += rotated

            val crop = computeSquareCrop(rotated.width, rotated.height, zoom, panX, panY)
            val cropped = Bitmap.createBitmap(rotated, crop.left, crop.top, crop.size, crop.size)
            if (cropped !== rotated) bitmaps += cropped

            val target = computeOutputSide(crop.size)
            val scaled = if (crop.size > target) {
                Bitmap.createScaledBitmap(cropped, target, target, true).also { bitmaps += it }
            } else {
                cropped
            }
            val dir = File(context.cacheDir, "capturas").apply { mkdirs() }
            val png = mime == "image/png"
            val format = if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
            val file = File.createTempFile(
                "autorretrato_${System.currentTimeMillis()}_", if (png) ".png" else ".jpg", dir
            )
            output = file
            if (!file.outputStream().use { scaled.compress(format, 88, it) }) {
                return Result.Failed("No se pudo guardar la imagen")
            }
            val bytes = file.length()
            if (bytes == 0L) return Result.Failed("No se pudo guardar la imagen")
            if (bytes > MAX_BYTES) return Result.TooLarge(VideoValidator.formatMegabytes(bytes))

            keep = true
            dir.listFiles()?.filter { it.isFile && it != file && it != protectedFile }?.forEach { it.delete() }
            val name = displayName?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: file.name
            return Result.Ok(Processed(file, name, mime, target, target, bytes))
        } catch (_: Exception) {
            return Result.Failed("No se pudo procesar la imagen")
        } catch (_: OutOfMemoryError) {
            return Result.Failed("No hay memoria suficiente para procesar la imagen")
        } finally {
            bitmaps.asReversed().forEach { it.recycle() }
            if (!keep) output?.delete()
        }
    }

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

    private fun exifMatrix(orientation: Int?): Matrix = Matrix().apply {
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                setRotate(90f)
                postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                setRotate(270f)
                postScale(-1f, 1f)
            }
        }
    }

    /** Cabeceras reales: JPEG (FF D8 FF), PNG (firma de 8 bytes) y WebP (RIFF....WEBP). */
    internal fun detectMime(header: ByteArray): String? {
        if (header.size >= 3 &&
            header[0] == 0xFF.toByte() &&
            header[1] == 0xD8.toByte() &&
            header[2] == 0xFF.toByte()
        ) return "image/jpeg"
        if (header.size >= 8 &&
            header[0] == 0x89.toByte() && header[1] == 0x50.toByte() &&
            header[2] == 0x4E.toByte() && header[3] == 0x47.toByte() && header[4] == 0x0D.toByte() &&
            header[5] == 0x0A.toByte() && header[6] == 0x1A.toByte() && header[7] == 0x0A.toByte()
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
