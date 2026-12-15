package nl.hnogames.domoticz.ui.energy

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class EnergyFormatTest {
    private val en = EnergyFormat(Locale.US)
    private val nl = EnergyFormat(Locale.forLanguageTag("nl-NL"))
    private val de = EnergyFormat(Locale.GERMANY)

    @Test
    fun power() {
        assertEquals("705 W", en.power(705.0))
        assertEquals("0 W", en.power(0.0))
        assertEquals("1.2 kW", en.power(1200.0))
        assertEquals("1,2 kW", nl.power(1200.0))
        assertEquals("1,2 kW", de.power(1234.0))
        assertEquals("-1.5 kW", en.power(-1500.0))
        assertEquals("-705 W", en.power(-705.0))
    }

    @Test
    fun signedZero() {
        assertEquals("0 W", en.power(-0.0))
        assertEquals("0.00 kWh", en.kwh(-0.0004))
    }

    @Test
    fun kwh() {
        assertEquals("34.61 kWh", en.kwh(34.606))
        assertEquals("34,61 kWh", nl.kwh(34.606))
        assertEquals("20.146,09 kWh", de.kwh(20146.088))
        assertEquals("20,146.09 kWh", en.kwh(20146.088))
    }

    @Test
    fun gasAndWater() {
        assertEquals("0.044 m³", en.gas(0.044))
        assertEquals("0,044 m³", nl.gas(0.044))
        assertEquals("50 L", en.waterLiters(50.0))
        assertEquals("1.234 L".replace('.', ','), de.waterLiters(1234.0).replace('.', ','))
        assertEquals("949.880 m³", en.waterM3(949.88))
        assertEquals("949,880 m³", de.waterM3(949.88))
        assertEquals("50 L", en.water(Quantity(50.0, EnergyUnit.LITER)))
        assertEquals("0,500 m³", nl.water(Quantity(0.5, EnergyUnit.M3)))
    }

    @Test
    fun percent() {
        assertEquals("99%", en.percent(99.0))
        assertEquals("99%", de.percent(99.0))
    }

    @Test
    fun nonFiniteDoesNotThrow() {
        assertEquals("– kWh", en.kwh(Double.NaN))
        assertEquals("– kW", en.power(Double.POSITIVE_INFINITY))
        assertEquals("– kW", en.power(Double.NaN))
        assertEquals("– kW", en.power(Double.NEGATIVE_INFINITY))
    }
}
