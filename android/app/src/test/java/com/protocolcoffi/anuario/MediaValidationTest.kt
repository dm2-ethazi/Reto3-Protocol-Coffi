package com.protocolcoffi.anuario

import androidx.exifinterface.media.ExifInterface
import com.protocolcoffi.anuario.media.LocationHelper
import com.protocolcoffi.anuario.media.LocationHelper.ValidationResult
import com.protocolcoffi.anuario.media.PortraitProcessor
import com.protocolcoffi.anuario.media.PortraitProcessor.CropRect
import com.protocolcoffi.anuario.media.VideoValidator
import com.protocolcoffi.anuario.media.VideoValidator.ValidationStatus
import org.junit.Assert.*
import org.junit.Test

class MediaValidationTest {
    @Test fun sniffsRealMimeAndRejectsRenamedPdf() {
        assertEquals("image/jpeg", PortraitProcessor.detectMime(byteArrayOf(-1, -40, -1)))
        assertEquals("image/png",
            PortraitProcessor.detectMime(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)))
        assertEquals("image/webp", PortraitProcessor.detectMime("RIFF1234WEBP".toByteArray()))
        assertNull(PortraitProcessor.detectMime("%PDF-1.7".toByteArray()))
        assertNull(PortraitProcessor.detectMime("RIFF1234WAVE".toByteArray()))
        assertNull(PortraitProcessor.detectMime(byteArrayOf(-119, 80, 78, 71, 0, 0, 0, 0)))
        assertNull(PortraitProcessor.detectMime(byteArrayOf(-1, -40)))
    }

    @Test fun centersEntireSquareAndSeparatelyCapsOutputSide() {
        assertEquals(CropRect(500, 0, 3000), PortraitProcessor.computeSquareCrop(4000, 3000, 1f))
        assertEquals(CropRect(1000, 500, 2000), PortraitProcessor.computeSquareCrop(4000, 3000, 1.5f))
        assertEquals(CropRect(750, 1250, 1500), PortraitProcessor.computeSquareCrop(3000, 4000, 2f))
        assertEquals(CropRect(0, 0, 0), PortraitProcessor.computeSquareCrop(0, 1000, 1f))
        assertEquals(CropRect(0, 0, 800), PortraitProcessor.computeSquareCrop(800, 800, Float.NaN))
        assertEquals(512, PortraitProcessor.computeSquareCrop(1024, 1024, 2f).size)
        assertEquals(511, PortraitProcessor.computeSquareCrop(1022, 1022, 2f).size)
        assertEquals(1024, PortraitProcessor.computeOutputSide(3000))
        assertEquals(700, PortraitProcessor.computeOutputSide(700))
    }

    @Test fun computesPannedSquareCropWithinSafeBounds() {
        // 4000x3000 a zoom 1x: slackX = 1000, slackY = 0
        assertEquals(CropRect(0, 0, 3000), PortraitProcessor.computeSquareCrop(4000, 3000, 1f, panX = 1f, panY = 0f))
        assertEquals(CropRect(1000, 0, 3000), PortraitProcessor.computeSquareCrop(4000, 3000, 1f, panX = -1f, panY = 0f))
        // 4000x3000 a zoom 2x: side = 1500, slackX = 2500, slackY = 1500
        assertEquals(CropRect(0, 0, 1500), PortraitProcessor.computeSquareCrop(4000, 3000, 2f, panX = 2f, panY = 2f))
        assertEquals(CropRect(2500, 1500, 1500), PortraitProcessor.computeSquareCrop(4000, 3000, 2f, panX = -2f, panY = -2f))
        // NaN / Infinity deben centrar sin fallar
        assertEquals(CropRect(1250, 750, 1500), PortraitProcessor.computeSquareCrop(4000, 3000, 2f, panX = Float.NaN, panY = Float.POSITIVE_INFINITY))
    }

    @Test fun enforcesVideoDurationAndOriginalSize() {
        val max = VideoValidator.MAX_ORIGINAL_BYTES
        assertEquals(ValidationStatus.OK, VideoValidator.validateMetrics(60_000, max))
        assertEquals(ValidationStatus.TOO_LONG, VideoValidator.validateMetrics(60_001, 1024))
        assertEquals(ValidationStatus.TOO_LONG, VideoValidator.validateMetrics(75_000, 1024))
        assertEquals(ValidationStatus.TOO_LARGE, VideoValidator.validateMetrics(59_000, max + 1))
        assertEquals(ValidationStatus.UNREADABLE, VideoValidator.validateMetrics(0, 1))
        assertEquals(ValidationStatus.UNREADABLE, VideoValidator.validateMetrics(1000, 0))
        assertEquals("01:00", VideoValidator.formatClock(60))
        assertEquals("200.0", VideoValidator.formatMegabytes(max))
    }

    @Test fun parsesCoordinatesAndValidatesLocationBoundaries() {
        assertEquals(-12.5, LocationHelper.parseCoordinate("  -12,5  "))
        assertEquals(12.5, LocationHelper.parseCoordinate("12.5"))
        listOf("NaN", "Infinity", "", "1,2.3", "12 34").forEach {
            assertNull(LocationHelper.parseCoordinate(it))
        }
        assertEquals(ValidationResult.Valid(-90.0, 180.0, "Sur"),
            LocationHelper.validate("-90", "180", " Sur "))
        assertEquals(ValidationResult.Valid(90.0, -180.0, "N".repeat(100)),
            LocationHelper.validate("90", "-180", "N".repeat(100)))
        assertEquals(ValidationResult.InvalidRange, LocationHelper.validate("90,1", "0", "Lugar"))
        assertEquals(ValidationResult.InvalidRange, LocationHelper.validate("0", "-180.1", "Lugar"))
        assertEquals(ValidationResult.InvalidName, LocationHelper.validate("0", "0", " a "))
        assertEquals(ValidationResult.InvalidName, LocationHelper.validate("0", "0", "x".repeat(101)))
    }

    @Test fun guardsAgainstDecompressionBombsAndExtremeAspectRatios() {
        assertTrue(PortraitProcessor.isSafeInputDimensions(4000, 3000))
        assertFalse(PortraitProcessor.isSafeInputDimensions(50_000, 600))
        assertFalse(PortraitProcessor.isSafeInputDimensions(12_000, 12_000))
        assertFalse(PortraitProcessor.isSafeInputDimensions(0, 800))
        assertTrue(PortraitProcessor.computeSampleSize(12_000, 1000, 1f) >= 4)
    }
    @Test fun orientedSquareMapsBackToTheOriginalPixelRegion() {
        val crop = CropRect(100, 300, 512)
        val width = 3000
        val height = 1000
        assertEquals(1000 to 3000, PortraitProcessor.orientedBounds(width, height, ExifInterface.ORIENTATION_ROTATE_90))
        assertEquals(CropRect(300, 388, 512),
            PortraitProcessor.sourceCrop(width, height, ExifInterface.ORIENTATION_ROTATE_90, crop))
        assertEquals(CropRect(2188, 100, 512),
            PortraitProcessor.sourceCrop(width, height, ExifInterface.ORIENTATION_ROTATE_270, crop))
        assertEquals(CropRect(300, 100, 512),
            PortraitProcessor.sourceCrop(width, height, ExifInterface.ORIENTATION_TRANSPOSE, crop))
        assertEquals(CropRect(2188, 388, 512),
            PortraitProcessor.sourceCrop(width, height, ExifInterface.ORIENTATION_TRANSVERSE, crop))
        val pano = PortraitProcessor.computeSquareCrop(16_384, 512, 1f, 1f, -1f)
        assertEquals(CropRect(0, 0, 512), pano)
        assertEquals(1, PortraitProcessor.computeSampleSize(pano.size, pano.size, 1f))
    }
}
