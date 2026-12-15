package nl.hnogames.domoticz.ui.energy

import org.junit.Assert.assertEquals
import org.junit.Test

class PowerFlowTest {
    private val d = 1e-9

    @Test
    fun sampleImportWithTinySolar() {
        val f = PowerFlow.compute(705.0, 6.0, 0.0, null)
        assertEquals(705.0, f.gridToHouse, d)
        assertEquals(6.0, f.solarToHouse, d)
        assertEquals(711.0, f.houseW, d)
        assertEquals(0.0, f.solarToGrid, d)
        assertEquals(0.0, f.gridToBattery, d)
    }

    @Test
    fun exportWithSurplusSolar() {
        val f = PowerFlow.compute(-1500.0, 2000.0, 0.0, null)
        assertEquals(1500.0, f.solarToGrid, d)
        assertEquals(500.0, f.solarToHouse, d)
        assertEquals(0.0, f.gridToHouse, d)
        assertEquals(500.0, f.houseW, d)
    }

    @Test
    fun batteryChargesFromSolarThenGrid() {
        val f = PowerFlow.compute(300.0, 1000.0, 1500.0, 50.0)
        assertEquals(1000.0, f.solarToBattery, d)
        assertEquals(300.0, f.gridToBattery, d)
        assertEquals(0.0, f.gridToHouse, d)
        assertEquals(0.0, f.solarToHouse, d)
        // charge not covered by solar and import: 200 W is unexplained, the house is 0
        assertEquals(0.0, f.houseW, d)
    }

    @Test
    fun solarChargesBatteryBeforeExport() {
        val f = PowerFlow.compute(-200.0, 1000.0, 500.0, 50.0)
        assertEquals(500.0, f.solarToBattery, d)
        assertEquals(200.0, f.solarToGrid, d)
        assertEquals(300.0, f.solarToHouse, d)
    }

    @Test
    fun dischargingBatteryCoversExportThenHouse() {
        val f = PowerFlow.compute(-400.0, 0.0, -1000.0, 60.0)
        assertEquals(400.0, f.batteryToGrid, d)
        assertEquals(600.0, f.batteryToHouse, d)
        assertEquals(0.0, f.gridToHouse, d)
        assertEquals(600.0, f.houseW, d)
    }

    @Test
    fun dischargingBatteryAndImport() {
        val f = PowerFlow.compute(200.0, 100.0, -300.0, 60.0)
        assertEquals(300.0, f.batteryToHouse, d)
        assertEquals(200.0, f.gridToHouse, d)
        assertEquals(100.0, f.solarToHouse, d)
        assertEquals(600.0, f.houseW, d)
    }

    @Test
    fun fullBatteryChargeGoesToHouse() {
        val f = PowerFlow.compute(0.0, 800.0, 300.0, 99.9)
        assertEquals(0.0, f.solarToBattery, d)
        assertEquals(800.0, f.solarToHouse, d)
        val g = PowerFlow.compute(0.0, 800.0, 300.0, 99.8)
        assertEquals(300.0, g.solarToBattery, d)
        assertEquals(500.0, g.solarToHouse, d)
    }

    @Test
    fun negativeNoiseIsClamped() {
        val f = PowerFlow.compute(10.0, -5.0, 0.0, null, listOf(-3.0, null, 40.0))
        assertEquals(0.0, f.solarToHouse, d)
        assertEquals(10.0, f.gridToHouse, d)
        assertEquals(listOf(0.0, 0.0, 40.0), f.extraW)
        val n = PowerFlow.compute(null, null, null, null)
        assertEquals(0.0, n.houseW, d)
    }

    @Test
    fun extrasPassThrough() {
        assertEquals(listOf(1200.0, 5.0), PowerFlow.compute(0.0, 0.0, 0.0, null, listOf(1200.0, 5.0)).extraW)
    }
}
