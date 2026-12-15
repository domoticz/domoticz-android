package nl.hnogames.domoticz.ui.energy

import nl.hnogames.domoticzapi.Containers.EnergyBalanceInfo
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TodayBalanceTest {
    private val d = 1e-9

    private fun fixture(): EnergyBalanceInfo {
        val s = javaClass.classLoader!!.getResourceAsStream("energy/getenergybalance.json")
            ?: error("missing test resource energy/getenergybalance.json")
        return EnergyBalanceInfo.parse(JSONObject(s.readBytes().toString(Charsets.UTF_8)))
    }

    private fun readings(
        imp: Double? = null, exp: Double? = null, solar: Double? = null, bIn: Double? = null, bOut: Double? = null,
        battery: Boolean = false,
    ) = EnergyReadings(
        grid = GridReading(null, null, imp, exp, null, null, true),
        solar = solar?.let { SolarReading(null, it) },
        battery = if (battery) BatteryReading(null, null, bIn, bOut) else null,
        gas = null, water = null, outsideTempC = null, text = null, extras = emptyList(), missingIds = emptyList(),
    )

    @Test
    fun serverValuesWin() {
        val t = TodayBalance.from(fixture(), readings(imp = 1.0, exp = 2.0, solar = 3.0))
        assertEquals(34.5469, t.importKwh!!, d)
        assertEquals(1.25, t.exportKwh!!, d)
        assertEquals(40.2, t.houseKwh!!, d)
        assertEquals(5.5, t.solarKwh!!, d)
        assertEquals(34.1, t.fromGridKwh!!, d)
        assertEquals(1.5, t.fromSolarKwh!!, d)
        assertEquals(2.8, t.fromBatteryKwh!!, d)
        assertEquals(0.153, t.selfSufficiency!!, d)
        assertFalse(t.estimated)
    }

    @Test
    fun fallbackFromCounters() {
        val t = TodayBalance.from(null, readings(imp = 10.0, exp = 2.0, solar = 6.0, bIn = 1.0, bOut = 3.0, battery = true))
        assertEquals(16.0, t.houseKwh!!, d)
        assertEquals((16.0 - 10.0) / 16.0, t.selfSufficiency!!, d)
        assertEquals(10.0, t.fromGridKwh!!, d)
        assertEquals(3.0, t.fromBatteryKwh!!, d)
        assertEquals(3.0, t.fromSolarKwh!!, d)
        assertTrue(t.estimated)
    }

    @Test
    fun selfSufficiencyClampedAndNull() {
        val low = TodayBalance.from(null, readings(imp = 10.0))
        assertEquals(0.0, low.selfSufficiency!!, d)
        val none = TodayBalance.from(null, EnergyReadings(null, null, null, null, null, null, null, emptyList(), emptyList()))
        assertNull(none.selfSufficiency)
        assertNull(none.houseKwh)
        assertFalse(none.estimated)
        val b = EnergyBalanceInfo().apply { selfSufficiency = 140.0; house = 10.0; importKwh = 1.0 }
        assertEquals(1.0, TodayBalance.from(b, readings()).selfSufficiency!!, d)
        b.selfSufficiency = -5.0
        assertEquals(0.0, TodayBalance.from(b, readings()).selfSufficiency!!, d)
    }

    @Test
    fun estimatedWhenPartlyServer() {
        val b = EnergyBalanceInfo().apply { importKwh = 4.0; house = 5.0 }
        val t = TodayBalance.from(b, readings(exp = 1.0))
        assertTrue(t.estimated)
        assertEquals(1.0, t.exportKwh!!, d)
        assertEquals(0.2, t.selfSufficiency!!, d)
        val full = EnergyBalanceInfo().apply {
            importKwh = 4.0; export = 0.0; house = 5.0; solar = 1.0; gridToHouse = 4.0; solarToHouse = 1.0
            batteryToHouse = 0.0; selfSufficiency = 20.0
        }
        assertFalse(TodayBalance.from(full, readings()).estimated)
    }
}
