package nl.hnogames.domoticz.triggers.routine

import com.google.gson.JsonParser
import nl.hnogames.domoticz.triggers.TriggerStore
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.json
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.routine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineCodesTest {
    private val prefs = FakeRoutinePrefs()
    private val store = RoutineStore(prefs)
    private val codes = RoutineStore.CODES_KEY
    private val secret = "s3cr3t"
    private val door = RoutineAction(7, "Door", false, RoutineCommand.FOLLOW_TRIGGER, exact = true, id = "a1")

    private fun withDoor(id: String = "r1", source: String = "tag-a") = routine(id, source).copy(actions = listOf(door))

    private fun put(routine: Routine) {
        assertEquals(RoutineWrite.OK, store.save(routine))
    }

    private fun entry() = (store.list() as RoutineList.Ok).entries.single()

    @Test
    fun aCodeIsOnlyGivenForTheDeviceAndServerItWasStoredFor() {
        val r = withDoor()
        assertEquals(RoutineWrite.OK, store.setCode(r, door, secret))
        assertEquals(secret, store.code(r, door))
        assertNull(store.code(r, door.copy(idx = 8)))
        assertNull(store.code(r, door.copy(isSceneOrGroup = true)))
        assertNull(store.code(r, door.copy(id = "a2")))
        assertNull(store.code(r, door.copy(id = null)))
        assertNull(store.code(r.copy(id = "r2"), door))
        assertNull(store.code(r.copy(serverId = "s2"), door))
        assertNull(store.code(r.copy(serverId = null, serverName = null, activeServer = true), door))
        store.setCode(r, door, null)
        assertNull(store.code(r, door))
    }

    @Test
    fun aCodeIsInNoTextOfTheRoutine() {
        val r = withDoor()
        put(r)
        store.setCode(r, door, secret)
        val stored = RoutineCodes.read(prefs.map[codes])!!
        for (text in listOf(
            r.toString(), door.toString(), RoutineStore.baselineOf(r), prefs.map.getValue(RoutineStore.KEY),
            stored.toString(), entry().toString(),
        )) assertFalse(secret in text)
        assertTrue(RoutineStore.isRoutineKey(codes))
        assertTrue(TriggerStore.isBackupKey(RoutineStore.backupKey(codes)))
    }

    @Test
    fun deletingARoutineRemovesItsCodes_andUndoBringsThemBack() {
        val r = withDoor()
        put(r)
        store.setCode(r, door, secret)
        val (result, removed) = store.deleteForUndo(entry())
        assertEquals(RoutineWrite.OK, result)
        assertNull(store.code(r, door))
        assertFalse(secret in prefs.map.getValue(codes))
        assertEquals(RoutineWrite.OK, store.restore(removed!!))
        assertEquals(secret, store.code(r, door))
        // and when something else changed in between
        val again = store.deleteForUndo(entry()).second!!
        store.save(routine("r2", "tag-b"))
        assertEquals(RoutineWrite.OK, store.restore(again))
        assertEquals(secret, store.code(r, door))
    }

    @Test
    fun savingARoutineWithoutTheAction_orWithAnotherDevice_removesItsCode() {
        for (changed in listOf(emptyList(), listOf(door.copy(idx = 8)))) {
            put(withDoor())
            store.setCode(withDoor(), door, secret)
            put(withDoor().copy(actions = changed))
            assertFalse(secret in prefs.map.getValue(codes))
        }
    }

    @Test
    fun damagedCodes_areNeverSent_andNeverDropped() {
        val r = withDoor()
        put(r)
        for (damaged in listOf("{broken", """{"version":1,"routines":{"r1":{"a1":{"idx":7}}}}""", """{"version":2}""")) {
            prefs.map[codes] = damaged
            assertNull(store.code(r, door))
            assertEquals(RoutineWrite.OK, store.save(routine("r2", "tag-b")))
            assertEquals(damaged, prefs.map[codes])
        }
        // of a newer version: not replaced even to set a code
        assertEquals(RoutineWrite.NEWER_VERSION, store.setCode(r, door, secret))
        prefs.map[codes] = "{broken"
        assertEquals(RoutineWrite.BLOCKED, store.setCode(r, door, null))
        assertEquals(RoutineWrite.OK, store.setCode(r, door, secret))
        assertEquals("{broken", prefs.map[RoutineStore.backupKey(codes)])
        assertEquals(secret, store.code(r, door))
    }

    @Test
    fun import_bringsCodesOnlyWithTheirRoutines() {
        val r = withDoor()
        put(r)
        store.setCode(r, door, secret)
        val current = prefs.map.getValue(RoutineStore.KEY)
        val currentCodes = prefs.map.getValue(codes)

        fun codeAfter(imported: Map<String, String>, of: Routine): String? {
            val target = FakeRoutinePrefs()
            target.map[RoutineStore.KEY] = current
            target.map[codes] = currentCodes
            target.map.putAll(RoutineStore.importValues(imported, current, null, currentCodes))
            return RoutineStore(target).code(of, door)
        }

        val theirs = FakeRoutinePrefs().also { RoutineStore(it).setCode(r, door, "theirs") }.map.getValue(codes)
        val same = mapOf(RoutineStore.KEY to current)
        assertEquals("theirs", codeAfter(same + (codes to theirs), r))
        assertEquals(secret, codeAfter(same, r))
        // codes without routines change nothing
        assertEquals(secret, codeAfter(mapOf(codes to theirs), r))
        // another routine gets neither
        val other = withDoor("r2", "tag-b")
        val otherList = mapOf(RoutineStore.KEY to RoutineJson.write(listOf(RoutineEntry.Ready(other))), codes to theirs)
        assertNull(codeAfter(otherList, other))
        assertNull(codeAfter(otherList, r))
    }

    @Test
    fun actionIdAndAllowGuarded_areSchema2_andRoundTrip() {
        for (action in listOf(door.copy(exact = false), door.copy(exact = false, id = null, allowGuarded = true))) {
            val r = routine().copy(actions = listOf(action))
            assertTrue(r.usesSchema2)
            assertEquals(r, RoutineJson.parseSchema2(json(r)))
        }
        val twice = withDoor().copy(actions = listOf(door, door.copy(idx = 8)))
        assertNull(RoutineJson.parseSchema2(json(twice)))
        // a schema 1 routine keeps refusing whatever it stores
        val v1 = json()
        v1.getAsJsonArray("actions")[0].asJsonObject.apply {
            addProperty("allowGuarded", true)
            addProperty("exact", true)
            addProperty("id", "a1")
        }
        val read = (RoutineJson.readEntry(JsonParser.parseString(v1.toString())) as RoutineEntry.Ready).routine
        assertFalse(read.usesSchema2)
        assertEquals(listOf(false, false), read.actions.single().let { listOf(it.exact, it.allowGuarded) })
    }
}
