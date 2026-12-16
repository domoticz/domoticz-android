package nl.hnogames.domoticz.ui.energy

import org.junit.Assert.assertEquals
import org.junit.Test

class EnergyIconsTest {
    @Test
    fun mapped() {
        assertEquals(listOf("dz_directions_car_fill"), EnergyIcons.candidates("car"))
        assertEquals(listOf("dz_mode_heat_fill"), EnergyIcons.candidates("heater"))
        assertEquals(listOf("dz_electric_meter_fill", "dz_bolt_fill"), EnergyIcons.candidates("power"))
        assertEquals(listOf("dz_heat_pump_fill"), EnergyIcons.candidates("wave"))
        assertEquals(listOf("dz_heat_pump_fill"), EnergyIcons.candidates(" Wave "))
    }

    @Test
    fun unknownFallsBack() {
        assertEquals(listOf("lamp", "dz_lamp_fill", "dz_bolt_fill"), EnergyIcons.candidates("lamp"))
        assertEquals(listOf("dz_bolt_fill"), EnergyIcons.candidates(null))
        assertEquals(listOf("dz_bolt_fill"), EnergyIcons.candidates(""))
    }

    @Test
    fun invalidNamesFallBack() {
        val fb = listOf("dz_bolt_fill")
        assertEquals(fb, EnergyIcons.candidates("android:drawable/x"))
        assertEquals(fb, EnergyIcons.candidates("string/app_name"))
        assertEquals(fb, EnergyIcons.candidates(""))
        assertEquals(fb, EnergyIcons.candidates("a".repeat(65)))
        assertEquals(listOf("a".repeat(64), "dz_${"a".repeat(64)}_fill", "dz_bolt_fill"), EnergyIcons.candidates("a".repeat(64)))
    }

    @Test
    fun namesAreLowercased() {
        assertEquals(listOf("lamp", "dz_lamp_fill", "dz_bolt_fill"), EnergyIcons.candidates("Lamp"))
    }
}
