package nl.hnogames.domoticz.ui.graph

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class ChartPaletteTest {
    private fun lum(c: Int): Double {
        fun ch(v: Int): Double {
            val x = v / 255.0
            return if (x <= 0.03928) x / 12.92 else ((x + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * ch((c shr 16) and 0xFF) + 0.7152 * ch((c shr 8) and 0xFF) + 0.0722 * ch(c and 0xFF)
    }

    private fun contrast(a: Int, b: Int): Double {
        val la = lum(a)
        val lb = lum(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    @Test
    fun everyLightHueReads3To1OnTheLightSurface() {
        for (h in ChartPalette.hues(false)) assertTrue("%06X".format(h and 0xFFFFFF), contrast(h, 0xFFFEF7FF.toInt()) >= 3.0)
    }

    @Test
    fun everyDarkHueReads3To1OnTheDarkSurface() {
        for (h in ChartPalette.hues(true)) assertTrue("%06X".format(h and 0xFFFFFF), contrast(h, 0xFF141218.toInt()) >= 3.0)
    }

    @Test
    fun bothSetsFillTheSameSlots() {
        assertEquals(6, ChartPalette.hues(false).size)
        assertEquals(6, ChartPalette.hues(true).size)
    }

    @Test
    fun theHueArraysAreCopies() {
        ChartPalette.hues(false)[0] = 0
        assertTrue(ChartPalette.hues(false)[0] != 0)
    }
}
