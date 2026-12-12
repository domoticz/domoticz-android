package nl.hnogames.domoticz.ui.device.color

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorSendPlanTest {
    private fun rgb(r: Int, g: Int, b: Int): ColorValue.Rgb = ColorValue.Rgb((0xFF shl 24) or (r shl 16) or (g shl 8) or b)

    @Test
    fun primaryColoursAsJson() {
        assertEquals(ColorSendPlan.Json(255, 0, 0, 50), ColorSendPlan.of(rgb(255, 0, 0), 50, true))
        assertEquals(ColorSendPlan.Json(0, 255, 0, 50), ColorSendPlan.of(rgb(0, 255, 0), 50, true))
        assertEquals(ColorSendPlan.Json(0, 0, 255, 50), ColorSendPlan.of(rgb(0, 0, 255), 50, true))
    }

    @Test
    fun hueOfPrimaries() {
        assertEquals(0, ColorSendPlan.hueOf((rgb(255, 0, 0)).argb))
        assertEquals(120, ColorSendPlan.hueOf((rgb(0, 255, 0)).argb))
        assertEquals(240, ColorSendPlan.hueOf((rgb(0, 0, 255)).argb))
        assertEquals(300, ColorSendPlan.hueOf((rgb(255, 0, 255)).argb))
        assertEquals(0, ColorSendPlan.hueOf((rgb(128, 128, 128)).argb))
        assertTrue(ColorSendPlan.hueOf((rgb(255, 0, 1)).argb) in 0..359)
        assertEquals(60, ColorSendPlan.hueOf((rgb(255, 255, 0)).argb))
        assertEquals(180, ColorSendPlan.hueOf((rgb(0, 255, 255)).argb))
        // 359.76 degrees rounds to 360 and wraps to 0; 359 and 358 stay
        assertEquals(0, ColorSendPlan.hueOf((rgb(255, 0, 1)).argb))
        assertEquals(359, ColorSendPlan.hueOf((rgb(255, 0, 4)).argb))
        assertEquals(358, ColorSendPlan.hueOf((rgb(255, 0, 8)).argb))
    }

    @Test
    fun noColorFieldGivesHue() {
        assertEquals(ColorSendPlan.Hue(120, 40, false), ColorSendPlan.of(rgb(0, 255, 0), 40, false))
    }

    @Test
    fun whiteIsAlwaysHueWhite() {
        val plan = ColorSendPlan.of(ColorValue.Rgb(ColorCommands.WHITE), 70, true)
        assertEquals(ColorSendPlan.Hue(0, 70, true), plan)
    }

    @Test
    fun kelvinStaysAndHasNoFallback() {
        val plan = ColorSendPlan.of(ColorValue.Kelvin(30), 50, true)
        assertEquals(ColorSendPlan.Kelvin(30), plan)
        assertNull(ColorSendPlan.fallback(plan))
        assertNull(ColorSendPlan.fallback(ColorSendPlan.Hue(1, 2, false)))
    }

    @Test
    fun jsonFallsBackToTheSameColourAsHue() {
        assertEquals(ColorSendPlan.Hue(240, 33, false), ColorSendPlan.fallback(ColorSendPlan.Json(0, 0, 255, 33)))
    }

    @Test
    fun fallBackDecision() {
        assertFalse(ColorSendPlan.shouldFallBack(true, null))
        assertTrue(ColorSendPlan.shouldFallBack(false, "{\"status\":\"ERR\"}"))
        assertTrue(ColorSendPlan.shouldFallBack(false, null))
        assertFalse(ColorSendPlan.shouldFallBack(false, "{\"status\":\"OK\"}"))
        assertFalse(ColorSendPlan.shouldFallBack(false, "{\"status\":\"ERR\",\"message\":\"WRONG CODE\"}"))
    }

    @Test
    fun brightnessIsClamped() {
        assertEquals(100, ColorSendPlan.brightnessPercent(15, 15))
        assertEquals(53, ColorSendPlan.brightnessPercent(8, 15))
        assertEquals(100, ColorSendPlan.brightnessPercent(0, 15))
        assertEquals(100, ColorSendPlan.brightnessPercent(99, 15))
        assertEquals(40, ColorSendPlan.brightnessPercent(40, 100))
        assertEquals(100, ColorSendPlan.brightnessPercent(0, 100))
        assertEquals(1, ColorSendPlan.brightnessPercent(1, 100))
        assertEquals(100, ColorSendPlan.brightnessPercent(500, 100))
    }

    @Test
    fun memoRemembersAFailedDevice() {
        ColorJsonSupport.clear()
        val json = "{\"Color\":\"{}\"}"
        assertTrue(ColorJsonSupport.capable(json, "s", 4))
        ColorJsonSupport.markFailed("s", 4)
        assertFalse(ColorJsonSupport.capable(json, "s", 4))
        assertTrue(ColorJsonSupport.capable(json, "s", 5))
        assertFalse(ColorJsonSupport.capable("{}", "s", 5))
        ColorJsonSupport.clear()
    }

    @Test
    fun rawLevelScalesThePercent() {
        assertEquals(100, ColorSendPlan.rawLevel(100, 0))
        assertEquals(50, ColorSendPlan.rawLevel(50, -1))
        assertEquals(16, ColorSendPlan.rawLevel(50, 32))
        assertEquals(1, ColorSendPlan.rawLevel(1, 15))  // round would give 0, which is off
        assertEquals(15, ColorSendPlan.rawLevel(100, 15))
    }

    @Test
    fun setOnAnRgbLampSendsOneColourCarryingTheBrightness() {
        val value = ColorValue.Rgb(0xFF102030.toInt())
        assertEquals(ColorSendPlan.SetPlan(sendColour = true, sendLevel = false), ColorSendPlan.setPlan(value, true))
        assertEquals(40, (ColorSendPlan.of(value, 40, true) as ColorSendPlan.Json).brightness)
        assertEquals(40, (ColorSendPlan.of(value, 40, false) as ColorSendPlan.Hue).brightness)
    }

    @Test
    fun setOnAKelvinLampSendsTheKelvinAndTheLevel() {
        assertEquals(ColorSendPlan.SetPlan(true, true), ColorSendPlan.setPlan(ColorValue.Kelvin(30), true))
        assertEquals(ColorSendPlan.SetPlan(true, false), ColorSendPlan.setPlan(ColorValue.Kelvin(30), false))
    }

    @Test
    fun setWithoutAColourSendsOnlyAChangedLevel() {
        assertEquals(ColorSendPlan.SetPlan(false, true), ColorSendPlan.setPlan(null, true))
        assertEquals(ColorSendPlan.SetPlan(false, false), ColorSendPlan.setPlan(null, false))
    }
}
