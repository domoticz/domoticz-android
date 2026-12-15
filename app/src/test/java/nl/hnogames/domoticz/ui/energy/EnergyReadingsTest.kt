package nl.hnogames.domoticz.ui.energy

import nl.hnogames.domoticzapi.Containers.EnergyDashboardInfo
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EnergyReadingsTest {
    private val devices: Map<Int, DeviceFields> by lazy {
        val text = javaClass.classLoader!!.getResourceAsStream("energy/getdevices_energy.json")!!
            .readBytes().toString(Charsets.UTF_8)
        DeviceJson.parseResult(JSONObject(text))
    }

    private fun setup(json: String) = EnergySetup.from(EnergyDashboardInfo.parse(JSONObject(json)))

    private val full = """{"idP1":1417,"idSolar":1661,"idBatteryWatt":2169,"idBatterySoc":2170,
        "idGas":1434,"idWater":1536,"idOutsideTempSensor":1452,"idTextSensor":1672,
        "idExtra1":2174,"Extra1Icon":"car","idExtra2":1685,"Extra2Icon":"heater","Extra2Field":"Usage",
        "ConvertWaterM3ToLiter":false}"""

    @Test
    fun fixtureLoads() {
        assertEquals(10, devices.size)
        assertEquals(2, devices[1536]!!.switchTypeVal)
    }

    @Test
    fun setupSlots() {
        val s = setup(full)
        assertFalse(s.isEmpty)
        assertEquals(1417, s.p1)
        assertEquals(listOf(1, 2), s.extras.map { it.slot })
        assertEquals("Usage", s.extras[0].field)
        assertEquals(10, s.deviceIds().size)
        assertTrue(setup("{}").isEmpty)
    }

    @Test
    fun readings() {
        val r = EnergyReadings.from(setup(full), devices)
        val g = r.grid!!
        assertTrue(g.isP1)
        assertEquals(705.0, g.importW!!, 0.0)
        assertEquals(0.0, g.exportW!!, 0.0)
        assertEquals(34.606, g.todayImportKwh!!, 1e-9)
        assertEquals(0.0, g.todayExportKwh!!, 1e-9)
        assertEquals(20146.088, g.meterImportKwh!!, 1e-9)
        assertEquals(5620.832, g.meterExportKwh!!, 1e-9)

        assertEquals(Quantity(0.044, EnergyUnit.M3), r.gas!!.today)
        assertEquals(Quantity(6189.728, EnergyUnit.M3), r.gas!!.total)
        assertEquals(Quantity(50.0, EnergyUnit.LITER), r.water!!.today)
        assertEquals(Quantity(949.880, EnergyUnit.M3), r.water!!.total)

        assertEquals(6.0, r.solar!!.watts!!, 0.0)
        assertEquals(0.0, r.solar!!.todayKwh!!, 0.0)
        assertEquals(0.0, r.battery!!.watts!!, 0.0)
        assertEquals(99.0, r.battery!!.socPercent!!, 0.0)
        assertEquals(11.0, r.outsideTempC!!, 0.0)
        assertEquals("Heating - heatpump only", r.text)

        assertEquals(2, r.extras.size)
        assertEquals("car", r.extras[0].iconName)
        assertEquals(0.0, r.extras[0].watts!!, 0.0)
        assertEquals("heater", r.extras[1].iconName)
        assertEquals(332.0, r.extras[1].watts!!, 0.0)
        assertTrue(r.missingIds.isEmpty())
    }

    @Test
    fun waterConvertedToLiter() {
        val s = setup(full.replace("\"ConvertWaterM3ToLiter\":false", "\"ConvertWaterM3ToLiter\":true"))
        val w = EnergyReadings.from(s, devices).water!!
        assertEquals(Quantity(50.0, EnergyUnit.LITER), w.today)
        assertEquals(Quantity(949880.0, EnergyUnit.LITER), w.total)
    }

    @Test
    fun nonP1MeterHasNoExport() {
        val r = EnergyReadings.from(setup("""{"idP1":2174}"""), devices)
        assertFalse(r.grid!!.isP1)
        assertEquals(0.0, r.grid!!.importW!!, 0.0)
        assertNull(r.grid!!.exportW)
        assertNull(r.grid!!.todayExportKwh)
        assertNull(r.grid!!.meterExportKwh)
    }

    @Test
    fun batteryPowerFromUsageWhenDataIsEnergy() {
        val d = DeviceFields(9, "General", "kWh", 0, mapOf("Usage" to "-250 Watt", "Data" to "12.5 kWh"))
        val r = EnergyReadings.from(setup("""{"idBatteryWatt":9}"""), mapOf(9 to d))
        assertEquals(-250.0, r.battery!!.watts!!, 0.0)
    }

    @Test
    fun extraSubtitleAndDefaults() {
        val d = DeviceFields(7, "General", "kWh", 0, mapOf("Usage" to "400 Watt", "CounterToday" to "1.5 kWh", "Data" to "x"))
        val r = EnergyReadings.from(setup("""{"idExtra1":7,"idExtra2":7}"""), mapOf(7 to d))
        assertEquals("1.5 kWh", r.extras[0].subtitle) // Extra1 = Usage
        assertEquals(400.0, r.extras[0].watts!!, 0.0)
        assertNull(r.extras[1].subtitle) // Extra2 = CounterToday
        assertEquals("1.5 kWh", r.extras[1].value)
    }

    @Test
    fun missingDevice() {
        val r = EnergyReadings.from(setup("""{"idP1":1417,"idGas":4242}"""), devices)
        assertEquals(listOf(4242), r.missingIds)
        assertNull(r.gas)
        assertEquals(705.0, r.grid!!.importW!!, 0.0)
    }
}
