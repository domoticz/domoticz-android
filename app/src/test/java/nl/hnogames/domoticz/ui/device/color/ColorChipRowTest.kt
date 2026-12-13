package nl.hnogames.domoticz.ui.device.color

import org.junit.Assert.assertEquals
import org.junit.Test

class ColorChipRowTest {
    private fun rgb(v: Int) = ColorValue.Rgb(0xFF000000.toInt() or v)

    private val chips = listOf<ColorValue>(rgb(0xFF0000), ColorValue.Kelvin(40), rgb(0x00FF00))

    @Test
    fun theChipOfTheCurrentColourIsChecked() {
        assertEquals(2, ColorChipRow.checkedIndex(chips, rgb(0x00FF00)))
        assertEquals(1, ColorChipRow.checkedIndex(chips, ColorValue.Kelvin(40)))
    }

    @Test
    fun nearColoursCountAsTheSame() {
        assertEquals(0, ColorChipRow.checkedIndex(chips, rgb(0xF80808)))
        assertEquals(1, ColorChipRow.checkedIndex(chips, ColorValue.Kelvin(42)))
    }

    @Test
    fun noMatchOrNoCurrentChecksNothing() {
        assertEquals(-1, ColorChipRow.checkedIndex(chips, rgb(0x0000FF)))
        assertEquals(-1, ColorChipRow.checkedIndex(chips, null))
        assertEquals(-1, ColorChipRow.checkedIndex(emptyList(), rgb(0xFF0000)))
    }

    @Test
    fun swatchColourIsOpaque() {
        assertEquals(0xFFFF0000.toInt(), ColorChipRow.swatchColor(ColorValue.Rgb(0x00FF0000)))
        assertEquals(KelvinColors.at(70), ColorChipRow.swatchColor(ColorValue.Kelvin(70)))
    }
}
