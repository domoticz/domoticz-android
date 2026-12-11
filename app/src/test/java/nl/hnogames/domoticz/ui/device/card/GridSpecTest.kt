package nl.hnogames.domoticz.ui.device.card

import org.junit.Assert.assertEquals
import org.junit.Test

class GridSpecTest {
    @Test
    fun spanCountByWindowWidth() {
        val expected = mapOf(
            200 to 1, 304 to 2, 360 to 2, 367 to 2, 368 to 2, 411 to 2, 543 to 2, 544 to 3, 600 to 3, 640 to 3, 673 to 3,
            720 to 4, 732 to 4, 841 to 4, 915 to 5, 1280 to 7, 2000 to 11
        )
        for ((w, n) in expected) assertEquals("width $w", n, GridSpec.spanCount(w))
    }

    @Test
    fun theColumnChangesAtTheBoundaries() {
        // content = window - 16, so 3 columns start at a window of 544dp
        assertEquals(2, GridSpec.spanCount(367))
        assertEquals(2, GridSpec.spanCount(368))
        assertEquals(2, GridSpec.spanCount(543))
        assertEquals(3, GridSpec.spanCount(544))
    }

    @Test
    fun thereIsNoUpperLimit() {
        assertEquals(11, GridSpec.spanCountForContent(2000))
        assertEquals(56, GridSpec.spanCountForContent(10000))
    }

    @Test
    fun narrowContentHasOneColumnAndWideEnoughContentAtLeastTwo() {
        assertEquals(1, GridSpec.spanCountForContent(175))
        assertEquals(1, GridSpec.spanCountForContent(176))
        assertEquals(1, GridSpec.spanCountForContent(287))
        assertEquals(2, GridSpec.spanCountForContent(288))
        assertEquals(2, GridSpec.spanCountForContent(351))
        assertEquals(2, GridSpec.spanCountForContent(352))
        assertEquals(3, GridSpec.spanCountForContent(528))
    }

    @Test
    fun negativeAndZeroInputGiveOneColumn() {
        assertEquals(1, GridSpec.spanCountForContent(-1))
        assertEquals(1, GridSpec.spanCountForContent(-1000))
        assertEquals(1, GridSpec.spanCountForContent(0))
        assertEquals(1, GridSpec.spanCount(0))
    }
}
