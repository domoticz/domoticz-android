package nl.hnogames.domoticz.ui.device.color

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KelvinColorsTest {
    private fun r(c: Int) = (c shr 16) and 0xFF
    private fun g(c: Int) = (c shr 8) and 0xFF
    private fun b(c: Int) = c and 0xFF

    @Test
    fun endpointsAreCoolAndWarm() {
        assertEquals(0xFFCFDBFF.toInt(), KelvinColors.at(0))
        assertEquals(0xFFFFC48A.toInt(), KelvinColors.at(100))
    }

    @Test
    fun midpointIsWhite() {
        assertEquals(0xFFFFFFFF.toInt(), KelvinColors.at(50))
    }

    @Test
    fun outOfRangeIsClamped() {
        assertEquals(KelvinColors.at(0), KelvinColors.at(-5))
        assertEquals(KelvinColors.at(100), KelvinColors.at(250))
    }

    @Test
    fun channelsMoveOneWayFromCoolToWhiteToWarm() {
        for (k in 0 until 50) {
            val a = KelvinColors.at(k)
            val c = KelvinColors.at(k + 1)
            assertTrue(r(c) >= r(a) && g(c) >= g(a) && b(c) >= b(a))
        }
        for (k in 50 until 100) {
            val a = KelvinColors.at(k)
            val c = KelvinColors.at(k + 1)
            assertTrue(r(c) <= r(a) && g(c) <= g(a) && b(c) <= b(a))
        }
    }
}
