package nl.hnogames.domoticz.ui.device.card

import org.junit.Assert.assertEquals
import org.junit.Test

class LevelFillMathDisplayTest {
    @Test
    fun onWithALowLevelShowsTheDefault() {
        assertEquals(20, LevelFillMath.displayRaw(true, 0, 100))
        assertEquals(20, LevelFillMath.displayRaw(true, 10, 100))
        assertEquals(11, LevelFillMath.displayRaw(true, 11, 100))
        assertEquals(20, LevelFillMath.displayRaw(true, 20, 100))
    }

    @Test
    fun theDefaultIsCappedAtMax() {
        assertEquals(15, LevelFillMath.displayRaw(true, 7, 15))
        assertEquals(8, LevelFillMath.displayRaw(true, 3, 8))
    }

    @Test
    fun offShowsItsLevel() {
        assertEquals(5, LevelFillMath.displayRaw(false, 5, 100))
        assertEquals(0, LevelFillMath.displayRaw(false, 0, 100))
    }
}
