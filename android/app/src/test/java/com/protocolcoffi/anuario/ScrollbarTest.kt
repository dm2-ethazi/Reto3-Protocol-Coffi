package com.protocolcoffi.anuario

import com.protocolcoffi.anuario.ui.components.scrollThumb
import org.junit.Assert.*
import org.junit.Test

class ScrollbarTest {
    @Test fun hiddenWhenEverythingFits() {
        assertNull(scrollThumb(800f, 800f, 0f, 790f, 40f))
        assertNull(scrollThumb(800f, 300f, 0f, 790f, 40f))
        assertNull(scrollThumb(0f, 300f, 0f, 0f, 40f))
    }

    @Test fun goesFromTopToBottomOfTheTrack() {
        val start = scrollThumb(500f, 1000f, 0f, 500f, 40f)!!
        assertEquals(0f, start.top, 0.01f)
        assertEquals(250f, start.height, 0.01f)
        val end = scrollThumb(500f, 1000f, 500f, 500f, 40f)!!
        assertEquals(500f, end.top + end.height, 0.01f)
        assertEquals(end, scrollThumb(500f, 1000f, 9_999f, 500f, 40f))
    }

    @Test fun longListsKeepAVisibleThumb() {
        assertEquals(40f, scrollThumb(500f, 100_000f, 0f, 500f, 40f)!!.height, 0.01f)
    }
}
