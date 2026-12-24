package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.ui.device.color.ColorValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoutineColorTest {
    @Test
    fun whatIsStoredIsReadBack() {
        val red = ColorValue.Rgb(0xFFFF0000.toInt())
        assertEquals("rgb:FF0000", RoutineColor.encode(red))
        assertEquals("rgb:00000F", RoutineColor.encode(ColorValue.Rgb(0xFF00000F.toInt())))
        for (value in listOf(red, ColorValue.Kelvin(0), ColorValue.Kelvin(100))) {
            assertEquals(value, RoutineColor.decode(RoutineColor.encode(value)))
        }
        assertNull(RoutineColor.decode("hsv:1"))
        assertNull(RoutineColor.decode("kelvin:1000"))
    }

    @Test
    fun brightnessIsAWholePercentage() {
        assertEquals(1, RoutineColor.brightness(1.0))
        assertEquals(100, RoutineColor.brightness(100.0))
        for (bad in listOf(null, 0.0, 100.5, -1.0, Double.NaN)) assertNull(RoutineColor.brightness(bad))
    }
}
