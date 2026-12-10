package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceFixtures
import nl.hnogames.domoticz.ui.device.UiText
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
        assertEquals("On", d.status)
        assertEquals("High", d.data)
        assertEquals(true, d.statusBoolean)
    }

    @Test
    fun aSelectorAtLevelZeroIsOffForGetStatusBoolean() {
        val d = device(switchTypeVal = 18, status = "Set Level: 20 %") { put("LevelNames", "Off|Low|Mid|High"); put("LevelInt", 20) }
        assertEquals(true, d.statusBoolean)
        DeviceStateUpdater.applySelector(d, 0, FakeLabels)
        assertEquals(0, d.level)
        assertEquals("Off", d.status)
        assertEquals(false, d.statusBoolean)
    }

    @Test
    fun aSelectorWithAHiddenOffGoesOffAtLevelZeroAndShowsTheStatus() {
        val d = device(switchTypeVal = 18, status = "Set Level: 10 %") {
            put("LevelNames", "Off|Low|Mid|High"); put("LevelInt", 10); put("LevelOffHidden", true)
        }
        DeviceStateUpdater.applySelector(d, 0, FakeLabels)
        assertEquals(false, d.statusBoolean)
        val model = DeviceFixtures.mapper().fromDevice(d)
        assertEquals(false, model.isOn)
        assertEquals(UiText.Raw("Off"), model.status)
        assertEquals(null, (model.controls.first() as DeviceControl.Selector).selectedIndex)
    }

    @Test
    fun applyLevelWritesTheSameTextAsASwitchOn() {
        val viaSwitch = dimmer(level = 6, max = 15)
        DeviceStateUpdater.applySwitch(viaSwitch, true)
        val viaLevel = dimmer(level = 1, max = 15)
        DeviceStateUpdater.applyLevel(viaLevel, 6, 15)
        assertEquals(6, viaLevel.level)
        assertEquals(viaSwitch.status, viaLevel.status)
        assertEquals(viaSwitch.data, viaLevel.data)
        assertEquals(true, viaLevel.statusBoolean)
        DeviceStateUpdater.applyLevel(viaLevel, 0, 15)
        assertEquals("Off", viaLevel.status)
        assertEquals(false, viaLevel.statusBoolean)
    }

    @Test
    fun applyLevelSnapshotRestores() {
        val d = dimmer(level = 40, status = "Set Level: 40 %")
        val before = Triple(d.status, d.data, d.level)
        DeviceStateUpdater.applyLevel(d, 80, 100).restore()
        assertEquals(before, Triple(d.status, d.data, d.level))
    }

    @Test
    fun theSnapshotRestoresADimmerThatWasSwitchedOn() {
        val d = dimmer(level = 40, status = "Off")
        val before = Triple(d.status, d.data, d.level)
        val snap = DeviceStateUpdater.applySwitch(d, true)
        assertEquals("Set Level: 40 %", d.status)
        assertEquals(true, d.statusBoolean)
        snap.restore()
        assertEquals(before, Triple(d.status, d.data, d.level))
        assertEquals(false, d.statusBoolean)
    }

    @Test
    fun blindsAndLocksRoundTripThroughGetStatusBoolean() {
        val blind = device(switchTypeVal = 3, status = "Closed")
        DeviceStateUpdater.applyBlind(blind, Action.UP)
        assertEquals(true, blind.statusBoolean)
        DeviceStateUpdater.applyBlind(blind, Action.DOWN)
        assertEquals(false, blind.statusBoolean)
        DeviceStateUpdater.applyBlind(blind, Action.OPEN)
        assertEquals(true, blind.statusBoolean)
        val lock = device(switchTypeVal = 19, status = "Unlocked")
        DeviceStateUpdater.applySwitch(lock, true)
        assertEquals("Locked", lock.status)
        assertEquals(true, lock.statusBoolean)
        DeviceStateUpdater.applySwitch(lock, false)
        assertEquals("Unlocked", lock.status)
        assertEquals(false, lock.statusBoolean)
        val inverted = device(switchTypeVal = 20, status = "Locked")
        DeviceStateUpdater.applySwitch(inverted, false)
        assertEquals(false, inverted.statusBoolean)
        DeviceStateUpdater.applySwitch(inverted, true)
        assertEquals(true, inverted.statusBoolean)
    }

    @Test
    fun aPercentBlindFillFollowsOpenAndClosed() {
        val d = device(switchTypeVal = 13, status = "Open") { put("LevelInt", 40); put("MaxDimLevel", 100) }
        val mapper = DeviceFixtures.mapper()
        val snap = DeviceStateUpdater.applyBlind(d, Action.CLOSE)
        assertEquals(100, d.level)
        assertEquals(1f, mapper.fromDevice(d).fillFraction, 0f)
        assertEquals(false, mapper.fromDevice(d).isOn)
        DeviceStateUpdater.applyBlind(d, Action.OPEN)
        assertEquals(0, d.level)
        assertEquals(0f, mapper.fromDevice(d).fillFraction, 0f)
        assertEquals(true, mapper.fromDevice(d).isOn)
        DeviceStateUpdater.applyBlind(d, Action.STOP)
        assertEquals(0, d.level)
        snap.restore()
        assertEquals(40, d.level)
        assertEquals("Open", d.status)
    }

    @Test
    fun aPercentBlindWithAnotherScaleClosesToItsMax() {
        val d = device(switchTypeVal = 21, status = "Open") { put("LevelInt", 3); put("MaxDimLevel", 15) }
        DeviceStateUpdater.applyBlind(d, Action.DOWN)
        assertEquals(15, d.level)
    }

    @Test
    fun aPlainBlindKeepsItsLevel() {
        val d = device(switchTypeVal = 3, status = "Open") { put("LevelInt", 40) }
        DeviceStateUpdater.applyBlind(d, Action.DOWN)
        assertEquals(40, d.level)
    }

    @Test
    fun aGroupGetsOnAndOffInDataToo() {
        val group = device(type = "Group", subType = "Group", switchType = null, status = "Off", data = "Off", idx = 9)
        val snap = DeviceStateUpdater.applySwitch(group, true)
        assertEquals("On", group.status)
        assertEquals("On", group.data)
        assertEquals(UiText.Raw("On"), DeviceFixtures.mapper().fromDevice(group).status)
        assertEquals(true, DeviceFixtures.mapper().fromDevice(group).isOn)
        snap.restore()
        assertEquals("Off", group.data)
    }
}
