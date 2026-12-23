package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerStore
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.file
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.json
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.routine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineStoreTest {
    private val prefs = FakeRoutinePrefs()
    private val store = RoutineStore(prefs)
    private val key = RoutineStore.KEY
    private val claimsKey = RoutineStore.CLAIMS_KEY
    private val both = setOf(key, claimsKey)

    private fun claimed(source: String) = store.isClaimed(TriggerKind.NFC, source)

    private fun entries() = (store.list() as RoutineList.Ok).entries

    private fun entry(id: String) = entries().first { it is RoutineEntry.Ready && it.routine.id == id }

    @Test
    fun absentKeys_claimNothing_andReadsWriteNothing() {
        assertEquals(RoutineList.Missing, store.list())
        assertEquals(ClaimState.FREE, claimed("tag-a"))
        assertTrue(prefs.commits.isEmpty())
    }

    @Test
    fun save_writesBothKeysInOneCommit_andClaimsTheSources() {
        assertEquals(RoutineWrite.OK, store.save(routine("r1", "tag-a", "tag-b")))
        assertEquals(listOf(both), prefs.commits)
        assertEquals(ClaimState.CLAIMED, claimed("tag-a"))
        assertEquals(ClaimState.CLAIMED, claimed("tag-b"))
        assertEquals(ClaimState.FREE, claimed("tag-c"))
        assertEquals(ClaimState.FREE, store.isClaimed(TriggerKind.QR, "tag-a"))
    }

    @Test
    fun save_replacesById_andReleasesDroppedSources() {
        store.save(routine("r1", "tag-a"))
        store.save(routine("r1", "tag-b").copy(enabled = false))
        assertEquals(1, entries().size)
        assertEquals(ClaimState.FREE, claimed("tag-a"))
        assertEquals("disabled still claims", ClaimState.CLAIMED, claimed("tag-b"))
    }

    @Test
    fun delete_keepsAClaimAnotherRoutineNeeds() {
        store.save(routine("r1", "tag-a", "tag-b"))
        store.save(routine("r2", "tag-a"))
        store.delete(entry("r1"))
        assertEquals(ClaimState.CLAIMED, claimed("tag-a"))
        assertEquals(ClaimState.FREE, claimed("tag-b"))
        store.delete(entry("r2"))
        assertEquals(ClaimState.FREE, claimed("tag-a"))
    }

    @Test
    fun invalidRoutine_isNotWritten() {
        val bad = routine().copy(actions = listOf(RoutineAction(1, "x", false, RoutineCommand.SETPOINT, Double.NaN)))
        assertEquals(RoutineWrite.INVALID, store.save(bad))
        assertEquals(
            RoutineWrite.INVALID,
            store.save(routine().copy(checks = listOf(RoutineCheck.SensorRange(1, "", "temp", Double.NEGATIVE_INFINITY, null))))
        )
        assertTrue(prefs.commits.isEmpty())
    }

    @Test
    fun failedCommit_isReported() {
        prefs.fail = true
        assertEquals(RoutineWrite.COMMIT_FAILED, store.save(routine()))
        assertEquals(RoutineWrite.COMMIT_FAILED, store.delete(RoutineEntry.Ready(routine())))
    }

    @Test
    fun blockedRoutine_staysClaimed_isNotReplaced_andCanBeDeleted() {
        val newer = json(routine("new", "tag-a")).apply { addProperty("schema", 2) }
        prefs.map[key] = file(newer)
        assertEquals(ClaimState.CLAIMED, claimed("tag-a"))
        assertEquals(RoutineWrite.BLOCKED, store.save(routine("new")))
        assertEquals(RoutineWrite.OK, store.save(routine("r1", "tag-b")))
        assertTrue(prefs.map.getValue(key).contains(newer.toString()))
        assertEquals(RoutineWrite.OK, store.delete(entries().first { it is RoutineEntry.Blocked }))
        assertEquals(1, entries().size)
        assertEquals(ClaimState.FREE, claimed("tag-a"))
    }

    @Test
    fun noClaimIsReleased_whileAStoredRoutineCannotBeReadInFull() {
        store.save(routine("r1", "tag-a"))
        store.save(routine("r2", "tag-b"))
        prefs.map[key] = file(json(routine("r2", "tag-b")), """{"schema":1,"id":"opaque","when":"?"}""")
        store.delete(entry("r2"))
        assertEquals(ClaimState.CLAIMED, claimed("tag-a"))
        assertEquals(ClaimState.CLAIMED, claimed("tag-b"))
        store.delete(entries().single())
        assertEquals(ClaimState.FREE, claimed("tag-a"))
    }

    @Test
    fun damagedClaims_countEverySourceOfAReadableRoutine() {
        store.save(routine("r1", "tag-a"))
        prefs.map[claimsKey] = "{broken"
        assertEquals(ClaimState.CLAIMED, claimed("tag-a"))
        assertEquals(ClaimState.FREE, claimed("tag-b"))
        store.save(routine("r2", "tag-b"))
        assertEquals("{broken", prefs.map[RoutineStore.backupKey(claimsKey)])
        assertEquals(ClaimState.CLAIMED, claimed("tag-a"))
    }

    @Test
    fun damagedRoutines_keepTheClaims_andAreBackedUpBeforeOverwrite() {
        store.save(routine("r1", "tag-a"))
        prefs.map[key] = "{broken"
        assertEquals(ClaimState.CLAIMED, claimed("tag-a"))
        assertEquals(ClaimState.FREE, claimed("tag-b"))
        store.save(routine("r2", "tag-b"))
        assertEquals("{broken", prefs.map[RoutineStore.backupKey(key)])
        assertEquals(ClaimState.CLAIMED, claimed("tag-a"))
        assertEquals(ClaimState.CLAIMED, claimed("tag-b"))
    }

    @Test
    fun bothDamaged_isUnknown() {
        prefs.map[key] = "{broken"
        prefs.map[claimsKey] = "{broken"
        assertEquals(ClaimState.UNKNOWN, claimed("tag-a"))
        prefs.map.remove(claimsKey)
        assertEquals(ClaimState.UNKNOWN, claimed("tag-a"))
        prefs.map.remove(key)
        prefs.map[claimsKey] = "{broken"
        assertEquals(ClaimState.UNKNOWN, claimed("tag-a"))
    }

    @Test
    fun newerFile_isNeverOverwritten() {
        for (raw in listOf("""{"version":2,"routines":[]}""", """{"version":2,"other":1}""")) {
            prefs.map[key] = raw
            assertEquals(RoutineWrite.NEWER_VERSION, store.save(routine()))
        }
        assertTrue(prefs.commits.isEmpty())
    }

    @Test
    fun unknownClaimFields_survive() {
        prefs.map[key] = file(json(routine("r1", "tag-a")))
        prefs.map[claimsKey] = """{"new0":0,"version":1,"claims":[{"kind":"NFC","source":"tag-a","new1":1}]}"""
        store.save(routine("r2", "tag-b"))
        assertTrue(prefs.map.getValue(claimsKey).contains("\"new0\":0"))
        assertTrue(prefs.map.getValue(claimsKey).contains("\"new1\":1"))
    }

    @Test
    fun exportKeepsBothKeys_andLeavesBackupsOut() {
        for (k in both) {
            assertFalse(TriggerStore.isBackupKey(k))
            assertTrue(TriggerStore.isBackupKey(RoutineStore.backupKey(k)))
        }
    }

    private fun import(imported: Map<String, *>) =
        RoutineStore.importValues(imported, prefs.map[key], prefs.map[claimsKey])

    @Test
    fun import_takesThePairTogether() {
        store.save(routine("r1", "tag-a"))
        val exported = HashMap(prefs.map)
        assertEquals(exported, import(exported))
    }

    @Test
    fun import_withoutRoutines_leavesTheCurrentOnes() {
        store.save(routine())
        assertTrue(import(mapOf("other" to "x")).isEmpty())
        assertTrue(import(mapOf(claimsKey to """{"version":1,"claims":[]}""")).isEmpty())
        assertTrue(import(mapOf(key to 5)).isEmpty())
    }

    @Test
    fun import_withoutClaims_makesThemFromTheRoutines() {
        store.save(routine("r1", "tag-a"))
        prefs.map.putAll(import(mapOf(key to file(json(routine("r2", "tag-b"))))))
        assertEquals(ClaimState.CLAIMED, claimed("tag-b"))
        assertEquals(ClaimState.FREE, claimed("tag-a"))
        assertTrue(import(mapOf(key to "{broken")).isEmpty())
    }

    @Test
    fun import_overUnreadableValues_backsThemUp() {
        prefs.map[key] = "{a"
        prefs.map[claimsKey] = "{b"
        val values = import(mapOf(key to file(json())))
        assertEquals("{a", values[RoutineStore.backupKey(key)])
        assertEquals("{b", values[RoutineStore.backupKey(claimsKey)])
    }
}
