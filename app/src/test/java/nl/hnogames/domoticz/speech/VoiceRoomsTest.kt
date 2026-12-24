package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceFixtures
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class VoiceRoomsTest {
    private val en = Locale.ENGLISH
    private val kitchen = VoiceRoom(2, "Kitchen")

    private fun member(
        idx: Int, family: DeviceFamily = DeviceFamily.DIMMER, light: Boolean = false, refused: VoiceRefusal? = null,
        kind: VoiceTargetKind = VoiceTargetKind.DEVICE, rooms: List<Int> = listOf(2),
    ) = VoiceCandidate(VoiceKey(kind, idx), "Thing $idx", family, refused, null, light, rooms)

    private fun plan(vararg c: VoiceCandidate, scope: VoiceRoomScope = VoiceRoomScope.LIGHTS, on: Boolean = true) =
        VoiceRooms.plan(VoiceCatalog("s", c.toList(), 0L, rooms = listOf(kitchen)), kitchen, scope, on)

    private fun switched(p: VoiceRoomPlan) = (p as VoiceRoomPlan.Ready).steps.map { it.key.idx }

    @Test fun onlyLightsAndWithEverythingPlugsToo() {
        val all = arrayOf(
            member(1), member(2, DeviceFamily.COLOR_LIGHT), member(3, DeviceFamily.TOGGLE, light = true),
            member(4, DeviceFamily.TOGGLE), member(5, rooms = listOf(3)),
            member(6, DeviceFamily.GROUP, kind = VoiceTargetKind.GROUP), member(7, DeviceFamily.SCENE, kind = VoiceTargetKind.SCENE),
        )
        assertEquals(listOf(1, 2, 3), switched(plan(*all)))
        assertEquals(listOf(1, 2, 3, 4), switched(plan(*all, scope = VoiceRoomScope.ALL)))
        assertTrue((plan(*all, on = false) as VoiceRoomPlan.Ready).steps.all { it.action == VoiceAction.Off })
    }

    @Test fun noOtherKindIsEverSwitched() {
        val never = listOf(
            DeviceFamily.BLINDS, DeviceFamily.BLINDS_PERCENT, DeviceFamily.SECURITY, DeviceFamily.THERMOSTAT,
            DeviceFamily.SELECTOR, DeviceFamily.PUSH, DeviceFamily.SENSOR, DeviceFamily.BINARY_SENSOR, DeviceFamily.GROUP,
        )
        for (f in never) assertEquals(f.name, VoiceRoomPlan.Empty("Kitchen"), plan(member(1, f, light = true), scope = VoiceRoomScope.ALL))
    }

    @Test fun refusedMembersAreSkippedAndCounted() {
        val lock = member(2, DeviceFamily.SECURITY, refused = VoiceRefusal.LOCK)
        val safe = member(3, refused = VoiceRefusal.PROTECTED)
        val p = plan(member(1), lock, safe) as VoiceRoomPlan.Ready
        assertEquals(listOf(1), switched(p))
        assertEquals(2, p.skipped)
        assertEquals(VoiceRoomPlan.Refused("Kitchen", VoiceRefusal.PROTECTED), plan(lock, safe))
        assertEquals(VoiceRoomPlan.Refused("Kitchen", VoiceRefusal.LOCK), plan(lock))
    }

    @Test fun atMostThirty() {
        assertEquals(30, switched(plan(*(1..30).map { member(it) }.toTypedArray())).size)
        assertEquals(VoiceRoomPlan.TooMany("Kitchen", 31), plan(*(1..31).map { member(it) }.toTypedArray()))
    }

    private fun decide(
        family: DeviceFamily = DeviceFamily.TOGGLE, light: Boolean = true, idx: Int = 1, type: String = "Light/Switch",
        rooms: String = "[2]", prot: Boolean = false, action: VoiceAction = VoiceAction.On,
    ): VoiceSendDecision {
        val d = DeviceFixtures.device(idx = idx, name = "Lamp", type = type, extra = {
            put("PlanIDs", JSONArray(rooms))
            put("Protected", prot)
        })
        val step = VoiceStep(VoiceKey(VoiceTargetKind.DEVICE, 1), "Lamp", action)
        return VoiceRooms.decideMember(d, step, 2, VoiceRoomScope.LIGHTS, VoiceDeviceFacts(family, null, false), light, en)
    }

    @Test fun aMemberIsCheckedOnTheDeviceAsFetched() {
        assertTrue(decide() is VoiceSendDecision.Send)
        assertEquals(VoiceSendDecision.Refused(VoiceRefusal.PROTECTED), decide(prot = true))
        assertEquals(VoiceSendDecision.Changed, decide(idx = 9))
        assertEquals(VoiceSendDecision.Changed, decide(type = "Group"))
        assertEquals(VoiceSendDecision.Changed, decide(rooms = "[3]"))
        assertEquals(VoiceSendDecision.Changed, decide(light = false))
        assertEquals(VoiceSendDecision.Changed, decide(family = DeviceFamily.BLINDS))
        assertEquals(VoiceSendDecision.Changed, decide(action = VoiceAction.Value(VoiceIntent.LEVEL, VoiceValue(java.math.BigDecimal(40), VoiceUnit.PERCENT))))
    }
}
