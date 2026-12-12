package nl.hnogames.domoticz.ui.device.color

import org.junit.Assert.assertEquals
import org.junit.Test

class ColorLightModeTest {
    @Test
    fun rgbSubTypes() {
        assertEquals(ColorLightMode.RGB, ColorLightMode.of("RGB"))
        assertEquals(ColorLightMode.RGB, ColorLightMode.of("RGBW"))
        assertEquals(ColorLightMode.RGB, ColorLightMode.of("RGBWZ"))
    }

    @Test
    fun rgbwwSubTypes() {
        assertEquals(ColorLightMode.RGBWW, ColorLightMode.of("RGBWW"))
        assertEquals(ColorLightMode.RGBWW, ColorLightMode.of("RGBWWZ"))
        assertEquals(ColorLightMode.RGBWW, ColorLightMode.of("RGBCWWW"))
    }

    @Test
    fun warmWhite() {
        assertEquals(ColorLightMode.WW, ColorLightMode.of("WW"))
        assertEquals(ColorLightMode.WW, ColorLightMode.of("WWZ"))
    }

    @Test
    fun missingSubTypeIsRgb() {
        assertEquals(ColorLightMode.RGB, ColorLightMode.of(null))
        assertEquals(ColorLightMode.RGB, ColorLightMode.of(""))
    }

    @Test
    fun everyColourLightSubTypeGetsAMode() {
        // a colour light (DeviceUiMapper.dimmer) starts with RGB or WW; each has the control it needs
        for (sub in listOf("RGB", "RGBW", "RGBWW", "WW", "RGBWZ")) {
            val mode = ColorLightMode.of(sub)
            assertEquals(sub, true, mode.hasPalette || mode.hasKelvin)
        }
        assertEquals(true, ColorLightMode.RGBWW.hasPalette && ColorLightMode.RGBWW.hasKelvin)
    }
}
