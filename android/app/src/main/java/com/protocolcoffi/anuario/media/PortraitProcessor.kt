package com.protocolcoffi.anuario.media

import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import java.io.IOException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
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

    /** Retrato listo para enviar. */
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

    /** Resultado de preparar un retrato. */
    sealed interface Result {
        /** Retrato preparado. */
        data class Ok(val processed: Processed) : Result
        /** La imagen es demasiado pequeña. */
        data class TooSmall(val side: Int) : Result
        /** La imagen ocupa demasiado. */
        data class TooLarge(val megabytes: String) : Result
        /** El formato no se admite. */
        data object Unsupported : Result
        /** No se pudo leer o procesar la imagen. */
        data class Failed(val message: String) : Result
    }

    /** Zona cuadrada que se conserva. */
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

    /** Lado final del retrato, dentro de los límites. */
    internal fun computeOutputSide(cropSide: Int, maxSide: Int = TARGET_SIDE): Int =
        min(cropSide, maxSide)

    /** Indica si la imagen se puede abrir sin agotar la memoria. */
    internal fun isSafeInputDimensions(width: Int, height: Int): Boolean {
        if (width <= 0 || height <= 0) return false
        if (width > MAX_INPUT_DIMENSION || height > MAX_INPUT_DIMENSION) return false
        return width.toLong() * height.toLong() <= MAX_INPUT_PIXELS
    }

    /** Reducción que se aplica al abrir la imagen. */
    internal fun computeSampleSize(width: Int, height: Int, zoom: Float): Int {
        val effectiveSide = computeSquareCrop(width, height, zoom).size
        val longestSide = max(width, height)
        var sample = 1
        while (effectiveSide / sample / 2 > TARGET_SIDE || longestSide / sample > MAX_DECODED_DIMENSION) {
            sample *= 2
        }
        return sample
    }

    /** Ancho y alto después de enderezar la imagen. */
    internal fun orientedBounds(width: Int, height: Int, orientation: Int): Pair<Int, Int> =
        if (orientation in ExifInterface.ORIENTATION_TRANSPOSE..ExifInterface.ORIENTATION_ROTATE_270) {
            height to width
        } else {
            width to height
        }

    /** Traduce el recorte mostrado al rectángulo que hay que decodificar antes de aplicar EXIF. */
    internal fun sourceCrop(width: Int, height: Int, orientation: Int, crop: CropRect): CropRect {
        val (x, y, side) = crop
        val leftFromRight = width - x - side
        val topFromBottom = height - y - side
        val transposedLeft = width - y - side
        val transposedTop = height - x - side
        return when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> CropRect(leftFromRight, y, side)
            ExifInterface.ORIENTATION_ROTATE_180 -> CropRect(leftFromRight, topFromBottom, side)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> CropRect(x, topFromBottom, side)
            ExifInterface.ORIENTATION_TRANSPOSE -> CropRect(y, x, side)
            ExifInterface.ORIENTATION_ROTATE_90 -> CropRect(y, transposedTop, side)
            ExifInterface.ORIENTATION_TRANSVERSE -> CropRect(transposedLeft, transposedTop, side)
            ExifInterface.ORIENTATION_ROTATE_270 -> CropRect(transposedLeft, x, side)
            else -> crop
        }
    }

    /** Tamaño, orientación y tipo real de la imagen de entrada. */
    private data class InputInfo(val width: Int, val height: Int, val orientation: Int, val mime: String)

    /** Lee los datos de la imagen sin descodificarla entera y rechaza tamaños peligrosos. */
    private fun readInfo(file: File): InputInfo? {
        val mime = detectMime(file.inputStream().use { it.readNBytesCompat(12) }) ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (!isSafeInputDimensions(bounds.outWidth, bounds.outHeight)) throw IOException("Dimensiones inválidas")
        val orientation = runCatching {
            ExifInterface(file).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        return InputInfo(bounds.outWidth, bounds.outHeight, orientation, mime)
    }

    /** El archivo original supera el límite. */
    internal class RawInputTooLarge : IOException()
    /** El archivo original no es una imagen admitida. */
    internal class UnsupportedInput : IOException()

    /** Importa una única copia acotada, aunque el proveedor omita o falsee el tamaño del URI. */
    internal suspend fun importGalleryFile(context: Context, uri: Uri): File {
        val local = File.createTempFile("IMG_GALLERY_", ".img",
            File(context.cacheDir, "camara").apply { mkdirs() })
        var success = false
        try {
            val job = currentCoroutineContext()
            val source = context.contentResolver.openInputStream(uri) ?: throw IOException("Sin imagen")
            source.use { input ->
                local.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var size = 0L
                    while (true) {
                        job.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        size += count
                        if (size > MAX_RAW_INPUT_BYTES) throw RawInputTooLarge()
                        output.write(buffer, 0, count)
                    }
                }
            }
            success = true
            return local
        } finally {
            if (!success) local.delete()
        }
    }

    /** Lee el tamaño ya enderezado sin abrir la imagen entera. */
    internal fun inspectOrientedBounds(file: File): Pair<Int, Int> {
        if (file.length() > MAX_RAW_INPUT_BYTES) throw RawInputTooLarge()
        val info = readInfo(file) ?: throw UnsupportedInput()
        return orientedBounds(info.width, info.height, info.orientation)
    }

    /** Endereza, recorta y comprime el retrato. */
    fun process(
        context: Context,
        file: File,
        zoom: Float,
        displayName: String?,
        panX: Float = 0f,
        panY: Float = 0f
    ): Result {
        val bitmaps = mutableListOf<Bitmap>()
        var output: File? = null
        var keep = false
        try {
            if (file.length() > MAX_RAW_INPUT_BYTES) {
                return Result.TooLarge(VideoValidator.formatMegabytes(file.length()))
            }
            val info = readInfo(file) ?: return Result.Unsupported
            val (width, height) = orientedBounds(info.width, info.height, info.orientation)
            val crop = computeSquareCrop(width, height, zoom, panX, panY)
            if (crop.size < MIN_SIDE) return Result.TooSmall(crop.size)

            val source = sourceCrop(info.width, info.height, info.orientation, crop)
            val options = BitmapFactory.Options().apply {
                inSampleSize = computeSampleSize(crop.size, crop.size, 1f)
            }
            @Suppress("DEPRECATION")
            val decoder = BitmapRegionDecoder.newInstance(file.path, false)
            val square = try {
                decoder?.decodeRegion(
                    Rect(source.left, source.top, source.left + source.size, source.top + source.size),
                    options
                )
            } finally {
                decoder?.recycle()
            } ?: return Result.Failed("No se pudo decodificar la imagen")
            bitmaps += square

            val oriented = Bitmap.createBitmap(square, 0, 0, square.width, square.height, exifMatrix(info.orientation), true)
            if (oriented !== square) bitmaps += oriented
            val target = computeOutputSide(crop.size)
            val scaled = if (oriented.width != target || oriented.height != target) {
                Bitmap.createScaledBitmap(oriented, target, target, true).also { bitmaps += it }
            } else {
                oriented
            }
            val dir = File(context.cacheDir, "capturas").apply { mkdirs() }
            val png = info.mime == "image/png"
            val format = if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
            val resultFile = File.createTempFile("autorretrato_", if (png) ".png" else ".jpg", dir)
            output = resultFile
            if (!resultFile.outputStream().use { scaled.compress(format, 88, it) }) {
                return Result.Failed("No se pudo guardar la imagen")
            }
            val bytes = resultFile.length()
            if (bytes == 0L) return Result.Failed("No se pudo guardar la imagen")
            if (bytes > MAX_BYTES) return Result.TooLarge(VideoValidator.formatMegabytes(bytes))

            keep = true
            val name = displayName?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: resultFile.name
            val mime = if (png) "image/png" else "image/jpeg"
            return Result.Ok(Processed(resultFile, name, mime, target, target, bytes))
        } catch (_: Exception) {
            return Result.Failed("No se pudo procesar la imagen")
        } catch (_: OutOfMemoryError) {
            return Result.Failed("No hay memoria suficiente para procesar la imagen")
        } finally {
            bitmaps.asReversed().forEach { it.recycle() }
            if (!keep) output?.delete()
        }
    }

    /** Lee hasta [max] bytes; equivale a `readNBytes`, que no existe en versiones antiguas de Android. */
    private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
        val bytes = ByteArray(max)
        var filled = 0
        while (filled < max) {
            val count = read(bytes, filled, max - filled)
            if (count <= 0) break
            filled += count
        }
        return bytes.copyOf(filled)
    }

    /** Matriz que endereza la imagen según su orientación EXIF. */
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
