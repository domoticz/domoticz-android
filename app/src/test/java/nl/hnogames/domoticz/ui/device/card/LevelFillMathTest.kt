package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticz.ui.device.DeviceKey
import nl.hnogames.domoticz.ui.device.KeySource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LevelFillMathTest {
    @Test
    fun ltrRectStartsAtTheLeft() {
        val s = LevelFillMath.span(200f, 0.25f, rtl = false)
        assertEquals(0f, s.left, 0f)
        assertEquals(50f, s.right, 0f)
    }

    @Test
    fun rtlRectIsMirrored() {
        val s = LevelFillMath.span(200f, 0.25f, rtl = true)
        assertEquals(150f, s.left, 0f)
        assertEquals(200f, s.right, 0f)
    }

    @Test
    fun fullAndEmpty() {
        assertEquals(FillSpan(0f, 200f), LevelFillMath.span(200f, 1f, false))
        assertEquals(FillSpan(0f, 200f), LevelFillMath.span(200f, 1f, true))
        assertTrue(LevelFillMath.span(200f, 0f, false).isEmpty)
        assertTrue(LevelFillMath.span(200f, 0f, true).isEmpty)
    }

    @Test
    fun clampsNanNegativeAndAboveOne() {
        assertEquals(0f, LevelFillMath.clamp(Float.NaN), 0f)
        assertEquals(0f, LevelFillMath.clamp(-0.5f), 0f)
        assertEquals(1f, LevelFillMath.clamp(1.5f), 0f)
        assertEquals(0.4f, LevelFillMath.clamp(0.4f), 0f)
        assertEquals(1f, LevelFillMath.clamp(Float.POSITIVE_INFINITY), 0f)
        assertEquals(0f, LevelFillMath.clamp(Float.NEGATIVE_INFINITY), 0f)
        assertEquals(200f, LevelFillMath.span(200f, 7f, false).right, 0f)
        assertTrue(LevelFillMath.span(200f, Float.NaN, true).isEmpty)
    }

    @Test
    fun percentRounds() {
        assertEquals(47, LevelFillMath.percent(7, 15))
        assertEquals(100, LevelFillMath.percent(15, 15))
        assertEquals(0, LevelFillMath.percent(0, 15))
        assertEquals(0, LevelFillMath.percent(3, 0))
        assertEquals(47, LevelFillMath.percent(7f / 15f))
        assertEquals(100, LevelFillMath.percent(2f))
        assertEquals(0, LevelFillMath.percent(Float.NaN))
    }

    @Test
    fun animatesOnlyForTheSameKeyWithAnimatorsEnabled() {
        val a = DeviceKey(KeySource.SCENE, 1)
        assertTrue(LevelFillMath.shouldAnimate(a, a, true))
        assertTrue(LevelFillMath.shouldAnimate(a, DeviceKey(KeySource.SCENE, 1), true))
        assertFalse(LevelFillMath.shouldAnimate(a, DeviceKey(KeySource.SCENE, 2), true))
        assertFalse(LevelFillMath.shouldAnimate(a, DeviceKey(KeySource.DEVICE, 1), true))
        assertFalse(LevelFillMath.shouldAnimate(null, a, true))
        assertFalse(LevelFillMath.shouldAnimate(a, a, false))
    }
}
