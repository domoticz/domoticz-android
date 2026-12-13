package nl.hnogames.domoticz.ui.device.color

import nl.hnogames.domoticz.R
import org.junit.Assert.assertEquals
import org.junit.Test

class ColorNamesTest {
    private fun name(argb: Int) = ColorNames.of(ColorValue.Rgb(argb))

    @Test
    fun primariesHaveTheirNames() {
        assertEquals(R.string.color_name_red, name(0xFFFF0000.toInt()))
        assertEquals(R.string.color_name_green, name(0xFF00FF00.toInt()))
        assertEquals(R.string.color_name_blue, name(0xFF0000FF.toInt()))
        assertEquals(R.string.color_name_yellow, name(0xFFFFFF00.toInt()))
        assertEquals(R.string.color_name_cyan, name(0xFF00FFFF.toInt()))
        assertEquals(R.string.color_name_magenta, name(0xFFFF00FF.toInt()))
        assertEquals(R.string.color_name_orange, name(0xFFFF8800.toInt()))
        assertEquals(R.string.color_name_purple, name(0xFF8000FF.toInt()))
    }

    private fun hue(r: Int, g: Int, b: Int) = name((0xFF shl 24) or (r shl 16) or (g shl 8) or b)

    @Test
    fun hueBoundaries() {
        // 14 degrees is still red, 15 is orange
        assertEquals(14, ColorSendPlan.hueOf(0xFFFF3C00.toInt()))
        assertEquals(R.string.color_name_red, hue(255, 60, 0))
        assertEquals(15, ColorSendPlan.hueOf(0xFFFF4000.toInt()))
        assertEquals(R.string.color_name_orange, hue(255, 64, 0))
        // 344 is pink, 345 is red again; 359 and 0 are red
        assertEquals(344, ColorSendPlan.hueOf(0xFFFF0044.toInt()))
        assertEquals(R.string.color_name_pink, hue(255, 0, 68))
        assertEquals(345, ColorSendPlan.hueOf(0xFFFF0040.toInt()))
        assertEquals(R.string.color_name_red, hue(255, 0, 64))
        assertEquals(359, ColorSendPlan.hueOf(0xFFFF0004.toInt()))
        assertEquals(R.string.color_name_red, hue(255, 0, 4))
        assertEquals(R.string.color_name_red, hue(255, 0, 0))
    }

    @Test
    fun saturationEdge() {
        // (200 - 170) / 200 is 0.15: a colour; 29 / 200 is grey
        assertEquals(R.string.color_name_red, hue(200, 170, 170))
        assertEquals(R.string.color_name_neutral_white, hue(200, 171, 171))
    }

    @Test
    fun blackIsNotAWhite() {
        assertEquals(R.string.color_name_black, hue(0, 0, 0))
        assertEquals(R.string.color_name_black, hue(30, 30, 30))
        assertEquals(R.string.color_name_neutral_white, hue(60, 60, 60))
    }

    @Test
    fun kelvinBoundaries() {
        assertEquals(R.string.color_name_cool_white, ColorNames.of(ColorValue.Kelvin(29)))
        assertEquals(R.string.color_name_neutral_white, ColorNames.of(ColorValue.Kelvin(30)))
        assertEquals(R.string.color_name_neutral_white, ColorNames.of(ColorValue.Kelvin(70)))
        assertEquals(R.string.color_name_warm_white, ColorNames.of(ColorValue.Kelvin(71)))
    }

    @Test
    fun aVeryDarkSaturatedColourIsStillNamedBlack() {
        // documented simplification: only the brightness counts, so (35, 0, 0) is Black
        assertEquals(R.string.color_name_black, name(0xFF230000.toInt()))
    }

    @Test
    fun whitesAreNamedByTemperature() {
        assertEquals(R.string.color_name_cool_white, ColorNames.of(ColorValue.Kelvin(0)))
        assertEquals(R.string.color_name_neutral_white, ColorNames.of(ColorValue.Kelvin(50)))
        assertEquals(R.string.color_name_warm_white, ColorNames.of(ColorValue.Kelvin(100)))
        assertEquals(R.string.color_name_neutral_white, name(ColorCommands.WHITE))
    }
}
