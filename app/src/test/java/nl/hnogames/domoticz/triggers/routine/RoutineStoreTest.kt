package nl.hnogames.domoticz.triggers.routine

import com.google.gson.JsonObject
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerStore
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.file
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.json
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.routine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineStoreTest {
    private val prefs = FakeRoutinePrefs()
    private val store = RoutineStore(prefs)
    private val key = RoutineStore.KEY
    private val claimsKey = RoutineStore.CLAIMS_KEY
    private val both = setOf(key, claimsKey)

    private fun entries() = (store.list() as RoutineList.Ok).entries

    private fun entry(id: String) = entries().first { it is RoutineEntry.Ready && it.routine.id == id }

    @Test
    fun absentKeys_readsWriteNothing() {
        assertEquals(RoutineList.Missing, store.list())
        assertTrue(store.usedSources(TriggerKind.NFC).isEmpty())
        assertTrue(prefs.commits.isEmpty())
    }

    @Test
    fun save_writesTheRoutinesInOneCommit_andNoClaims() {
        assertEquals(RoutineWrite.OK, store.save(routine("r1", "tag-a", "tag-b")))
        assertEquals(listOf(setOf(key)), prefs.commits)
    }

    @Test
    fun save_replacesById() {
        store.save(routine("r1", "tag-a"))
        store.save(routine("r1", "tag-b").copy(enabled = false))
        assertEquals(1, entries().size)
        assertEquals(setOf("tag-b"), store.usedSources(TriggerKind.NFC))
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
    fun blockedRoutine_isNotReplaced_andCanBeDeleted() {
        val newer = json(routine("new", "tag-a")).apply { addProperty("schema", 2) }
        prefs.map[key] = file(newer)
        assertEquals(RoutineWrite.BLOCKED, store.save(routine("new")))
        assertEquals(RoutineWrite.OK, store.save(routine("r1", "tag-b")))
        assertTrue(prefs.map.getValue(key).contains(newer.toString()))
        assertEquals(RoutineWrite.OK, store.delete(entries().first { it is RoutineEntry.Blocked }))
        assertEquals(1, entries().size)
    }

    @Test
    fun damagedRoutines_areBackedUpBeforeOverwrite() {
        store.save(routine("r1", "tag-a"))
        prefs.map[key] = "{broken"
        assertEquals(RoutineWrite.OK, store.discardUnreadable())
        assertEquals("{broken", prefs.map[RoutineStore.backupKey(key)])
        assertTrue(entries().isEmpty())
        assertEquals(RoutineWrite.INVALID, store.discardUnreadable())
    }

    @Test
    fun aSchema2Routine_survivesChangesToOthers() {
        val two = json(routine("new", "tag-a").copy(note = "kept"))
        prefs.map[key] = file(two).replaceFirst("\"version\":1", "\"version\":2")
        assertEquals(RoutineWrite.OK, store.save(routine("r2", "tag-b")))
        val written = prefs.map.getValue(key)
        assertTrue(written.contains(two.toString()))
        assertEquals(2, com.google.gson.JsonParser.parseString(written).asJsonObject.get("version").asInt)
    }

    @Test
    fun newerFile_isNeverOverwritten() {
        for (raw in listOf("""{"version":3,"routines":[]}""", """{"version":3,"other":1}""")) {
            prefs.map[key] = raw
            assertEquals(RoutineWrite.NEWER_VERSION, store.save(routine()))
        }
        assertTrue(prefs.commits.isEmpty())
    }

    @Test
    fun exportKeepsBothKeys_andLeavesBackupsOut() {
        for (k in both) {
            assertFalse(TriggerStore.isBackupKey(k))
            assertTrue(TriggerStore.isBackupKey(RoutineStore.backupKey(k)))
        }
    }

    private fun import(imported: Map<String, *>) =
        RoutineStore.importValues(imported, prefs.map[key])

    @Test
    fun import_takesTheStoredRoutines() {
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
    fun import_overUnreadableRoutines_backsThemUp() {
        prefs.map[key] = "{a"
        val values = import(mapOf(key to file(json())))
        assertEquals("{a", values[RoutineStore.backupKey(key)])
    }

    @Test
    fun aTriggerListOfAnotherType_isNotImported() {
        assertTrue(RoutineStore.isWrongTypeTriggerList("wifi", 5))
        assertFalse(RoutineStore.isWrongTypeTriggerList("wifi", "[]"))
        assertFalse(RoutineStore.isWrongTypeTriggerList("other", 5))
    }

    @Test
    fun import_ofUnreadableRoutines_keepsTheCurrentOnes() {
        store.save(routine("r1", "tag-a"))
        for (broken in listOf("{broken", """{"version":3,"routines":[]}""")) {
            assertTrue(import(mapOf(key to broken)).isEmpty())
        }
    }

    @Test
    fun deleteThenRestore_putsTheListBackExactly() {
        store.save(routine("r1", "tag-a"))
        store.save(routine("r2", "tag-b"))
        val routines = prefs.map[key]
        val (result, removed) = store.deleteForUndo(entry("r1"))
        assertEquals(RoutineWrite.OK, result)
        assertEquals(RoutineWrite.OK, store.restore(removed!!))
        assertEquals(routines, prefs.map[key])
        store.restore(removed)
        assertEquals("twice changes nothing", 2, entries().size)
    }

    @Test
    fun restore_afterAnotherChange_putsTheRoutineBackAtItsPlace() {
        store.save(routine("r1", "tag-a"))
        store.save(routine("r2", "tag-b"))
        val removed = store.deleteForUndo(entry("r1")).second!!
        store.save(routine("r3", "tag-c"))
        assertEquals(RoutineWrite.OK, store.restore(removed))
        assertEquals(listOf("r1", "r2", "r3"), entries().map { (it as RoutineEntry.Ready).routine.id })
    }

    @Test
    fun deleteOfAMissingEntry_givesNothingToRestore() {
        assertEquals(null, store.deleteForUndo(RoutineEntry.Ready(routine())).second)
        assertTrue(prefs.commits.isEmpty())
    }

    @Test
    fun anUnreadableList_isLeftByteIdentical_bySaveDeleteAndRestore() {
        store.save(routine("r1", "tag-a"))
        store.save(routine("r2", "tag-b"))
        val removed = store.deleteForUndo(entry("r2")).second!!
        prefs.map[key] = "broken{"
        val before = HashMap(prefs.map)
        prefs.commits.clear()
        assertEquals(RoutineWrite.BLOCKED, store.save(routine("r3", "tag-c")))
        assertEquals(RoutineWrite.BLOCKED, store.restore(removed))
        assertEquals(RoutineWrite.BLOCKED, store.delete(RoutineEntry.Ready(routine("r1"))))
        assertTrue(prefs.commits.isEmpty())
        assertEquals(before, prefs.map)
    }

    @Test
    fun usedSources_areThoseTheRoutinesName() {
        store.save(routine("r1", "tag-a"))
        assertEquals(setOf("tag-a"), store.usedSources(TriggerKind.NFC))
        assertTrue(store.usedSources(TriggerKind.QR).isEmpty())
    }

    @Test
    fun turningARoutineOnClearsANoteThatOnlyAskedToLook() {
        for ((note, kept) in listOf("unknown" to null, "beacon_off" to null, "damaged_list" to null, "duplicate" to "duplicate")) {
            val store = RoutineStore(FakeRoutinePrefs())
            val routine = RoutineFixtures.routine("r1").copy(enabled = false, note = note)
            store.save(routine)
            val baseline = RoutineStore.baselineOf(routine)
            assertEquals(RoutineWrite.OK, store.setEnabled("r1", true))
            val now = (store.list() as RoutineList.Ok).entries.filterIsInstance<RoutineEntry.Ready>().single().routine
            assertEquals(kept, now.note)
            // the switch of the hub is no conflict for an open edit, and the edit does not bring the note back
            val saved = store.saveEdited(routine.copy(name = "Mine"), baseline, true)
            assertTrue(saved is RoutineSave.Saved)
            val after = (store.list() as RoutineList.Ok).entries.filterIsInstance<RoutineEntry.Ready>().single().routine
            assertEquals(kept, after.note)
        }
    }

    @Test
    fun anImportBringsNoConfirmationThisDeviceDoesNotHave() {
        val plain = RoutineFixtures.routine("r1")
        val confirmed = plain.copy(actions = plain.actions.map { it.copy(allowGuarded = true, id = "a1") })
        fun json(r: Routine) = RoutineJson.write(listOf(RoutineEntry.Ready(r)), JsonObject())
        fun imported(file: Routine, current: Routine?): Boolean {
            val values = RoutineStore.importValues(mapOf("routines" to json(file)), current?.let(::json))
            val read = RoutineJson.read(values["routines"]) as RoutineList.Ok
            val after = (read.entries.single() as RoutineEntry.Ready).routine
            val confirmed = after.actions.single().let { it.allowGuarded && !it.unconfirmed }
            assertEquals(confirmed, after.enabled)
            return confirmed
        }
        assertTrue(imported(confirmed, confirmed))
        assertFalse(imported(confirmed, null))
        assertFalse(imported(confirmed, plain.copy(actions = plain.actions.map { it.copy(id = "a1") })))
        val wider = confirmed.copy(triggers = confirmed.triggers + confirmed.triggers[0].copy(source = "tag-new"))
        assertFalse(imported(wider, confirmed))
        assertFalse(imported(confirmed.copy(serverId = "other"), confirmed))
    }

    @Test fun anImportNeverWritesClaims() {
        val mine = RoutineFixtures.file(RoutineFixtures.json(RoutineFixtures.routine("r1", "tag-a")))
        val file = mapOf(
            "routines" to RoutineFixtures.file(RoutineFixtures.json(RoutineFixtures.routine("r2", "tag-b"))),
            "routine_claims" to "broken{",
        )
        val values = RoutineStore.importValues(file, mine)
        assertTrue("routines" in values)
        assertFalse(values.keys.any { it.startsWith(RoutineStore.CLAIMS_KEY) })
        // claims only: nothing to write at all
        assertTrue(RoutineStore.importValues(mapOf("routine_claims" to "broken{"), mine).isEmpty())
    }

    @Test fun aNewVoiceStarterMayNotTakeTheAliasOfAnotherRoutine() {
        fun voice(id: String, phrase: String, alias: String) = RoutineFixtures.routine(id).copy(
            triggers = listOf(
                RoutineTrigger(
                    TriggerKind.SPEECH, phrase, TriggerEvent.FIRE, name = alias,
                    data = JsonObject().apply { addProperty("alias", alias) },
                ),
            ),
        )
        assertEquals(RoutineWrite.OK, store.save(voice("a", "movie time", "cinema")))
        val second = voice("b", "lights out", "Cinema")
        assertEquals(RoutineSave.SourceUsed, store.saveEdited(second, null, true))
        assertTrue(store.saveEdited(voice("b", "lights out", "night"), null, true) is RoutineSave.Saved)
    }

    @Test fun aYesSwitchesAnUnconfirmedRoutineOn_onlyAsItWasShown() {
        val plain = RoutineFixtures.routine("u1")
        val routine = plain.copy(
            enabled = false, note = RoutineMigration.NOTE_IMPORTED,
            actions = plain.actions.map { it.copy(exact = true, unconfirmed = true) },
        )
        val store = RoutineStore(FakeRoutinePrefs())
        assertEquals(RoutineWrite.OK, store.save(routine))
        assertEquals(RoutineWrite.UNCONFIRMED, store.setEnabled("u1", true))
        val shown = RoutineStore.baselineOf(routine)
        assertEquals(RoutineWrite.INVALID, store.confirmAndEnable("u1", RoutineStore.baselineOf(plain), { true }))
        assertEquals(RoutineWrite.OK, store.confirmAndEnable("u1", shown, { true }))
        val now = (store.list() as RoutineList.Ok).entries.filterIsInstance<RoutineEntry.Ready>().single().routine
        assertTrue(now.enabled)
        assertNull(now.note)
        assertTrue(now.actions.all { it.allowGuarded && !it.unconfirmed })
    }

    @Test fun aYesGivesAnExactActionThatFollowsItsTriggerNothingMore() {
        val plain = RoutineFixtures.routine("u1")
        val follow = plain.actions.single().copy(command = RoutineCommand.FOLLOW_TRIGGER, exact = true, unconfirmed = true)
        val routine = plain.copy(
            enabled = false,
            actions = listOf(follow, follow.copy(idx = 6, allowGuarded = true), follow.copy(idx = 7, command = RoutineCommand.ON)),
        )
        val store = RoutineStore(FakeRoutinePrefs())
        assertEquals(RoutineWrite.OK, store.save(routine))
        assertEquals(RoutineWrite.OK, store.confirmAndEnable("u1", RoutineStore.baselineOf(routine), { true }))
        val now = (store.list() as RoutineList.Ok).entries.filterIsInstance<RoutineEntry.Ready>().single().routine
        assertEquals(listOf(false, true, true), now.actions.map { it.allowGuarded })
        assertTrue(now.actions.none { it.unconfirmed })
    }

    @Test fun valuesAndRemovalsGoInOneCommit() {
        val prefs = FakeRoutinePrefs().apply { map["nfc_tags"] = "[]" }
        assertTrue(prefs.commit(mapOf(RoutineStore.KEY to "x"), setOf("nfc_tags")))
        assertEquals(mapOf(RoutineStore.KEY to "x"), prefs.map)
        assertEquals(1, prefs.commits.size)
    }

    @Test fun aFailedCommitIsTriedOnceMore() {
        val prefs = FakeRoutinePrefs().apply { fail = true }
        assertEquals(RoutineWrite.COMMIT_FAILED, RoutineStore(prefs).save(RoutineFixtures.routine()))
        assertEquals(2, prefs.commits.size)
    }

    @Test fun storedClaimsAreNeitherReadNorWritten() {
        val prefs = FakeRoutinePrefs().apply { map[RoutineStore.CLAIMS_KEY] = """{"version":99}""" }
        val store = RoutineStore(prefs)
        assertEquals(RoutineWrite.OK, store.save(RoutineFixtures.routine()))
        assertFalse(store.snapshot().isNewer())
        assertEquals(RoutineWrite.OK, store.delete((store.list() as RoutineList.Ok).entries.single()))
        assertEquals("""{"version":99}""", prefs.map[RoutineStore.CLAIMS_KEY])
        assertEquals(setOf(RoutineStore.KEY), prefs.commits.flatten().toSet())
    }

    @Test fun aStarterMayBeShared() {
        val store = RoutineStore(FakeRoutinePrefs())
        assertEquals(RoutineWrite.OK, store.save(RoutineFixtures.routine("a")))
        assertTrue(store.saveEdited(RoutineFixtures.routine("b"), null) is RoutineSave.Saved)
    }

    private fun spoken(id: String) = RoutineFixtures.routine(id)
        .copy(triggers = listOf(RoutineTrigger(TriggerKind.SPEECH, "movie time", TriggerEvent.FIRE)))

    @Test fun aTakenPhraseIsRefused() {
        val store = RoutineStore(FakeRoutinePrefs())
        assertEquals(RoutineWrite.OK, store.save(spoken("a")))
        assertEquals(RoutineSave.SourceUsed, store.saveEdited(spoken("b"), null))
    }

    @Test fun restoreWithSharedStarter() {
        val store = RoutineStore(FakeRoutinePrefs())
        store.save(RoutineFixtures.routine("a"))
        val removed = store.deleteForUndo((store.list() as RoutineList.Ok).entries.single()).second!!
        store.save(RoutineFixtures.routine("b"))
        assertEquals(RoutineWrite.OK, store.restore(removed))
        assertEquals(2, (store.list() as RoutineList.Ok).entries.size)
    }

    @Test fun restoreRefusesAPhraseTakenSince() {
        val store = RoutineStore(FakeRoutinePrefs())
        store.save(spoken("a"))
        val removed = store.deleteForUndo((store.list() as RoutineList.Ok).entries.single()).second!!
        store.save(spoken("b"))
        assertEquals(RoutineWrite.BLOCKED, store.restore(removed))
    }
}
