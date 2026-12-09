package nl.hnogames.domoticz.ui.device.card

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Units are dp at density 1. A card column loses 32dp of padding, the icon cell with its gap is 56dp, the overflow button 48dp. */
class CardLayoutMathTest {
    private val cell = 56
    private val overflow = 48
    private val minName = CardLayoutMath.MIN_NAME_DP

    private fun inline(column: Int, controls: Int) =
        CardLayoutMath.controlsInline(column - 32, cell, controls, overflow, minName)

    // Activate button: about 92dp plus the 8dp gap; On/Off group: about 128dp plus the gap
    private val activate = 100
    private val onOff = 136

    @Test
    fun narrowColumnMovesControlsBelow() {
        assertFalse(inline(280, activate))
        assertFalse(inline(280, onOff))
    }

    @Test
    fun phoneColumnFitsTheActivateButtonButNotAWideGroup() {
        assertTrue(inline(360, activate))
        assertFalse(inline(360, onOff))
    }

    @Test
    fun wideColumnFitsBoth() {
        assertTrue(inline(600, activate))
        assertTrue(inline(600, onOff))
    }

    @Test
    fun largeControlsNeedMoreSpace() {
        // font scale 2.0 doubles the button width
        assertFalse(inline(600, 2 * onOff + 200))
        assertTrue(inline(600, 2 * onOff))
    }

    @Test
    fun exactlyTheMinimumNameWidthStillFits() {
        assertTrue(CardLayoutMath.controlsInline(300, 56, 76, 48, 120))
        assertFalse(CardLayoutMath.controlsInline(299, 56, 76, 48, 120))
    }
}
