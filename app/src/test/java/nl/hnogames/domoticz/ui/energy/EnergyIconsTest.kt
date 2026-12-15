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
}
