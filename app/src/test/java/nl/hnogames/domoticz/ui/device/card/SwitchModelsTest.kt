package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ads.AdSlot
import nl.hnogames.domoticz.ui.device.CellState
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceFixtures.device
import nl.hnogames.domoticz.ui.device.DeviceFixtures.mapper
import nl.hnogames.domoticz.ui.device.DeviceKey
import nl.hnogames.domoticz.ui.device.KeySource
import nl.hnogames.domoticz.ui.device.UiText
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SwitchModelsTest {
    private val m = mapper()

    private fun dimmer(level: Int = 40, max: Int = 100, status: String = "On") =
        m.fromDevice(device(switchTypeVal = 7, status = status) { put("LevelInt", level); put("MaxDimLevel", max) })

    @Test
    fun theAdIsSkippedAndEverythingElseIsMappedWithDeviceKeys() {
        val ad = DevicesInfo().apply { idx = AdSlot.ADS_IDX; name = "Ads"; type = "advertisement" }
        val list = listOf(device(idx = 3), ad, device(idx = 4, switchTypeVal = 7))
        val models = SwitchModels.build(list, m)
        assertEquals(setOf(3, 4), models.keys)
        assertEquals(DeviceKey(KeySource.DEVICE, 3), models[3]!!.key)
    }

    @Test
    fun switchingOnAndOffChangesTheCellTheSwitchAndTheStatus() {
        val off = m.fromDevice(device(switchTypeVal = 0, status = "Off"))
        val on = SwitchModels.withOn(off, true)
        assertEquals(CellState.ON, on.cellState)
        assertEquals(listOf<DeviceControl>(DeviceControl.Switch(true)), on.controls)
        assertEquals(UiText.Res(R.string.button_state_on), on.status)
        assertEquals(off, SwitchModels.withOn(on, false).copy(status = off.status))
    }

    @Test
    fun aDeviceWithoutASwitchIsLeftAlone() {
        val sensor = m.fromDevice(device(switchTypeVal = 2))
        assertSame(sensor, SwitchModels.withOn(sensor, true))
    }

    @Test
    fun aDimmerLevelFillsAndTurnsTheDimmerOn() {
        val off = dimmer(level = 0, status = "Off")
        assertEquals(0f, off.fillFraction, 0f)
        val set = SwitchModels.withLevel(off, 60)
        assertEquals(60, set.level!!.raw)
        assertEquals(0.6f, set.fillFraction, 0.0001f)
        assertTrue(set.isOn)
        assertEquals(UiText.Raw("Set Level: 60 %"), set.status)
        assertEquals(listOf<DeviceControl>(DeviceControl.Switch(true)), set.controls)
    }

    @Test
    fun aDimmerAtZeroIsOffAndALevelIsClampedToItsRange() {
        val zero = SwitchModels.withLevel(dimmer(), 0)
        assertFalse(zero.isOn)
        assertEquals(0f, zero.fillFraction, 0f)
        val over = SwitchModels.withLevel(dimmer(max = 15, level = 3), 99)
        assertEquals(15, over.level!!.raw)
        assertEquals(1f, over.level!!.fraction, 0f)
    }

    @Test
    fun aBlindOnlyChangesItsLevel() {
        val blind = m.fromDevice(device(switchTypeVal = 13, status = "Closed") { put("LevelInt", 100); put("MaxDimLevel", 100) })
        val set = SwitchModels.withLevel(blind, 30)
        assertEquals(30, set.level!!.raw)
        assertEquals(blind.cellState, set.cellState)
        assertEquals(blind.controls, set.controls)
    }

    @Test
    fun noLevelNoChange() {
        val toggle = m.fromDevice(device(switchTypeVal = 0))
        assertNull(toggle.level)
        assertSame(toggle, SwitchModels.withLevel(toggle, 50))
    }

    @Test
    fun aSelectorShowsTheChosenOption() {
        val sel = m.fromDevice(device(switchTypeVal = 18, status = "Set Level: 10 %") {
            put("LevelNames", "Off|Low|Mid|High"); put("LevelInt", 10)
        })
        val chosen = SwitchModels.withSelectorLevel(sel, 30)
        val control = chosen.controls.single() as DeviceControl.Selector
        assertEquals(3, control.selectedIndex)
        assertEquals(UiText.Raw("High"), chosen.status)
        assertSame(sel, SwitchModels.withSelectorLevel(sel, 70))
    }

    @Test
    fun optimisticFollowsTheCommandKind() {
        val toggle = m.fromDevice(device(switchTypeVal = 0, status = "Off"))
        assertTrue(SwitchModels.optimistic(toggle, DeviceCommand(DeviceCommand.Kind.SWITCH, 1, flag = true)).isOn)
        val d = dimmer(level = 10)
        assertEquals(70, SwitchModels.optimistic(d, DeviceCommand(DeviceCommand.Kind.DIMMER, 1, 70)).level!!.raw)
        val sel = m.fromDevice(device(switchTypeVal = 18, status = "Set Level: 10 %") {
            put("LevelNames", "Off|Low|Mid|High"); put("LevelInt", 10)
        })
        // the selector arg is the level minus 10
        val chosen = SwitchModels.optimistic(sel, DeviceCommand(DeviceCommand.Kind.SELECTOR, 1, 20))
        assertEquals(3, (chosen.controls.single() as DeviceControl.Selector).selectedIndex)
        assertSame(d, SwitchModels.optimistic(d, DeviceCommand(DeviceCommand.Kind.BLIND, 1, 35)))
    }
}
