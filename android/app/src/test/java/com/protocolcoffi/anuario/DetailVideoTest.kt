package com.protocolcoffi.anuario

import com.protocolcoffi.anuario.ui.components.formatVideoTime
import com.protocolcoffi.anuario.ui.components.videoFraction
import com.protocolcoffi.anuario.ui.components.videoIsVisible
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailVideoTest {
    @Test fun visibilityRequiresBothDimensions() {
        assertTrue(videoIsVisible(100f, 1f))
        assertFalse(videoIsVisible(100f, 0f))
        assertFalse(videoIsVisible(0f, 200f))
    }

    @Test fun progressClampsSeekPositionAndHandlesUnknownDuration() {
        assertEquals(0.5f, videoFraction(10_000, 20_000), 0f)
        assertEquals(0f, videoFraction(1, 0), 0f)
        assertEquals(0f, videoFraction(-1, 20_000), 0f)
        assertEquals(1f, videoFraction(25_000, 20_000), 0f)
    }

    @Test fun videoClockRoundsDownToWholeSeconds() {
        assertEquals("00:00", formatVideoTime(-1))
        assertEquals("00:19", formatVideoTime(19_999))
        assertEquals("01:01", formatVideoTime(61_000))
    }
}
