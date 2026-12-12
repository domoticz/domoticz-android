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

    @Test
    fun whitesAreNamedByTemperature() {
        assertEquals(R.string.color_name_cool_white, ColorNames.of(ColorValue.Kelvin(0)))
        assertEquals(R.string.color_name_neutral_white, ColorNames.of(ColorValue.Kelvin(50)))
        assertEquals(R.string.color_name_warm_white, ColorNames.of(ColorValue.Kelvin(100)))
        assertEquals(R.string.color_name_neutral_white, name(ColorCommands.WHITE))
    }
}
