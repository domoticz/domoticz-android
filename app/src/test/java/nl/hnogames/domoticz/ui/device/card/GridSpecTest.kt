package nl.hnogames.domoticz.ui.device.card

import org.junit.Assert.assertEquals
import org.junit.Test

class GridSpecTest {
    @Test
    fun spanCountByWidth() {
        val expected = mapOf(
            200 to 2, 360 to 2, 367 to 2, 411 to 2, 600 to 3, 640 to 3, 673 to 3, 732 to 4, 800 to 4,
            841 to 4, 915 to 5, 1024 to 5, 1280 to 6, 3000 to 6
        )
        for ((w, n) in expected) assertEquals("width $w", n, GridSpec.spanCount(w))
    }
}
