package nl.hnogames.domoticz.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class PaneInsetsTest {
    @Test fun thePaneTakesTheStartSide() {
        assertEquals(PaneInsets(30, 0, 0, 40), PaneInsets.split(30, 40, rtl = false, hasPane = true))
        assertEquals(PaneInsets(0, 40, 30, 0), PaneInsets.split(30, 40, rtl = true, hasPane = true))
    }

    @Test fun withoutAPaneTheContentTakesBoth() {
        for (rtl in listOf(false, true)) assertEquals(PaneInsets(0, 0, 30, 40), PaneInsets.split(30, 40, rtl, hasPane = false))
    }
}
