package nl.hnogames.domoticz.ui.energy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EnergyUnitsTest {
    private fun p(s: String?) = EnergyUnits.parse(s)

    @Test
    fun parsesSamples() {
        assertEquals(Quantity(705.0, EnergyUnit.W), p("705 Watt"))
        assertEquals(Quantity(6.0, EnergyUnit.W), p("6 W"))
        assertEquals(Quantity(0.0, EnergyUnit.KWH), p("-0.000 kWh"))
        assertEquals(Quantity(50.0, EnergyUnit.LITER), p("50 Liter"))
        assertEquals(Quantity(0.044, EnergyUnit.M3), p("0.044 m3"))
        assertEquals(Quantity(99.0, EnergyUnit.PERCENT), p("99%"))
        assertEquals(Quantity(949.880, EnergyUnit.M3), p("949.880 m3"))
        assertEquals(Quantity(20146.088, EnergyUnit.NONE), p("20146.088"))
        assertEquals(Quantity(11.0, EnergyUnit.CELSIUS), p("11.0 C"))
    }

    @Test
    fun toleratesBlanksCaseAndSign() {
        assertEquals(Quantity(5.0, EnergyUnit.KW), p("  5 KW "))
        assertEquals(Quantity(-332.0, EnergyUnit.W), p("-332 watt"))
        assertEquals(Quantity(3.0, EnergyUnit.WH), p("+3wh"))
        assertEquals(Quantity(1.5, EnergyUnit.LITER), p("1.5 l"))
    }

    @Test
    fun signedZeroIsPositive() {
        assertEquals(java.lang.Double.doubleToLongBits(0.0), java.lang.Double.doubleToLongBits(p("-0.000")!!.value))
    }

    @Test
    fun junkIsNull() {
        assertNull(p(null))
        assertNull(p(""))
        assertNull(p("   "))
        assertNull(p("Heating - heatpump only"))
        assertNull(p("11623363;8522725;1682235"))
        assertNull(p("12 parsecs"))
        assertNull(p("kWh"))
    }

    @Test
    fun conversions() {
        assertEquals(1500.0, EnergyUnits.watts(p("1.5 kW"))!!, 1e-9)
        assertEquals(7.0, EnergyUnits.watts(p("7 W"))!!, 1e-9)
        assertNull(EnergyUnits.watts(p("7 kWh")))
        assertEquals(2.5, EnergyUnits.kwh(p("2500 Wh"))!!, 1e-9)
        assertEquals(20146.088, EnergyUnits.kwh(p("20146.088"))!!, 1e-9)
        assertNull(EnergyUnits.kwh(p("5 W")))
        assertNull(EnergyUnits.kwh(null))
    }

    @Test
    fun liters() {
        val m3 = p("0.5 m3")!!
        assertEquals(Quantity(500.0, EnergyUnit.LITER), EnergyUnits.liters(m3, true))
        assertEquals(m3, EnergyUnits.liters(m3, false))
        val l = p("50 Liter")!!
        assertEquals(l, EnergyUnits.liters(l, true))
    }

    @Test
    fun hugeValuesAreRejectedOrHandled() {
        assertNull(EnergyUnits.parse("9".repeat(400) + " Watt"))
        assertNull(EnergyUnits.parse("9".repeat(400)))
        val big = Quantity(1e306, EnergyUnit.KW)
        assertNull(EnergyUnits.watts(big))
        assertNull(EnergyUnits.kwh(Quantity(Double.POSITIVE_INFINITY, EnergyUnit.KWH)))
        val m3 = Quantity(1e306, EnergyUnit.M3)
        assertEquals(m3, EnergyUnits.liters(m3, true))
    }
}
