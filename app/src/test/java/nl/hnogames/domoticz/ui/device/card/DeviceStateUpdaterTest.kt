package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticz.ui.device.DeviceFixtures.FakeLabels
import nl.hnogames.domoticz.ui.device.DeviceFixtures.device
import nl.hnogames.domoticzapi.DomoticzValues.Device.Blind.Action
import nl.hnogames.domoticzapi.DomoticzValues.Device.Blind.State
import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceStateUpdaterTest {
    private fun dimmer(level: Int = 60, max: Int = 100, status: String = "Off") =
        device(switchTypeVal = 7, status = status) { put("LevelInt", level); put("MaxDimLevel", max) }

    @Test
    fun aDimmerSwitchedOnShowsItsLevelLikeTheServer() {
        val d = dimmer(level = 6, max = 15)
        DeviceStateUpdater.applySwitch(d, true)
        assertEquals("Set Level: 40 %", d.status)
        assertEquals("Set Level: 40 %", d.data)
    }

    @Test
    fun aDimmerAtLevelZeroOrSwitchedOffGetsThePlainText() {
        val zero = dimmer(level = 0)
        DeviceStateUpdater.applySwitch(zero, true)
        assertEquals("On", zero.status)
        val off = dimmer(level = 50, status = "Set Level: 50 %")
        DeviceStateUpdater.applySwitch(off, false)
        assertEquals("Off", off.status)
        assertEquals("Off", off.data)
    }

    @Test
    fun aPlainSwitchGetsOnAndOffInStatusAndData() {
        val d = device(switchTypeVal = 0, status = "Off")
        DeviceStateUpdater.applySwitch(d, true)
        assertEquals("On", d.status)
        assertEquals("On", d.data)
    }

    @Test
    fun aBlindActionSetsStatusAndData() {
        val d = device(switchTypeVal = 3, status = "Open")
        DeviceStateUpdater.applyBlind(d, Action.DOWN)
        assertEquals(State.CLOSED, d.status)
        assertEquals(State.CLOSED, d.data)
        DeviceStateUpdater.applyBlind(d, Action.STOP)
        assertEquals(State.STOPPED, d.status)
        assertEquals(State.STOPPED, d.data)
    }

    @Test
    fun theSnapshotRestoresStatusDataAndLevel() {
        val d = dimmer(level = 40, status = "Set Level: 40 %")
        val before = Triple(d.status, d.data, d.level)
        DeviceStateUpdater.applySwitch(d, false).restore()
        assertEquals(before, Triple(d.status, d.data, d.level))
        DeviceStateUpdater.applyBlind(d, Action.UP).restore()
        assertEquals(before, Triple(d.status, d.data, d.level))
        DeviceStateUpdater.applySelector(d, 20, FakeLabels).restore()
        assertEquals(before, Triple(d.status, d.data, d.level))
    }

    @Test
    fun aSelectorGetsItsLevelAndLabel() {
        val d = device(switchTypeVal = 18, status = "Set Level: 10 %") { put("LevelNames", "Off|Low|Mid|High"); put("LevelInt", 10) }
        DeviceStateUpdater.applySelector(d, 30, FakeLabels)
        assertEquals(30, d.level)
        assertEquals("High", d.status)
    }
}
