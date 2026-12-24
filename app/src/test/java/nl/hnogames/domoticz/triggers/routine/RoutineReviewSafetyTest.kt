package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.ui.triggers.routine.GuardedYes
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerMigration
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.file
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.json
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.routine
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.servers
import nl.hnogames.domoticz.ui.triggers.routine.ReviewGroup
import nl.hnogames.domoticz.ui.triggers.routine.ReviewItem
import nl.hnogames.domoticz.ui.triggers.routine.ReviewRead
import nl.hnogames.domoticz.ui.triggers.routine.RoutineReviewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** What the review, a save and an import may never switch on or run a second time. */
class RoutineReviewSafetyTest {
    private val normalize = SpeechMatcher("on", "off", Locale.US)::normalize
    private val lamp = routine("r1").let { r -> r.copy(actions = r.actions.map { it.copy(exact = true, id = "a1") }) }

    private fun entry(tag: String, name: String, more: String = "") =
        """{"id":"$tag","name":"$name","switchIdx":5,"switchName":"Lamp","enabled":true$more}"""

    private fun list(vararg r: Routine) = RoutineJson.write(r.map { RoutineEntry.Ready(it) })

    private fun ready(raw: String?) = (RoutineJson.read(raw) as RoutineList.Ok).entries
        .filterIsInstance<RoutineEntry.Ready>().map { it.routine }

    private fun items(all: List<Routine>, read: ReviewRead = ReviewRead.ORDINARY): List<ReviewItem> =
        RoutineReviewModel.items(all, { _, _ -> read }, { false }, normalize = normalize)

    private fun input(lists: Map<TriggerKind, String>, routines: String? = null) = MigrationInput(
        lists, null, routines, null, activeServer = TriggerMigration.Server("s1", "Home"), normalize = normalize,
    )

    private fun importOld(vararg entries: String, routines: String? = null) =
        ready(
            (RoutineMigration.importOld(
                input(mapOf(TriggerKind.NFC to entries.joinToString(",", "[", "]")), routines), input(emptyMap()),
            ) as MigrationResult.Done).values[RoutineStore.KEY],
        )

    @Test
    fun selectAll_leavesOutDuplicatesAndTriggersThatWereOff() {
        val all = importOld(
            entry("tag-a", "First"), entry("tag-a", "Second"),
            entry("tag-b", "Off").replace("\"enabled\":true", "\"enabled\":false"),
        )
        val items = items(all)
        val byName = items.associateBy { it.routine.name }
        // the last entry of a tag is the one the old app ran, the other is the duplicate
        assertEquals(setOf("Second", "Off"), byName.keys)
        assertEquals(ReviewGroup.ORDINARY, byName.getValue("Second").group)
        assertEquals(ReviewGroup.WAS_OFF, byName.getValue("Off").group)
        assertEquals(setOf(byName.getValue("Second").routine.id), RoutineReviewModel.all(items).keys)
    }

    @Test
    fun replacedRoutinesAreNotOffered_andUnknownNotesAreOneByOne() {
        val waiting = RoutineMigration.unconfirmed(lamp)
        for (note in listOf(RoutineMigration.NOTE_REPLACED, "${RoutineMigration.NOTE_REPLACED_BY}:x")) {
            assertTrue(items(listOf(waiting.copy(note = note))).isEmpty())
        }
        for (note in listOf("something_new", RoutineMigration.NOTE_UNKNOWN, RoutineMigration.NOTE_DAMAGED_LIST)) {
            val items = items(listOf(waiting.copy(note = note)))
            assertEquals(note, ReviewGroup.SINGLE, items.single().group)
            assertTrue(RoutineReviewModel.all(items).isEmpty())
        }
    }

    @Test
    fun anImportOverARoutineThatIsOffHere_marksItAsOff() {
        for (mine in listOf(lamp.copy(enabled = false), lamp.copy(enabled = false, note = null))) {
            val after = ready(
                RoutineStore.importValues(mapOf(RoutineStore.KEY to list(lamp)), list(mine), null, currentServers = servers())
                    [RoutineStore.KEY],
            )
            assertEquals(ReviewGroup.WAS_OFF, items(after).single().group)
        }
        // off only because of the import: it stays as such at the next import
        val arrived = RoutineMigration.unconfirmed(lamp)
        val again = ready(
            RoutineStore.importValues(mapOf(RoutineStore.KEY to list(lamp)), list(arrived), null, currentServers = servers())
                [RoutineStore.KEY],
        )
        assertEquals(RoutineMigration.NOTE_IMPORTED, again.single().note)
    }

    @Test
    fun aSingleYesAllowsOnlyWhatWasReadAsGuarded() {
        val two = RoutineMigration.unconfirmed(
            routine("r1").copy(
                actions = listOf(
                    RoutineAction(5, "Lamp", false, RoutineCommand.ON, id = "a1"),
                    RoutineAction(6, "Door", false, RoutineCommand.ON, id = "a2", allowGuarded = true),
                ).map { it.copy(exact = true) },
            ),
        )
        val items = RoutineReviewModel.items(
            listOf(two), { _, a -> if (a.idx == 6) ReviewRead.GUARDED else ReviewRead.ORDINARY }, { false },
            normalize = normalize,
        )
        val item = RoutineReviewModel.single(items, "r1", RoutineStore.baselineOf(two))!!
        assertNull(RoutineReviewModel.single(items, "r1", "something else"))
        val prefs = FakeRoutinePrefs().apply { map[RoutineStore.KEY] = list(two) }
        val result = RoutineStore(prefs, claimFree = true)
            .confirmAndEnable("r1", item.baseline, { it in item.guardedActions }, normalize)
        assertEquals(RoutineWrite.OK, result)
        assertEquals(listOf(false, true), ready(prefs.map[RoutineStore.KEY]).single().actions.map { it.allowGuarded })
    }

    private fun waitingStore(claims: String? = null) = FakeRoutinePrefs().apply {
        map[TriggerKind.NFC.prefKey] = "[${entry("tag-a", "Old")}]"
        claims?.let { map[RoutineStore.CLAIMS_KEY] = it }
    }

    @Test
    fun nothingIsSavedOrSwitchedOnWhileAListHoldsEntries() {
        for (kind in TriggerKind.values()) {
            val prefs = FakeRoutinePrefs().apply { map[kind.prefKey] = "[{}]" }
            val store = RoutineStore(prefs, claimFree = true)
            val before = HashMap(prefs.map)
            // whatever it starts on
            assertEquals(kind.name, RoutineWrite.OLD_TRIGGER, store.save(routine("r1", "unrelated")))
            assertEquals(kind.name, RoutineSave.OldTrigger, store.saveEdited(routine("r1"), null))
            assertEquals(before, prefs.map)
        }
    }

    @Test
    fun anEditIsRefusedToo_butSwitchingOffAndDeletingWork() {
        val prefs = FakeRoutinePrefs()
        val store = RoutineStore(prefs, claimFree = true)
        store.save(routine("r1"))
        val stored = ready(prefs.map[RoutineStore.KEY]).single()
        prefs.map.putAll(waitingStore().map)
        assertEquals(RoutineSave.OldTrigger, store.saveEdited(stored.copy(name = "New"), RoutineStore.baselineOf(stored)))
        assertEquals(RoutineWrite.OK, store.setEnabled("r1", false))
        assertEquals(RoutineWrite.OLD_TRIGGER, store.setEnabled("r1", true))
        assertEquals(
            RoutineWrite.OLD_TRIGGER,
            store.confirmAndEnable("r1", RoutineStore.baselineOf(ready(prefs.map[RoutineStore.KEY]).single()), { false }, normalize),
        )
        assertFalse(ready(prefs.map[RoutineStore.KEY]).single().enabled)
        assertEquals(RoutineWrite.OK, store.delete((store.list() as RoutineList.Ok).entries.single()))
    }

    @Test
    fun undoBringsARoutineBackSwitchedOffWhileAListHoldsEntries() {
        val prefs = FakeRoutinePrefs()
        val store = RoutineStore(prefs, claimFree = true)
        store.save(routine("r1"))
        val removed = store.deleteForUndo((store.list() as RoutineList.Ok).entries.single()).second!!
        prefs.map.putAll(waitingStore().map)
        assertEquals(RoutineWrite.RESTORED_OFF, store.restore(removed))
        assertFalse(ready(prefs.map[RoutineStore.KEY]).single().enabled)
        assertEquals(RoutineWrite.RESTORED_OFF, store.restore(removed))
        assertEquals(1, ready(prefs.map[RoutineStore.KEY]).size)
    }

    @Test
    fun emptyListsAndTheSwitchOffBlockNothing() {
        val empty = FakeRoutinePrefs().apply { map[TriggerKind.NFC.prefKey] = "[]" }
        assertEquals(RoutineWrite.OK, RoutineStore(empty, claimFree = true).save(routine("r1")))
        assertEquals(RoutineWrite.OK, RoutineStore(waitingStore()).save(routine("r1")))
    }

    @Test
    fun routineCodesOfANewerVersion_sendNothingOnLeavingAndSaySo() {
        val leaving = WifiLeaving(5, false, null, "s1", "Home")
        val prefs = FakeRoutinePrefs().apply {
            map.putAll(WifiMemories.write(Remembered(WifiMemory("home", true, "Home", listOf(leaving)))).first)
            map[RoutineStore.CODES_KEY] = """{"version":99,"routines":{}}"""
        }
        val update = RoutineStore(prefs, claimFree = true).changeWifi("work", "s1", "Home")
        assertTrue((update as WifiUpdate.Changed).change.off.isEmpty())
        assertEquals(
            RepairProblem.LEAVING_NOT_SENT, RoutineRepairs.read(prefs.map[RoutineRepairs.KEY]).single().problem,
        )
    }

    @Test
    fun wifiCodesOfANewerVersionStay_andNothingIsSentWithoutThem() {
        val leaving = WifiLeaving(5, false, null, "s1", "Home")
        val newer = """{"version":99,"routines":{}}"""
        val prefs = FakeRoutinePrefs().apply {
            map.putAll(WifiMemories.write(Remembered(WifiMemory("home", true, "Home", listOf(leaving)))).first)
            map[WifiMemories.CODES_KEY] = newer
        }
        val update = RoutineStore(prefs, claimFree = true).changeWifi("work", "s1", "Home")
        assertTrue((update as WifiUpdate.Changed).change.off.isEmpty())
        assertEquals(newer, prefs.map[WifiMemories.CODES_KEY])
        assertEquals(
            RepairProblem.LEAVING_NOT_SENT, RoutineRepairs.read(prefs.map[RoutineRepairs.KEY]).single().problem,
        )
    }

    private fun plan(file: Map<String, Any?>, device: Map<String, Any?> = emptyMap()) =
        RoutineImport.plan(file, device, true) { normalize }

    private fun refusal(file: Map<String, Any?>, device: Map<String, Any?> = emptyMap()) =
        (plan(file, device) as? ImportPlan.Refused)?.reason

    @Test
    fun aRoutinesOnlyImportThatCannotBeTakenWhole_writesNothing() {
        val other = mapOf("remote_servers" to servers())
        fun with(key: String, value: Any) = other + (key to value)
        assertEquals(ImportRefusal.NEWER, refusal(with(RoutineStore.KEY, """{"version":99,"routines":[]}""")))
        assertEquals(ImportRefusal.UNREADABLE, refusal(with(RoutineStore.KEY, "broken{")))
        assertEquals(ImportRefusal.NEWER, refusal(with(RoutineStore.CODES_KEY, """{"version":99}""")))
        assertEquals(ImportRefusal.UNREADABLE, refusal(with(RoutineStore.CODES_KEY, "broken{")))
        val good = with(RoutineStore.KEY, list(lamp))
        assertEquals(ImportRefusal.DEVICE_UNREADABLE, refusal(good, mapOf(RoutineStore.KEY to "broken{")))
        assertEquals(ImportRefusal.DEVICE_UNREADABLE, refusal(other, mapOf(RoutineStore.KEY to "broken{")))
        assertEquals(ImportRefusal.NEWER, refusal(good, mapOf(RoutineStore.CODES_KEY to """{"version":99}""")))
        assertTrue(plan(good) is ImportPlan.Write)
    }

    @Test
    fun anOldEntryThatWasOff_nextToAnUnreadableRoutine_saysItCouldNotBeCompared() {
        // a stored routine without anything that tells what it starts on
        val device = input(emptyMap(), routines = RoutineFixtures.file("""{"id":"odd","name":"Odd"}"""))
        val off = entry("tag-a", "Old").replace("\"enabled\":true", "\"enabled\":false")
        val result = RoutineMigration.importOld(input(mapOf(TriggerKind.NFC to "[$off]")), device) as MigrationResult.Done
        val added = ready(result.values[RoutineStore.KEY]).single { it.name == "Old" }
        assertFalse(added.enabled)
        assertEquals(RoutineMigration.NOTE_OFF_UNKNOWN, added.note)
        assertEquals(ReviewGroup.WAS_OFF, items(listOf(added)).single().group)
        assertEquals(RoutineMigration.NOTE_OFF_UNKNOWN, RoutineReason.of(added, emptyList())?.code)
        // switching it on answers the note
        assertNull(RoutineNotes.after(added.copy(enabled = true), added, emptyList()))
    }

    @Test
    fun anOldEntryThatWasOff_stillWarnsWhenItsStarterIsInUse() {
        val device = input(emptyMap(), routines = list(routine("mine", "tag-a")))
        val off = entry("tag-a", "Old").replace("\"enabled\":true", "\"enabled\":false")
        val result = RoutineMigration.importOld(input(mapOf(TriggerKind.NFC to "[$off]")), device) as MigrationResult.Done
        val added = ready(result.values[RoutineStore.KEY]).single { it.name == "Old" }
        assertFalse(added.enabled)
        assertEquals(RoutineMigration.NOTE_OFF_IN_USE, added.note)
        assertEquals(ReviewGroup.WAS_OFF, items(listOf(added)).single().group)
        // switching it on does not answer the note while the other one still has the tag
        val others = listOf(routine("mine", "tag-a"))
        assertEquals(added.note, RoutineNotes.after(added.copy(enabled = true), added, others))
        val moved = added.copy(triggers = added.triggers.map { it.copy(source = "tag-b") })
        assertNull(RoutineNotes.after(moved, added, others))
    }

    @Test
    fun aDuplicateIdCopyIsNotOfferedWhateverNoteItHad() {
        val off = lamp.copy(name = "Copy", enabled = false, note = RoutineMigration.NOTE_WAS_OFF)
        val copy = RoutineStore.distinctIds((RoutineJson.read(file(json(lamp), json(off))) as RoutineList.Ok).entries)
            .filterIsInstance<RoutineEntry.Ready>().map { it.routine }.single { it.name == "Copy" }
        assertEquals(RoutineMigration.NOTE_DUPLICATE, copy.note)
        assertTrue(items(listOf(copy)).isEmpty())
    }

    @Test
    fun deviceCodesThatCannotBeReadAreReportedAndKept() {
        for (theirs in listOf(null, RoutineCodes.write(mapOf("r1" to mapOf("a1" to RoutineCode(5, false, "s1", "Home", "1")))))) {
            val file = listOfNotNull(
                RoutineStore.KEY to list(lamp), theirs?.let { RoutineStore.CODES_KEY to it }, "remote_servers" to servers(),
            ).toMap()
            val values = (plan(file, mapOf(RoutineStore.CODES_KEY to "broken{", "remote_servers" to servers())) as ImportPlan.Write).values
            val repair = RoutineRepairs.read(values[RoutineRepairs.KEY] as String?).single()
            assertEquals(RepairProblem.CODES_UNREADABLE, repair.problem)
            assertEquals("broken{", values[RoutineStore.backupKey(RoutineStore.CODES_KEY)])
        }
    }

    @Test
    fun aYesWithoutADeviceReadAsGuardedAllowsNoMore() {
        val on = RoutineMigration.unconfirmed(lamp)
        val yes = GuardedYes.decode(GuardedYes("r1", emptySet(), RoutineStore.baselineOf(on)).encode())!!
        val prefs = FakeRoutinePrefs().apply { map[RoutineStore.KEY] = list(on) }
        val result = RoutineStore(prefs, claimFree = true)
            .confirmAndEnable(yes.id, yes.shown, { it.id != null && it.id in yes.guarded }, normalize)
        assertEquals(RoutineWrite.OK, result)
        assertFalse(ready(prefs.map[RoutineStore.KEY]).single().actions.single().allowGuarded)
        assertEquals(setOf("a1", "a2"), GuardedYes.decode(GuardedYes("r1", setOf("a1", "a2"), "x\ny").encode())!!.guarded)
    }

    @Test
    fun duplicateIdsOfAListFileGetTheirOwn() {
        val two = file(json(lamp), json(lamp.copy(name = "Copy")))
        val all = importOld(entry("tag-z", "Old"), routines = two)
        assertEquals(all.size, all.map { it.id }.toSet().size)
        val copy = all.single { it.name == "Copy" }
        assertFalse(copy.enabled)
        assertEquals(RoutineMigration.NOTE_DUPLICATE, copy.note)
        // the same at every import, so the next one adds no further copy
        assertEquals(copy.id, importOld(entry("tag-z", "Old"), routines = two).single { it.name == "Copy" }.id)
    }

    @Test
    fun aRefusalTellsWhatItWaitsFor() {
        fun help(wait: UpgradeWait?) = RefusalHelp.of(ImportRefusal.NOT_CONVERTED, wait?.let { UpgradeResult.Waiting(it) })
        assertEquals(
            RefusalHelp(R.string.routine_import_refused_no_server, ImportWayOut.SERVERS), help(UpgradeWait.NO_SERVER),
        )
        assertEquals(ImportWayOut.SERVERS, help(UpgradeWait.SERVERS_UNREADABLE).way)
        assertEquals(ImportWayOut.TRIGGERS, help(UpgradeWait.ROUTINES_UNREADABLE).way)
        assertEquals(ImportWayOut.NONE, help(UpgradeWait.NEWER).way)
        assertEquals(ImportWayOut.TRIGGERS, help(null).way)
        assertEquals(ImportWayOut.TRIGGERS, RefusalHelp.of(ImportRefusal.DEVICE_UNREADABLE, null).way)
    }
}
