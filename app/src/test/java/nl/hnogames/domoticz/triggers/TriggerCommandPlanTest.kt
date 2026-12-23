package nl.hnogames.domoticz.triggers

import nl.hnogames.domoticz.speech.SwitchCommand
import nl.hnogames.domoticzapi.DomoticzValues
import nl.hnogames.domoticzapi.DomoticzValues.Device.Type.Value as T
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TriggerCommandPlanTest {
    private val sw = DomoticzValues.Json.Url.Set.SWITCHES
    private val sc = DomoticzValues.Json.Url.Set.SCENES
    private val ON = DomoticzValues.Device.Switch.Action.ON
    private val OFF = DomoticzValues.Device.Switch.Action.OFF
    private val DIM = DomoticzValues.Device.Dimmer.Action.DIM_LEVEL

    private val levels = listOf("Off", "Movie", "Music")

    private fun dev(
        type: Int = 0,
        on: Boolean = false,
        status: String? = null,
        sceneType: String? = null,
    ) = TriggerDevice(type, on, status, levels, sceneType)

    private fun plan(kind: TriggerKind, event: TriggerEvent, d: TriggerDevice, group: Boolean = false, value: String? = null) =
        TriggerCommandPlan.plan(kind, event, d, group, value)

    private val toggleKinds = TriggerKind.values().toList()

    // ---- toggle (NFC, QR, speech) ----

    @Test
    fun toggle_plainSwitch_flipsOnState() {
        for (k in toggleKinds) {
            assertEquals(SwitchCommand(sw, ON, 0), plan(k, TriggerEvent.FIRE, dev(on = false)))
            assertEquals(SwitchCommand(sw, OFF, 0), plan(k, TriggerEvent.FIRE, dev(on = true)))
        }
    }

    @Test
    fun toggle_selector_onSelectsLevel_offSetsZero() {
        for (k in toggleKinds) {
            assertEquals(SwitchCommand(sw, DIM, 10), plan(k, TriggerEvent.FIRE, dev(on = false), value = "Movie"))
            assertEquals(SwitchCommand(sw, DIM, 0), plan(k, TriggerEvent.FIRE, dev(on = true), value = "Movie"))
        }
    }

    @Test
    fun toggle_selector_unknownLevel_isTenPerLevel() {
        assertEquals(SwitchCommand(sw, DIM, 30), plan(TriggerKind.NFC, TriggerEvent.FIRE, dev(on = false), value = "Nope"))
    }

    private val threeTypeKinds = listOf(TriggerKind.NFC, TriggerKind.GEOFENCE, TriggerKind.BLUETOOTH, TriggerKind.WIFI, TriggerKind.BEACON)
    private val fourTypeKinds = listOf(TriggerKind.QR, TriggerKind.SPEECH)

    @Test
    fun toggle_blindsAndInvertedLock_areInverted() {
        for (t in listOf(T.BLINDS, T.BLINDPERCENTAGE)) {
            for (k in toggleKinds) {
                assertEquals(SwitchCommand(sw, OFF, 0), plan(k, TriggerEvent.FIRE, dev(type = t, on = false)))
                assertEquals(SwitchCommand(sw, ON, 0), plan(k, TriggerEvent.FIRE, dev(type = t, on = true)))
            }
        }
    }

    @Test
    fun invertedTypes_dependOnKind_toggle() {
        for (k in threeTypeKinds) {
            assertEquals(SwitchCommand(sw, OFF, 0), plan(k, TriggerEvent.FIRE, dev(type = T.DOORLOCKINVERTED, on = false)))
            for (t in listOf(T.BLINDSTOP, T.BLINDPERCENTAGESTOP))
                assertEquals(SwitchCommand(sw, ON, 0), plan(k, TriggerEvent.FIRE, dev(type = t, on = false)))
        }
        for (k in fourTypeKinds) {
            assertEquals(SwitchCommand(sw, ON, 0), plan(k, TriggerEvent.FIRE, dev(type = T.DOORLOCKINVERTED, on = false)))
            for (t in listOf(T.BLINDSTOP, T.BLINDPERCENTAGESTOP)) {
                assertEquals(SwitchCommand(sw, OFF, 0), plan(k, TriggerEvent.FIRE, dev(type = t, on = false)))
                assertEquals(SwitchCommand(sw, ON, 0), plan(k, TriggerEvent.FIRE, dev(type = t, on = true)))
            }
        }
    }

    @Test
    fun invertedTypes_dependOnKind_directional() {
        for (k in threeTypeKinds) {
            assertEquals(SwitchCommand(sw, OFF, 0), plan(k, TriggerEvent.ENTER, dev(type = T.DOORLOCKINVERTED)))
            for (t in listOf(T.BLINDSTOP, T.BLINDPERCENTAGESTOP)) {
                assertEquals(SwitchCommand(sw, ON, 0), plan(k, TriggerEvent.ENTER, dev(type = t)))
                assertEquals(SwitchCommand(sw, OFF, 0), plan(k, TriggerEvent.EXIT, dev(type = t)))
            }
        }
        for (k in fourTypeKinds) {
            assertEquals(SwitchCommand(sw, ON, 0), plan(k, TriggerEvent.FIRE, dev(type = T.DOORLOCKINVERTED)))
            for (t in listOf(T.BLINDSTOP, T.BLINDPERCENTAGESTOP)) {
                assertEquals(SwitchCommand(sw, OFF, 0), plan(k, TriggerEvent.ENTER, dev(type = t)))
                assertEquals(SwitchCommand(sw, ON, 0), plan(k, TriggerEvent.EXIT, dev(type = t)))
            }
        }
    }

    @Test
    fun toggle_pushButtons_alwaysSendOwnAction() {
        for (on in listOf(true, false)) {
            assertEquals(SwitchCommand(sw, ON, 0), plan(TriggerKind.NFC, TriggerEvent.FIRE, dev(type = T.PUSH_ON_BUTTON, on = on)))
            assertEquals(SwitchCommand(sw, OFF, 0), plan(TriggerKind.QR, TriggerEvent.FIRE, dev(type = T.PUSH_OFF_BUTTON, on = on)))
        }
    }

    @Test
    fun toggle_group_flipsOnState_sceneAlwaysOn() {
        assertEquals(SwitchCommand(sc, DomoticzValues.Scene.Action.ON, 0), plan(TriggerKind.NFC, TriggerEvent.FIRE, dev(on = false, sceneType = "Group"), group = true))
        assertEquals(SwitchCommand(sc, DomoticzValues.Scene.Action.OFF, 0), plan(TriggerKind.QR, TriggerEvent.FIRE, dev(on = true, sceneType = "Group"), group = true))
        assertEquals(SwitchCommand(sc, DomoticzValues.Scene.Action.ON, 0), plan(TriggerKind.NFC, TriggerEvent.FIRE, dev(on = true, sceneType = DomoticzValues.Scene.Type.SCENE), group = true))
    }

    @Test
    fun toggle_sendsEvenWhenSelectorStatusDiffers() {
        assertEquals(SwitchCommand(sw, DIM, 0), plan(TriggerKind.NFC, TriggerEvent.FIRE, dev(on = true, status = "Music"), value = "Movie"))
    }

    // ---- enter / connect and exit / disconnect ----

    private val onEvents = listOf(TriggerEvent.ENTER, TriggerEvent.CONNECT)
    private val offEvents = listOf(TriggerEvent.EXIT, TriggerEvent.DISCONNECT)

    @Test
    fun directional_plainSwitch_ignoresCurrentState() {
        for (k in toggleKinds) for (on in listOf(true, false)) {
            for (e in onEvents) assertEquals(SwitchCommand(sw, ON, 0), plan(k, e, dev(on = on)))
            for (e in offEvents) assertEquals(SwitchCommand(sw, OFF, 0), plan(k, e, dev(on = on)))
        }
    }

    @Test
    fun directional_selector_enterSelectsLevel() {
        for (e in onEvents) assertEquals(SwitchCommand(sw, DIM, 20), plan(TriggerKind.GEOFENCE, e, dev(status = "Off"), value = "Music"))
    }

    @Test
    fun directional_selector_exitOnlyWhenValueEqualsStored() {
        for (e in offEvents) {
            assertEquals(SwitchCommand(sw, DIM, 0), plan(TriggerKind.BLUETOOTH, e, dev(status = "Movie"), value = "Movie"))
            assertNull(plan(TriggerKind.BLUETOOTH, e, dev(status = "Music"), value = "Movie"))
            assertNull(plan(TriggerKind.BLUETOOTH, e, dev(status = null), value = "Movie"))
        }
    }

    @Test
    fun directional_selector_exitComparesByValue_notReference() {
        val status = String(charArrayOf('M', 'o', 'v', 'i', 'e'))
        val stored = String(charArrayOf('M', 'o', 'v', 'i', 'e'))
        assertEquals(SwitchCommand(sw, DIM, 0), plan(TriggerKind.WIFI, TriggerEvent.DISCONNECT, dev(status = status), value = stored))
    }

    @Test
    fun directional_blinds_areInverted() {
        for (t in listOf(T.BLINDS, T.BLINDPERCENTAGE)) for (k in toggleKinds) {
            for (e in onEvents) assertEquals(SwitchCommand(sw, OFF, 0), plan(k, e, dev(type = t)))
            for (e in offEvents) assertEquals(SwitchCommand(sw, ON, 0), plan(k, e, dev(type = t)))
        }
    }

    @Test
    fun directional_blindWithSelectorValue_keepsLegacyValue() {
        // legacy quirk: the action is inverted but the value computed before stays
        assertEquals(SwitchCommand(sw, OFF, 10), plan(TriggerKind.BEACON, TriggerEvent.ENTER, dev(type = T.BLINDS), value = "Movie"))
        assertEquals(SwitchCommand(sw, ON, 0), plan(TriggerKind.BEACON, TriggerEvent.EXIT, dev(type = T.BLINDS, status = "Movie"), value = "Movie"))
        assertNull(plan(TriggerKind.BEACON, TriggerEvent.EXIT, dev(type = T.BLINDS, status = "Other"), value = "Movie"))
    }

    @Test
    fun directional_pushButtons_alwaysSendOwnAction() {
        for (e in TriggerEvent.values().filter { it != TriggerEvent.FIRE }) {
            assertEquals(SwitchCommand(sw, ON, 0), plan(TriggerKind.GEOFENCE, e, dev(type = T.PUSH_ON_BUTTON)))
            assertEquals(SwitchCommand(sw, OFF, 0), plan(TriggerKind.GEOFENCE, e, dev(type = T.PUSH_OFF_BUTTON)))
        }
    }

    @Test
    fun directional_group_enterOn_exitOff() {
        for (k in toggleKinds) {
            for (e in onEvents) assertEquals(SwitchCommand(sc, DomoticzValues.Scene.Action.ON, 0), plan(k, e, dev(sceneType = "Group"), group = true))
            for (e in offEvents) assertEquals(SwitchCommand(sc, DomoticzValues.Scene.Action.OFF, 0), plan(k, e, dev(sceneType = "Group"), group = true))
        }
    }

    @Test
    fun directional_scene_isSwitchedOnForArrive_andLeftAloneForLeave() {
        val scene = dev(sceneType = DomoticzValues.Scene.Type.SCENE)
        for (k in toggleKinds) for (on in listOf(false, true)) {
            val d = scene.copy(statusOn = on)
            for (e in onEvents) assertEquals(SwitchCommand(sc, DomoticzValues.Scene.Action.ON, 0), plan(k, e, d, group = true))
            for (e in offEvents) assertNull(plan(k, e, d, group = true))
        }
    }
}
