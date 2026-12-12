package nl.hnogames.domoticz.ui.device.color

import org.junit.Assert.assertEquals
import org.junit.Test

class ColorPresetsTest {
    @Test
    fun defaultsFollowTheMode() {
        assertEquals(6, ColorPresets.defaults(ColorLightMode.RGB).size)
        assertEquals(true, ColorPresets.defaults(ColorLightMode.RGB).all { it is ColorValue.Rgb })
        assertEquals(3, ColorPresets.defaults(ColorLightMode.WW).size)
        assertEquals(true, ColorPresets.defaults(ColorLightMode.WW).all { it is ColorValue.Kelvin })
        assertEquals(9, ColorPresets.defaults(ColorLightMode.RGBWW).size)
    }

    @Test
    fun chipsAreThePresetsWithoutRecents() {
        assertEquals(ColorPresets.defaults(ColorLightMode.RGB), ColorPresets.chips(emptyList(), ColorLightMode.RGB))
        // a recent of the other lamp type does not count
        assertEquals(
            ColorPresets.defaults(ColorLightMode.RGB),
            ColorPresets.chips(listOf(ColorValue.Kelvin(5)), ColorLightMode.RGB)
        )
    }

    @Test
    fun chipsAreTheRecentsOnceThereAreAny() {
        val recents = listOf<ColorValue>(ColorValue.Rgb(0xFF123456.toInt()), ColorValue.Kelvin(5))
        assertEquals(listOf<ColorValue>(ColorValue.Rgb(0xFF123456.toInt())), ColorPresets.chips(recents, ColorLightMode.RGB))
        assertEquals(listOf<ColorValue>(ColorValue.Kelvin(5)), ColorPresets.chips(recents, ColorLightMode.WW))
    }
}
