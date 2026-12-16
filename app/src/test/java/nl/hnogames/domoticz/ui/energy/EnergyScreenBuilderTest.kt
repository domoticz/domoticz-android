package nl.hnogames.domoticz.ui.energy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EnergyScreenBuilderTest {
    private val f = EnergyTestData.format

    private fun cards(json: String = EnergyTestData.FULL, devices: Map<Int, DeviceFields> = EnergyTestData.devices(), withBalance: Boolean = true): List<EnergyCard> {
        val setup = EnergyTestData.setup(json)
        val r = EnergyReadings.from(setup, devices)
        val b = if (withBalance) TodayBalance.from(EnergyTestData.balance(), r) else null
        return EnergyScreenBuilder.build(setup, r, b, f)
    }

    private inline fun <reified T : EnergyCard> List<EnergyCard>.one(): T? = filterIsInstance<T>().singleOrNull()

    @Test
    fun fullSetupShowsEveryCardInOrder() {
        val c = cards()
        assertEquals(
            listOf("status", "flow", "grid", "balance", "solar", "battery", "gas", "water", "extra1", "extra2",
                "weekELECTRICITY", "weekGAS", "weekWATER"),
            c.map { it.key },
        )
    }

    @Test
    fun weekCardsFollowTheConfiguredMeters() {
        val c = cards()
        val weeks = c.filterIsInstance<EnergyCard.Week>()
        assertEquals(listOf(1417, 1434, 1536), weeks.map { it.idx })
        assertEquals(WeekUnit.KWH, weeks[0].unit)
        assertNull(weeks[0].data)
        assertEquals(WeekUnit.M3, weeks[2].unit)
        assertEquals(WeekUnit.LITER, cards(EnergyTestData.FULL.replace("\"ConvertWaterM3ToLiter\":false", "\"ConvertWaterM3ToLiter\":true"))
            .filterIsInstance<EnergyCard.Week>().last().unit)
        assertTrue(cards("""{"idSolar":1661}""").none { it is EnergyCard.Week })
        assertEquals(listOf("weekGAS"), cards("""{"idGas":1434}""").filter { it is EnergyCard.Week }.map { it.key })
    }

    @Test
    fun aMeterWithoutDeviceHasNoWeekCard() {
        val devices = EnergyTestData.devices().filterKeys { it != 1434 }
        assertTrue(cards(devices = devices).none { it.key == "weekGAS" })
    }

    @Test
    fun notConfiguredGivesNoCards() {
        assertTrue(cards("{}").isEmpty())
        assertTrue(cards("""{"idP1":-1,"idSolar":0}""").isEmpty())
    }

    @Test
    fun statusNeedsTempTextOrTime() {
        val none = """{"idP1":1417}"""
        assertNull(cards(none).one<EnergyCard.Status>())
        // the outside sensor exists but the flag is off
        assertNull(cards("""{"idP1":1417,"idOutsideTempSensor":1452}""").one<EnergyCard.Status>())
        val temp = cards("""{"idP1":1417,"idOutsideTempSensor":1452,"DisplayOutsideTemp":true}""").one<EnergyCard.Status>()!!
        assertEquals("11.0 °C", temp.outsideTemp)
        assertFalse(temp.showTime)
        val text = cards("""{"idP1":1417,"idTextSensor":1672}""").one<EnergyCard.Status>()!!
        assertEquals("Heating - heatpump only", text.text)
        assertTrue(cards("""{"idP1":1417,"DisplayTime":true}""").one<EnergyCard.Status>()!!.showTime)
    }

    @Test
    fun flowNeedsGridSolarOrBattery() {
        assertNull(cards("""{"idGas":1434}""").one<EnergyCard.Flow>())
        val flow = cards("""{"idSolar":1661}""").one<EnergyCard.Flow>()!!
        assertTrue(flow.hasSolar)
        assertFalse(flow.hasGrid)
        assertFalse(flow.hasBattery)
        val full = cards().one<EnergyCard.Flow>()!!
        assertTrue(full.hasGrid && full.hasSolar && full.hasBattery)
        assertEquals(99.0, full.socPercent!!, 0.0)
        assertEquals(listOf(1, 2), full.extras.map { it.slot })
        assertEquals(332.0, full.extras[1].watts, 0.0)
    }

    @Test
    fun gridHeadlineIsCurrentUsage() {
        val g = cards().one<EnergyCard.Grid>()!!
        assertEquals("705 W", g.usageNow)
        assertEquals("0 W", g.returnNow)
        assertEquals("34.61 kWh", g.todayImport)
        assertEquals("0.00 kWh", g.todayExport)
        assertEquals("20,146.09 kWh", g.meterImport)
        assertEquals("5,620.83 kWh", g.meterExport)
    }

    @Test
    fun balanceShowsHouseSelfSufficiencyAndParts() {
        val b = cards().one<EnergyCard.Balance>()!!
        assertEquals("40.20 kWh", b.house)
        assertEquals(15, b.selfSufficiencyPercent)
        assertEquals(listOf(BalanceSourceKind.SOLAR, BalanceSourceKind.BATTERY, BalanceSourceKind.GRID), b.parts.map { it.kind })
        assertFalse(b.estimated)
        assertNull(cards(withBalance = false).one<EnergyCard.Balance>()?.takeIf { it.house == null })
    }

    @Test
    fun missingDevicesHideTheirCards() {
        val devices = EnergyTestData.devices() - 1434 - 1661 - 2174
        val c = cards(devices = devices)
        assertNull(c.one<EnergyCard.Gas>())
        assertNull(c.one<EnergyCard.Solar>())
        assertNull(c.filterIsInstance<EnergyCard.Extra>().firstOrNull { it.slot == 1 })
        assertNotNull(c.filterIsInstance<EnergyCard.Extra>().firstOrNull { it.slot == 2 })
        assertNotNull(c.one<EnergyCard.Water>())
    }

    @Test
    fun batteryStateAndSoc() {
        val b = cards().one<EnergyCard.Battery>()!!
        assertEquals(BatteryState.IDLE, b.state)
        assertEquals(99, b.socPercent)
    }

    @Test
    fun gasAndWater() {
        assertEquals("0.044 m³", cards().one<EnergyCard.Gas>()!!.today)
        val w = cards().one<EnergyCard.Water>()!!
        assertEquals("50 L", w.today)
        assertEquals("949.880 m³", w.total)
    }
}
