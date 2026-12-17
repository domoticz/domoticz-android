package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticz.ui.device.DeviceFixtures
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.DomoticzValues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetOptimisticTest {
    private fun sw(switchTypeVal: Int, status: String, subType: String = "Switch") =
        DeviceFixtures.device(switchTypeVal = switchTypeVal, status = status, subType = subType)

    /** The device after a tap on its toggle, drawn before the server answers. */
    private fun afterToggle(device: DevicesInfo): DevicesInfo =
        WidgetActions.applyOptimistic(device, WidgetActions.toggleCommand(device))

    private fun assertFlips(switchTypeVal: Int, from: String, subType: String = "Switch") {
        val device = sw(switchTypeVal, from, subType)
        val before = device.statusBoolean
        assertEquals("type $switchTypeVal from $from", !before, afterToggle(device).statusBoolean)
    }

    @Test
    fun switchesAndDimmersFlip() {
        assertFlips(0, "On")
        assertFlips(0, "Off")
        assertFlips(7, "Off")
        assertEquals("Off", afterToggle(sw(0, "On")).status)
        assertEquals("On", afterToggle(sw(0, "Off")).status)
    }

    @Test
    fun invertedDoorLockFlips() {
        val unlocked = afterToggle(sw(20, "Locked"))
        assertFalse(unlocked.statusBoolean)
        assertEquals(DomoticzValues.Device.Door.State.UNLOCKED, unlocked.status)
        val locked = afterToggle(sw(20, "Unlocked"))
        assertTrue(locked.statusBoolean)
        assertEquals(DomoticzValues.Device.Door.State.LOCKED, locked.status)
    }

    @Test
    fun plainDoorLockFlips() {
        assertFlips(19, "Locked")
        assertFlips(19, "Unlocked")
    }

    @Test
    fun selectorGoesOffOrOn() {
        assertFalse(afterToggle(sw(18, "Set Level: 20 %")).statusBoolean)
        assertTrue(afterToggle(sw(18, "Off")).statusBoolean)
    }

    @Test
    fun sceneAndGroupFlip() {
        val scene = DeviceFixtures.device(type = "Scene", subType = null, switchType = null, switchTypeVal = 0, status = "Off")
        val group = DeviceFixtures.device(type = "Group", subType = null, switchType = null, switchTypeVal = 0, status = "On")
        assertTrue(afterToggle(scene).statusBoolean)
        assertEquals("On", scene.status)
        assertFalse(afterToggle(group).statusBoolean)
        assertEquals("Off", group.status)
    }

    @Test
    fun blindsOpenAndClose() {
        // venetian: OPEN / CLOSE actions
        assertEquals("Closed", afterToggle(sw(15, "Open")).status)
        assertEquals("Open", afterToggle(sw(15, "Closed")).status)
        // plain blinds: inverted switch actions, same positions
        assertEquals("Closed", afterToggle(sw(3, "Open")).status)
        assertEquals("Open", afterToggle(sw(3, "Closed")).status)
        assertFlips(21, "Open")
        assertFlips(13, "Closed")
    }

    @Test
    fun stopChangesNothing() {
        val blind = sw(15, "Open")
        assertNull(WidgetActions.optimistic(blind, WidgetActions.stopCommand()))
        assertEquals("Open", WidgetActions.applyOptimistic(blind, WidgetActions.stopCommand()).status)
    }

    @Test
    fun unknownActionChangesNothing() {
        val device = sw(0, "On")
        assertNull(WidgetActions.optimistic(device, WidgetCommand(DomoticzValues.Json.Url.Set.SWITCHES, 999)))
        assertNull(WidgetActions.optimistic(device, WidgetCommand(12345, DomoticzValues.Device.Switch.Action.ON)))
    }

    private fun protectedSwitch(protected: Boolean) =
        DeviceFixtures.device(switchTypeVal = 0, status = "Off") { put("Protected", protected) }

    @Test
    fun protectedWithoutPasswordOpensTheApp() {
        val device = protectedSwitch(true)
        assertTrue(WidgetActions.needsApp(device, null))
        assertTrue(WidgetActions.needsApp(device, ""))
        assertEquals(WidgetTapPlan.OPEN_APP, WidgetActions.tapPlan(device, null, 1_000L, 2_000L))
        // even when the cache is old: the app comes first
        assertEquals(WidgetTapPlan.OPEN_APP, WidgetActions.tapPlan(device, "", 0L, WidgetScreens.STALE_AFTER_MS * 5))
    }

    @Test
    fun protectedWithPasswordOrUnprotectedSends() {
        assertFalse(WidgetActions.needsApp(protectedSwitch(true), "1234"))
        assertFalse(WidgetActions.needsApp(protectedSwitch(false), null))
        assertEquals(WidgetTapPlan.SEND_FROM_CACHE, WidgetActions.tapPlan(protectedSwitch(true), "1234", 1_000L, 2_000L))
        assertEquals(WidgetTapPlan.SEND_FROM_CACHE, WidgetActions.tapPlan(protectedSwitch(false), null, 1_000L, 2_000L))
    }

    @Test
    fun staleCacheFetchesFirst() {
        val device = protectedSwitch(false)
        val now = 10L * WidgetScreens.STALE_AFTER_MS
        assertEquals(WidgetTapPlan.SEND_FROM_CACHE, WidgetActions.tapPlan(device, null, now - WidgetScreens.STALE_AFTER_MS, now))
        assertEquals(WidgetTapPlan.FETCH_FIRST, WidgetActions.tapPlan(device, null, now - WidgetScreens.STALE_AFTER_MS - 1, now))
    }

    @Test
    fun withPositionPatchesStatusAndOnlyExistingData() {
        val patched = org.json.JSONObject(WidgetCache.withPosition("""{"Status":"Off","Data":"Off","idx":"1"}""", "On", "On"))
        assertEquals("On", patched.getString("Status"))
        assertEquals("On", patched.getString("Data"))
        val scene = org.json.JSONObject(WidgetCache.withPosition("""{"Status":"Off","idx":"1"}""", "On", "On"))
        assertEquals("On", scene.getString("Status"))
        assertFalse(scene.has("Data"))
        assertEquals("not json", WidgetCache.withPosition("not json", "On", "On"))
    }

    @Test
    fun optimisticIsTheInverseOfTheStateForEverySupportedType() {
        val statuses = listOf("On", "Off", "Open", "Closed", "Stopped", "Locked", "Unlocked", "Set Level: 40 %")
        var checked = 0
        for (type in 0..30) {
            for (status in statuses) {
                val device = sw(type, status)
                if (WidgetActions.buttonKind(device) == WidgetButtonKind.NONE) continue
                // statuses a device of that kind never reports are not part of the table
                val venetianLike = WidgetActions.blindToggleCommand(device).jsonAction.let {
                    it == DomoticzValues.Device.Blind.Action.OPEN || it == DomoticzValues.Device.Blind.Action.CLOSE
                }
                if (WidgetActions.isBlind(type) && (status == "Locked" || status == "Unlocked")) continue
                if (venetianLike && status !in listOf("Open", "Closed", "Stopped")) continue
                // a venetian stopped part way is "on" but a tap opens it (WidgetActionsTest): the one exception
                if (status == "Stopped" && WidgetActions.isBlind(type) && WidgetActions.blindToggleCommand(device).jsonAction ==
                    DomoticzValues.Device.Blind.Action.OPEN && device.statusBoolean
                ) continue
                val before = device.statusBoolean
                val command = WidgetActions.toggleCommand(device)
                val next = WidgetActions.optimistic(device, command)
                assertEquals("type $type from '$status': a toggle sets a position", false, next == null)
                assertEquals("type $type from '$status'", !before, next!!.isOn)
                checked++
            }
        }
        assertTrue(checked > 30)
    }

    @Test
    fun blindPercentageGoesOffAndStoppedVenetianOpens() {
        // BLINDPERCENTAGE: open at some level -> off/closed
        val level = sw(DomoticzValues.Device.Type.Value.BLINDPERCENTAGE, "Set Level: 40 %")
        assertFalse(WidgetActions.optimistic(level, WidgetActions.toggleCommand(level))!!.isOn)
        // a venetian stopped part way: statusBoolean says "on", but the tap opens it (kept: a stopped blind is
        // finished by opening); the optimistic state is open, so it is not drawn flipped
        val stopped = sw(DomoticzValues.Device.Type.Value.BLINDVENETIAN, "Stopped")
        assertEquals(DomoticzValues.Device.Blind.Action.OPEN, WidgetActions.toggleCommand(stopped).jsonAction)
        assertTrue(WidgetActions.optimistic(stopped, WidgetActions.toggleCommand(stopped))!!.isOn)
    }
}
