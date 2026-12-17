package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticz.ui.device.DeviceFixtures
import nl.hnogames.domoticzapi.DomoticzValues
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetActionsTest {
    private val switches = DomoticzValues.Json.Url.Set.SWITCHES
    private val scenes = DomoticzValues.Json.Url.Set.SCENES
    private val on = DomoticzValues.Device.Switch.Action.ON
    private val off = DomoticzValues.Device.Switch.Action.OFF

    private fun sw(switchTypeVal: Int, status: String, subType: String = "Switch") =
        DeviceFixtures.device(switchTypeVal = switchTypeVal, status = status, subType = subType)

    @Test
    fun plainSwitchFlipsState() {
        assertEquals(WidgetCommand(switches, off), WidgetActions.toggleCommand(sw(0, "On")))
        assertEquals(WidgetCommand(switches, on), WidgetActions.toggleCommand(sw(0, "Off")))
        assertEquals(WidgetCommand(switches, on), WidgetActions.toggleCommand(sw(7, "Off"))) // dimmer
    }

    @Test
    fun invertedDoorLockSendsTheOppositeAction() {
        // the widget sends off when the device is on-state toggled to true, i.e. the inverse of a plain switch
        assertEquals(WidgetCommand(switches, on), WidgetActions.toggleCommand(sw(20, "On")))
        assertEquals(WidgetCommand(switches, off), WidgetActions.toggleCommand(sw(20, "Off")))
    }

    @Test
    fun selectorTurnsOffWhenOnAndToFirstLevelWhenOff() {
        assertEquals(WidgetCommand(switches, off), WidgetActions.toggleCommand(sw(18, "Set Level: 20 %")))
        assertEquals(WidgetCommand(switches, on), WidgetActions.toggleCommand(sw(18, "Off")))
    }

    @Test
    fun sceneAndGroupUseTheSceneUrl() {
        val scene = DeviceFixtures.device(type = "Scene", subType = null, switchType = null, switchTypeVal = 0, status = "Off")
        val group = DeviceFixtures.device(type = "Group", subType = null, switchType = null, switchTypeVal = 0, status = "On")
        assertEquals(
            WidgetCommand(scenes, DomoticzValues.Scene.Action.ON), WidgetActions.toggleCommand(scene)
        )
        assertEquals(
            WidgetCommand(scenes, DomoticzValues.Scene.Action.OFF), WidgetActions.toggleCommand(group)
        )
    }

    @Test
    fun blindsWithoutStopUseInvertedSwitchActions() {
        // BLINDS (3), plain sub type: ON/OFF
        assertEquals(WidgetCommand(switches, off), WidgetActions.toggleCommand(sw(3, "Open")))
        assertEquals(WidgetCommand(switches, on), WidgetActions.toggleCommand(sw(3, "Closed")))
    }

    @Test
    fun venetianBlindsUseOpenAndClose() {
        val open = DomoticzValues.Device.Blind.Action.OPEN
        val close = DomoticzValues.Device.Blind.Action.CLOSE
        assertEquals(WidgetCommand(switches, close), WidgetActions.toggleCommand(sw(15, "Open")))
        assertEquals(WidgetCommand(switches, open), WidgetActions.toggleCommand(sw(15, "Closed")))
        assertEquals(WidgetCommand(switches, open), WidgetActions.toggleCommand(sw(15, "Stopped")))
        assertEquals(WidgetCommand(switches, close), WidgetActions.toggleCommand(sw(14, "Open")))
        assertEquals(WidgetCommand(switches, open), WidgetActions.toggleCommand(sw(21, "Closed")))
    }

    @Test
    fun openAndCloseButtonsSendAFixedDirection() {
        val open = DomoticzValues.Device.Blind.Action.OPEN
        val close = DomoticzValues.Device.Blind.Action.CLOSE
        // venetian and "+ stop": blind actions, whatever the state is
        for (state in listOf("Open", "Closed", "Stopped")) {
            assertEquals(WidgetCommand(switches, open), WidgetActions.blindCommand(sw(15, state), true))
            assertEquals(WidgetCommand(switches, close), WidgetActions.blindCommand(sw(15, state), false))
        }
        // plain blinds: switch on is open, as the toggle sends it
        assertEquals(WidgetCommand(switches, on), WidgetActions.blindCommand(sw(3, "Open"), true))
        assertEquals(WidgetCommand(switches, off), WidgetActions.blindCommand(sw(3, "Closed"), false))
    }

    @Test
    fun stopCommandSendsBlindStop() {
        assertEquals(WidgetCommand(switches, DomoticzValues.Device.Blind.Action.STOP), WidgetActions.stopCommand())
    }

    @Test
    fun buttonKindPerType() {
        assertEquals(WidgetButtonKind.ON_OFF, WidgetActions.buttonKind(sw(0, "On")))
        assertEquals(WidgetButtonKind.ON_OFF, WidgetActions.buttonKind(sw(18, "On")))
        assertEquals(WidgetButtonKind.SINGLE, WidgetActions.buttonKind(sw(19, "Locked")))
        assertEquals(WidgetButtonKind.SINGLE, WidgetActions.buttonKind(sw(20, "Locked")))
        assertEquals(WidgetButtonKind.BLIND_STOP, WidgetActions.buttonKind(sw(15, "Open")))
        assertEquals(WidgetButtonKind.BLIND_STOP, WidgetActions.buttonKind(sw(21, "Open")))
        assertEquals(WidgetButtonKind.ON_OFF, WidgetActions.buttonKind(sw(13, "Open")))
        assertEquals(WidgetButtonKind.NONE, WidgetActions.buttonKind(sw(8, "On"))) // motion sensor
    }

    @Test
    fun blindsGetAStopButtonOnlyWhenTheSubTypeHasOne() {
        assertEquals(WidgetButtonKind.ON_OFF, WidgetActions.buttonKind(sw(3, "Open", subType = "Switch")))
        assertEquals(WidgetButtonKind.BLIND_STOP, WidgetActions.buttonKind(sw(3, "Open", subType = "RFY")))
    }

    @Test
    fun scenesAndGroupsWithoutSwitchType() {
        val scene = DeviceFixtures.device(type = "Scene", subType = null, switchType = null, switchTypeVal = 0)
        val group = DeviceFixtures.device(type = "Group", subType = null, switchType = null, switchTypeVal = 0)
        val sensor = DeviceFixtures.sensor()
        assertEquals(WidgetButtonKind.SINGLE, WidgetActions.buttonKind(scene))
        assertEquals(WidgetButtonKind.ON_OFF, WidgetActions.buttonKind(group))
        assertEquals(WidgetButtonKind.NONE, WidgetActions.buttonKind(sensor))
    }
}
