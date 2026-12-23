package nl.hnogames.domoticz.triggers

import nl.hnogames.domoticz.ui.device.DeviceFixtures
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.DomoticzValues
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SceneMemberGuardTest {
    private fun member(idx: Int) = DeviceFixtures.device("Light/Switch", "Switch", idx = idx)
    private fun lock(idx: Int) =
        DeviceFixtures.device("Light/Switch", "Switch", switchTypeVal = DomoticzValues.Device.Type.Value.DOORLOCK, idx = idx)

    private fun protectedMember(idx: Int) =
        DevicesInfo(JSONObject().put("idx", idx).put("Type", "Light/Switch").put("Protected", true).put("Timers", "false"))

    @Test
    fun plainMembersPass() {
        assertNull(SceneMemberGuard.refusal(listOf(1, 2, 1), listOf(member(1), member(2))))
    }

    @Test
    fun aLockOrAProtectedMemberBlocks() {
        assertEquals(SceneBlock.GUARDED, SceneMemberGuard.refusal(listOf(1, 2), listOf(member(1), lock(2))))
        assertEquals(SceneBlock.GUARDED, SceneMemberGuard.refusal(listOf(1), listOf(protectedMember(1))))
    }

    @Test
    fun membersThatCannotBeReadBlock() {
        assertEquals(SceneBlock.UNREADABLE, SceneMemberGuard.refusal(null, null))
        assertEquals(SceneBlock.UNREADABLE, SceneMemberGuard.refusal(emptyList(), emptyList()))
        assertEquals(SceneBlock.UNREADABLE, SceneMemberGuard.refusal(listOf(1), null))
        assertEquals(SceneBlock.UNREADABLE, SceneMemberGuard.refusal(listOf(1, 2), listOf(member(1))))
    }

    private val events = mutableListOf<String>()

    private fun check(ids: List<Int>?, devices: List<DevicesInfo>?, doneAfter: Int = Int.MAX_VALUE) {
        events.clear()
        var reads = 0
        SceneMemberGuard.sendChecked(
            isDone = { reads >= doneAfter },
            readMembers = { result -> reads++; result(ids) },
            readDevices = { asked, result -> reads++; events.add("read $asked"); result(devices) },
            send = { events.add("send") },
            blocked = { events.add(it.name) },
        )
    }

    @Test
    fun sendsOnlyAfterTheMembersPassed() {
        check(listOf(1, 1), listOf(member(1)))
        assertEquals(listOf("read [1]", "send"), events)
        check(listOf(1), listOf(lock(1)))
        assertEquals(listOf("read [1]", "GUARDED"), events)
        check(null, null)
        assertEquals(listOf("UNREADABLE"), events)
    }

    @Test
    fun nothingHappensAfterTheDeadline() {
        check(listOf(1), listOf(member(1)), doneAfter = 1)
        assertEquals(emptyList<String>(), events)
        check(listOf(1), listOf(member(1)), doneAfter = 2)
        assertEquals(listOf("read [1]"), events)
    }
}
