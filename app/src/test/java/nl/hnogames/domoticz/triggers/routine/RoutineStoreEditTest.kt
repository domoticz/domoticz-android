package nl.hnogames.domoticz.triggers.routine

import com.google.gson.JsonParser
import nl.hnogames.domoticz.triggers.TriggerEvent
import com.google.gson.JsonObject
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.file
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.json
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.routine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineStoreEditTest {
    private val prefs = FakeRoutinePrefs()
    private val store = RoutineStore(prefs)
    private val key = RoutineStore.KEY
    private val claimsKey = RoutineStore.CLAIMS_KEY

    private fun claimed(source: String) = store.isClaimed(TriggerKind.NFC, source)

    private fun stored(id: String = "r1") =
        (store.list() as RoutineList.Ok).entries.filterIsInstance<RoutineEntry.Ready>().single { it.routine.id == id }.routine

    private fun baseline(r: Routine) = RoutineStore.baselineOf(r)

    private fun given(r: Routine = routine()): String {
        assertEquals(RoutineWrite.OK, store.save(r))
        prefs.commits.clear()
        return baseline(r)
    }

    /** [result] is what [call] returns, and nothing is written. */
    private fun <T> untouched(result: T, call: () -> T) {
        val before = HashMap(prefs.map)
        prefs.commits.clear()
        assertEquals(result, call())
        assertTrue(prefs.commits.isEmpty())
        assertEquals(before, prefs.map)
    }

    @Test
    fun aNewRoutine_isSaved_andASecondSaveWritesNothing() {
        val saved = RoutineSave.Saved(baseline(routine()))
        assertEquals(saved, store.saveEdited(routine(), null))
        assertEquals(listOf(setOf(key, claimsKey)), prefs.commits)
        untouched<RoutineSave>(saved) { store.saveEdited(routine(), null) }
    }

    @Test
    fun aChangeSinceTheBaseline_isAConflict_thatCanBeOverwritten() {
        val old = given()
        val other = routine().copy(name = "Theirs")
        store.save(other)
        val mine = routine().copy(name = "Mine")
        untouched<RoutineSave>(RoutineSave.Changed(baseline(other))) { store.saveEdited(mine, old) }
        assertEquals(RoutineSave.Saved(baseline(mine)), store.saveEdited(mine, baseline(other)))
        assertEquals("Mine", stored().name)
    }

    @Test
    fun aDeletedRoutine_isGone() {
        val old = given()
        store.delete(RoutineEntry.Ready(routine()))
        untouched<RoutineSave>(RoutineSave.Gone) { store.saveEdited(routine().copy(name = "Mine"), old) }
    }

    @Test
    fun theSwitch_isNoConflict_andIsNotUndone() {
        val old = given()
        assertEquals(RoutineWrite.OK, store.setEnabled("r1", false))
        val mine = routine().copy(name = "Mine")
        assertEquals(RoutineSave.Saved(baseline(mine.copy(enabled = false))), store.saveEdited(mine, old))
        assertEquals("Mine", stored().name)
        assertEquals(false, stored().enabled)
    }

    @Test
    fun sourcesAreClaimedAndReleasedInOneCommit() {
        val old = given(routine("r1", "tag-a"))
        store.saveEdited(routine("r1", "tag-b"), old)
        assertEquals(listOf(setOf(key, claimsKey)), prefs.commits)
        assertEquals(ClaimState.FREE, claimed("tag-a"))
        assertEquals(ClaimState.CLAIMED, claimed("tag-b"))
    }

    @Test
    fun aSourceOfAnotherRoutine_cannotBeAdded_butAnOwnedSharedOneStays() {
        store.save(routine("r2", "tag-a"))
        untouched<RoutineSave>(RoutineSave.SourceUsed) { store.saveEdited(routine("r1", "tag-a"), null) }
        store.save(routine("r1", "tag-a"))
        val mine = routine("r1", "tag-a").copy(name = "Mine")
        assertEquals(RoutineSave.Saved(baseline(mine)), store.saveEdited(mine, baseline(routine("r1", "tag-a"))))
    }

    @Test
    fun heldAfterSave_namesTheRemovedSourcesThatStayClaimed() {
        store.save(routine("r1", "tag-a", "tag-b"))
        store.save(routine("r2", "tag-a"))
        assertEquals(listOf(RoutineSource("NFC", "tag-a")), store.heldAfterSave(routine("r1", "tag-c")))
        val newer = json(routine("new", "tag-b")).apply { addProperty("schema", 2) }
        prefs.map[key] = file(json(routine("r1", "tag-a", "tag-b")), newer)
        assertEquals(
            listOf(RoutineSource("NFC", "tag-a"), RoutineSource("NFC", "tag-b")),
            store.heldAfterSave(routine("r1", "tag-c")),
        )
    }

    @Test
    fun unreadableAndNewerData_isLeftAsItIs() {
        val old = given()
        val mine = routine().copy(name = "Mine")
        val damagedEntry = json().apply { remove("actions") }
        val newerEntry = json().apply { addProperty("schema", 3) }
        for ((raw, result) in listOf(
            "broken{" to RoutineSave.Unreadable,
            file(damagedEntry) to RoutineSave.Unreadable,
            file(newerEntry) to RoutineSave.Newer,
            """{"version":3,"routines":[]}""" to RoutineSave.Newer,
        )) {
            prefs.map[key] = raw
            untouched(result) { store.saveEdited(mine, old) }
        }
        prefs.map[key] = file(json())
        prefs.map[claimsKey] = """{"version":2,"claims":[]}"""
        untouched<RoutineSave>(RoutineSave.Newer) { store.saveEdited(mine, old) }
    }

    @Test
    fun invalidAndFailedSaves() {
        assertEquals(RoutineSave.Invalid, store.saveEdited(routine().copy(actions = emptyList()), null))
        prefs.fail = true
        assertEquals(RoutineSave.CommitFailed, store.saveEdited(routine(), null))
    }

    @Test
    fun unknownFields_surviveTheSwitchAndAnEdit() {
        val json = json().apply { addProperty("future", 7) }
        json.getAsJsonArray("actions")[0].asJsonObject.addProperty("later", "x")
        prefs.map[key] = file(json)
        store.resolveUnknown()
        store.setEnabled("r1", false)
        val read = stored()
        store.saveEdited(read.copy(name = "Mine"), baseline(read))
        val written = JsonParser.parseString(prefs.map.getValue(key)).asJsonObject.getAsJsonArray("routines")[0].asJsonObject
        assertEquals("Mine", written.get("name").asString)
        assertEquals(7, written.get("future").asInt)
        assertEquals("x", written.getAsJsonArray("actions")[0].asJsonObject.get("later").asString)
    }

    @Test
    fun undo_doesNotReplaceANewerVersion_orTakeASourceBack() {
        store.save(routine("r1", "tag-a"))
        val removed = store.deleteForUndo(RoutineEntry.Ready(routine("r1", "tag-a"))).second!!
        store.save(routine("r1", "tag-a").copy(name = "Newer"))
        untouched(RoutineWrite.BLOCKED) { store.restore(removed) }
        store.delete(RoutineEntry.Ready(routine("r1")))
        store.save(routine("r2", "tag-a"))
        untouched(RoutineWrite.BLOCKED) { store.restore(removed) }
    }

    @Test
    fun undo_restoresARoutineThatSharedItsSourceBefore() {
        store.save(routine("r1", "tag-a"))
        store.save(routine("r2", "tag-a"))
        val removed = store.deleteForUndo(RoutineEntry.Ready(routine("r1", "tag-a"))).second!!
        store.save(routine("r3", "tag-c"))
        assertEquals(RoutineWrite.OK, store.restore(removed))
        assertEquals("tag-a", stored("r1").triggers.single().source)
    }

    private fun waiting(id: String) = RoutineFixtures.routine(id, "tag-$id").copy(
        enabled = false,
        actions = listOf(RoutineAction(1, "Lamp", false, RoutineCommand.ON, unconfirmed = true, id = "a-$id")),
    )

    private fun stored(store: RoutineStore) =
        (store.list() as RoutineList.Ok).entries.filterIsInstance<RoutineEntry.Ready>().map { it.routine }

    private fun yes(routine: Routine, vararg guarded: String) =
        RoutineYes(routine.id, RoutineStore.baselineOf(routine), guarded.toSet())

    @Test fun confirmAllOneCommit() {
        val prefs = FakeRoutinePrefs()
        val store = RoutineStore(prefs)
        store.save(waiting("1"))
        store.save(waiting("2"))
        val (one, two) = stored(store)
        prefs.commits.clear()
        assertEquals(listOf(RoutineWrite.OK, RoutineWrite.OK), store.confirmAndEnableAll(listOf(yes(one), yes(two, "a-2"))))
        assertEquals(1, prefs.commits.size)
        assertTrue(stored(store).all { it.enabled && it.actions.none { a -> a.unconfirmed } })
        assertEquals(listOf(false, true), stored(store).map { it.actions.single().allowGuarded })
    }

    @Test fun confirmAllSkipsChangedItem() {
        val store = RoutineStore(FakeRoutinePrefs())
        store.save(waiting("1"))
        store.save(waiting("2"))
        val (one, two) = stored(store)
        store.save(one.copy(name = "Changed"))
        assertEquals(
            listOf(RoutineWrite.INVALID, RoutineWrite.OK, RoutineWrite.INVALID),
            store.confirmAndEnableAll(listOf(yes(one), yes(two), yes(waiting("3")))),
        )
        assertEquals(listOf(false, true), stored(store).map { it.enabled })
    }

    @Test fun lampGetsNoAllowGuarded_evenWhenItBringsOne() {
        val store = RoutineStore(FakeRoutinePrefs())
        val routine = waiting("1")
        store.save(routine.copy(actions = routine.actions.map { it.copy(allowGuarded = true) }))
        assertEquals(listOf(RoutineWrite.OK), store.confirmAndEnableAll(listOf(yes(stored(store).single()))))
        assertEquals(false, stored(store).single().actions.single().allowGuarded)
    }

    private fun voice(id: String, alias: String, enabled: Boolean = false, unconfirmed: Boolean = false) =
        RoutineFixtures.routine(id).let { r ->
            r.copy(
                enabled = enabled,
                triggers = listOf(
                    RoutineTrigger(
                        TriggerKind.SPEECH, "phrase $id", TriggerEvent.FIRE,
                        data = JsonObject().apply { addProperty("alias", alias) },
                    ),
                ),
                actions = r.actions.map { it.copy(id = "a-$id", unconfirmed = unconfirmed) },
            )
        }

    @Test fun twoRoutinesThatAreOnDoNotShareAPhrase() {
        val store = RoutineStore(FakeRoutinePrefs())
        store.save(voice("1", "movie", enabled = true))
        store.save(voice("2", "Movie"))
        assertEquals(RoutineWrite.PHRASE_TAKEN, store.setEnabled("2", true))
        assertEquals(listOf(true, false), stored(store).map { it.enabled })
        // switching off, and on again while the other one is off
        assertEquals(RoutineWrite.OK, store.setEnabled("1", false))
        assertEquals(RoutineWrite.OK, store.setEnabled("2", true))
        assertEquals(RoutineWrite.PHRASE_TAKEN, store.setEnabled("1", true))
        // one that is on already is left alone
        assertEquals(RoutineWrite.OK, store.setEnabled("2", true))
    }

    @Test fun confirmingDoesNotShareAPhrase() {
        val store = RoutineStore(FakeRoutinePrefs())
        store.save(voice("1", "movie", enabled = true))
        store.save(voice("2", "movie", unconfirmed = true))
        val two = stored(store).last()
        assertEquals(RoutineWrite.PHRASE_TAKEN, store.confirmAndEnable("2", RoutineStore.baselineOf(two), { true }))
        assertEquals(listOf(RoutineWrite.PHRASE_TAKEN), store.confirmAndEnableAll(listOf(yes(two))))
        assertFalse(stored(store).last().enabled)
    }

    @Test fun ofTwoConfirmedTogetherWithOnePhraseOnlyTheFirstGoesOn() {
        val store = RoutineStore(FakeRoutinePrefs())
        store.save(voice("1", "movie", unconfirmed = true))
        store.save(voice("2", "movie", unconfirmed = true))
        store.save(voice("3", "night", unconfirmed = true))
        assertEquals(
            listOf(RoutineWrite.OK, RoutineWrite.PHRASE_TAKEN, RoutineWrite.OK),
            store.confirmAndEnableAll(stored(store).map { yes(it) }),
        )
        assertEquals(listOf(true, false, true), stored(store).map { it.enabled })
    }

    @Test fun aYesPrintsNothingOfTheRoutine() {
        assertEquals("RoutineYes(guarded=1)", RoutineYes("1", "tag-secret", setOf("a-1")).toString())
    }

    @Test fun confirmAllIsRefusedAsAWholeWhileATriggerListHoldsEntries() {
        val prefs = FakeRoutinePrefs()
        RoutineStore(prefs).save(waiting("1"))
        RoutineStore(prefs).save(waiting("2"))
        val store = RoutineStore(prefs, claimFree = true)
        val both = stored(store).map { yes(it) }
        prefs.map[TriggerKind.NFC.prefKey] = """[{"id":"t","name":"N","enabled":true,"switchIdx":4}]"""
        prefs.commits.clear()
        assertEquals(listOf(RoutineWrite.OLD_TRIGGER, RoutineWrite.OLD_TRIGGER), store.confirmAndEnableAll(both))
        assertTrue(prefs.commits.isEmpty())
        assertTrue(stored(store).none { it.enabled })
    }

    @Test fun confirmAllReportsAFailedCommit() {
        val prefs = FakeRoutinePrefs()
        val store = RoutineStore(prefs)
        store.save(waiting("1"))
        prefs.fail = true
        assertEquals(
            listOf(RoutineWrite.COMMIT_FAILED, RoutineWrite.INVALID),
            store.confirmAndEnableAll(listOf(yes(stored(store).single()), yes(waiting("2")))),
        )
    }
}
