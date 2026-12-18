package com.protocolcoffi.anuario

import com.protocolcoffi.anuario.ui.navigation.AppDestination
import com.protocolcoffi.anuario.ui.navigation.AppNavigator
import com.protocolcoffi.anuario.ui.navigation.TabId
import org.junit.Assert.*
import org.junit.Test

class AppNavigatorTest {
    @Test fun returnsThroughAllDestinationsAndKeepsActiveTab() {
        val nav = AppNavigator()
        nav.selectTab(TabId.VIDEO)
        nav.openDetail("luna")
        nav.openDetail("luna")
        nav.openSettings()
        nav.openSettings()
        assertFalse(nav.isRoot)
        assertEquals(TabId.VIDEO, nav.activeTab)
        nav.back()
        assertEquals(AppDestination.Detail("luna"), nav.current)
        assertEquals(TabId.VIDEO, nav.activeTab)
        nav.back()
        assertEquals(AppDestination.Tab(TabId.VIDEO), nav.current)
        assertTrue(nav.isRoot)
        nav.back()
        assertEquals(AppDestination.Tab(TabId.ANUARIO), nav.current)
    }

    @Test fun roundTripsStackAndSelectionClearsIt() {
        val nav = AppNavigator(AppDestination.Tab(TabId.RETRATO))
        nav.openDetail("luna")
        nav.openDetail("ginny")
        nav.openSettings()
        val restored = AppNavigator.decode(nav.encode())
        assertEquals(nav.encode(), restored.encode())
        assertEquals(TabId.RETRATO, restored.activeTab)
        restored.back()
        assertEquals(AppDestination.Detail("ginny"), restored.current)
        restored.back()
        assertEquals(AppDestination.Detail("luna"), restored.current)
        restored.selectTab(TabId.GPS)
        restored.back()
        assertEquals(AppDestination.Tab(TabId.ANUARIO), restored.current)
    }

    @Test fun restoresLegacyTwoPartEncodings() {
        val root = AppNavigator.decode("#tab:GPS")
        assertEquals(AppDestination.Tab(TabId.GPS), root.current)
        val detail = AppNavigator.decode("tab:VIDEO#detail:harry")
        assertEquals(AppDestination.Detail("harry"), detail.current)
        detail.back()
        assertEquals(AppDestination.Tab(TabId.VIDEO), detail.current)
        val settings = AppNavigator.decode("detail:harry#settings")
        settings.back()
        assertEquals(AppDestination.Detail("harry"), settings.current)
    }

    @Test fun escapesDelimitersAndCapsBackStackDepth() {
        val nav = AppNavigator()
        nav.openDetail("weird#slug%1")
        val restored = AppNavigator.decode(nav.encode())
        assertEquals(AppDestination.Detail("weird#slug%1"), restored.current)

        for (i in 1..60) nav.openDetail("char-$i")
        assertTrue(nav.depth <= AppNavigator.MAX_BACKSTACK + 1)
        assertEquals(TabId.ANUARIO, nav.activeTab)
    }

    @Test fun captureFromDetailReturnsToTheSameProfile() {
        for (tab in listOf(TabId.RETRATO, TabId.VIDEO, TabId.GPS)) {
            // Con la misma pestaña como raíz tampoco se pierde la ficha.
            val nav = AppNavigator(AppDestination.Tab(tab))
            nav.openDetail("luna")
            nav.openCapture(tab, "luna")
            assertFalse(nav.isRoot)
            assertEquals(AppDestination.Capture(tab, "luna"), nav.current)
            nav.back()
            assertEquals(AppDestination.Detail("luna"), nav.current)

            nav.openCapture(tab, "luna")
            nav.openDetail("luna") // tras subir o guardar
            assertEquals(AppDestination.Detail("luna"), nav.current)
            nav.back()
            assertTrue(nav.isRoot)
        }
    }

    @Test fun captureSurvivesSaveAndRestore() {
        val nav = AppNavigator()
        nav.openDetail("raro:a#b%1")
        nav.openCapture(TabId.VIDEO, "raro:a#b%1")
        val restored = AppNavigator.decode(nav.encode())
        assertEquals(AppDestination.Capture(TabId.VIDEO, "raro:a#b%1"), restored.current)
        restored.back()
        assertEquals(AppDestination.Detail("raro:a#b%1"), restored.current)
        assertEquals(AppDestination.Tab(TabId.ANUARIO), AppNavigator.decode("capture:NADA:x").current)
    }
}
