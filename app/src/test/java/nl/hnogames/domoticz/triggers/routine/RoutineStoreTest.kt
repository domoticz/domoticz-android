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
        prefs.map[claimsKey] = """{"version":1,"claims":[{"kind":"NFC","source":"tag-a"}]}"""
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
    fun aBlockedRoutineWithoutTriggers_keepsItsClaim() {
        assertEquals(RoutineWrite.OK, store.save(routine("r1", "tag-a")))
        val claims = prefs.map.getValue(RoutineStore.CLAIMS_KEY)
        prefs.map[RoutineStore.KEY] = file("""{"schema":1,"id":"r1","when":[]}""")
        prefs.map[RoutineStore.CLAIMS_KEY] = claims
        assertEquals(RoutineWrite.OK, store.save(routine("r2", "tag-b")))
        assertEquals(ClaimState.CLAIMED, claimed("tag-a"))
    }

    @Test
    fun damagedClaims_countEverySourceOfAReadableRoutine() {
        store.save(routine("r1", "tag-a"))
        prefs.map[claimsKey] = "{broken"
        assertEquals(ClaimState.CLAIMED, claimed("tag-a"))
        assertEquals(ClaimState.UNKNOWN, claimed("tag-b"))
        store.save(routine("r2", "tag-b"))
        assertEquals("{broken", prefs.map[RoutineStore.backupKey(claimsKey)])
        assertEquals(ClaimState.CLAIMED, claimed("tag-a"))
        assertEquals(ClaimState.UNKNOWN, claimed("tag-c"))
    }

    @Test
    fun damagedRoutines_keepTheClaims_andAreBackedUpBeforeOverwrite() {
        store.save(routine("r1", "tag-a"))
        prefs.map[key] = "{broken"
        assertEquals(ClaimState.CLAIMED, claimed("tag-a"))
        assertEquals(ClaimState.FREE, claimed("tag-b"))
        assertEquals(RoutineWrite.OK, store.discardUnreadable())
        store.save(routine("r2", "tag-b"))
        assertEquals("{broken", prefs.map[RoutineStore.backupKey(key)])
        assertEquals(ClaimState.CLAIMED, claimed("tag-a"))
        assertEquals(ClaimState.CLAIMED, claimed("tag-b"))
        store.save(routine("r2", "tag-b"))
        assertEquals("also after a second write", ClaimState.CLAIMED, claimed("tag-a"))
        assertEquals(listOf(RoutineSource("NFC", "tag-a")), store.keptClaims())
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
    fun aSchema2Routine_survivesChangesToOthers_andKeepsItsSourceClaimed() {
        val two = json(routine("new", "tag-a").copy(note = "kept"))
        prefs.map[key] = file(two).replaceFirst("\"version\":1", "\"version\":2")
        assertEquals(RoutineWrite.OK, store.save(routine("r2", "tag-b")))
        val written = prefs.map.getValue(key)
        assertTrue(written.contains(two.toString()))
        assertEquals(2, com.google.gson.JsonParser.parseString(written).asJsonObject.get("version").asInt)
        assertEquals(ClaimState.CLAIMED, store.isClaimed(TriggerKind.NFC, "tag-a"))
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
        prefs.map.putAll(import(mapOf(key to file(json(routine("r2", "tag-b"))), "nfc_tags" to "[]")))
        assertEquals(ClaimState.CLAIMED, claimed("tag-b"))
        assertEquals(ClaimState.FREE, claimed("tag-a"))
    }

    @Test
    fun import_overUnreadableValues_backsThemUp() {
        prefs.map[key] = "{a"
        prefs.map[claimsKey] = "{b"
        val values = import(mapOf(key to file(json())))
        assertEquals("{a", values[RoutineStore.backupKey(key)])
        assertEquals("{b", values[RoutineStore.backupKey(claimsKey)])
    }

    private fun damageBoth() {
        prefs.map[key] = "{broken"
        prefs.map[claimsKey] = "{broken"
    }

    @Test
    fun saveAfterBothDamaged_keepsUnnamedSourcesUnknown() {
        damageBoth()
        assertEquals(RoutineWrite.OK, store.discardUnreadable())
        assertEquals(RoutineWrite.OK, store.save(routine("r1", "tag-b")))
        assertEquals(ClaimState.CLAIMED, claimed("tag-b"))
        assertEquals(ClaimState.UNKNOWN, claimed("tag-a"))
        store.save(routine("r2", "tag-c"))
        store.delete(entry("r1"))
        store.delete(entry("r2"))
        assertEquals(ClaimState.UNKNOWN, claimed("tag-a"))
    }

    @Test
    fun damagedClaimsAndAnIncompleteRoutine_areUnknown_alsoAfterASaveAndADelete() {
        val newer = json(routine("new", "tag-c")).apply { addProperty("schema", 2) }
        prefs.map[key] = file(json(routine("r1", "tag-b")), newer)
        for (claims in listOf("{broken", null)) {
            if (claims == null) prefs.map.remove(claimsKey) else prefs.map[claimsKey] = claims
            assertEquals(ClaimState.UNKNOWN, claimed("tag-a"))
        }
        store.save(routine("r2", "tag-d"))
        assertEquals(ClaimState.UNKNOWN, claimed("tag-a"))
        store.delete(entries().first { it is RoutineEntry.Blocked })
        assertEquals(ClaimState.UNKNOWN, claimed("tag-a"))
    }

    @Test
    fun theMarker_survivesExportAndImport_andOnlyTheUserClearsIt() {
        damageBoth()
        store.discardUnreadable()
        store.save(routine("r1", "tag-b"))
        val exported = HashMap(prefs.map).apply { keys.retainAll(both); put("nfc_tags", "[]") }

        prefs.map.clear()
        prefs.map.putAll(import(exported))
        assertEquals(ClaimState.UNKNOWN, claimed("tag-a"))

        store.save(routine("r2", "tag-c"))
        prefs.map.putAll(import(mapOf(key to file(), claimsKey to """{"version":1,"claims":[]}""", "nfc_tags" to "[]")))
        assertEquals("a clean import does not clear it", ClaimState.UNKNOWN, claimed("tag-a"))

        assertEquals(RoutineWrite.OK, store.resolveUnknown())
        assertEquals(ClaimState.FREE, claimed("tag-a"))
    }

    @Test
    fun resolveUnknown_keepsNamedSources_andTheStoredRoutines() {
        val newer = json(routine("new", "tag-c")).apply { addProperty("schema", 2) }
        prefs.map[key] = file(newer)
        prefs.map[claimsKey] = "{broken"
        val routines = prefs.map[key]
        assertEquals(RoutineWrite.OK, store.resolveUnknown())
        assertEquals(ClaimState.FREE, claimed("tag-a"))
        assertEquals(ClaimState.CLAIMED, claimed("tag-c"))
        assertEquals(routines, prefs.map[key])
        assertEquals("{broken", prefs.map[RoutineStore.backupKey(claimsKey)])
    }

    private fun wifi(source: String) = store.isClaimed(TriggerKind.WIFI, source)

    private fun convertedWifi() = routine("w").copy(
        triggers = listOf(RoutineTrigger(TriggerKind.WIFI, "home", TriggerEvent.CONNECT))
    )

    @Test
    fun import_keepsClaimsOfKindsWhoseTriggersAreNotImported() {
        store.save(convertedWifi())
        for (imported in listOf(
            mapOf(key to file()),
            mapOf(key to file(json(routine("r1", "tag-a"))), "wifi" to 5),
        )) {
            prefs.map.putAll(import(imported))
            assertEquals(ClaimState.CLAIMED, wifi("home"))
        }

        store.save(routine("r2", "tag-b"))
        store.delete(entry("r2"))
        assertEquals("a later save keeps it", ClaimState.CLAIMED, wifi("home"))

        assertEquals(listOf(RoutineSource("WIFI", "home")), store.keptClaims())
        assertEquals(RoutineWrite.OK, store.release(TriggerKind.WIFI, "home"))
        assertEquals(ClaimState.FREE, wifi("home"))
    }

    @Test
    fun aKeptClaimThatARoutineTakesOver_isReleasedWithThatRoutine() {
        store.save(convertedWifi())
        prefs.map.putAll(import(mapOf(key to file())))
        store.save(convertedWifi())
        assertEquals(RoutineWrite.INVALID, store.release(TriggerKind.WIFI, "home"))
        store.delete(entry("w"))
        assertEquals(ClaimState.FREE, wifi("home"))
    }

    @Test
    fun import_ofTheTriggerList_replacesItsClaims() {
        store.save(convertedWifi())
        prefs.map.putAll(import(mapOf(key to file(), "wifi" to "[]")))
        assertEquals(ClaimState.FREE, wifi("home"))
    }

    @Test
    fun aTriggerListOfAnotherType_isNotImported() {
        assertTrue(RoutineStore.isWrongTypeTriggerList("wifi", 5))
        assertFalse(RoutineStore.isWrongTypeTriggerList("wifi", "[]"))
        assertFalse(RoutineStore.isWrongTypeTriggerList("other", 5))
    }

    @Test
    fun import_ofUnreadableRoutines_keepsTheCurrentOnes_andOnlyAddsClaims() {
        store.save(routine("r1", "tag-a"))
        val routines = prefs.map[key]
        val theirs = """{"version":1,"claims":[{"kind":"NFC","source":"tag-z"}]}"""
        for (broken in listOf("{broken", """{"version":3,"routines":[]}""")) {
            val values = import(mapOf(key to broken, claimsKey to theirs, "nfc_tags" to "[]"))
            assertFalse(values.containsKey(key))
            prefs.map.putAll(values)
        }
        assertEquals(routines, prefs.map[key])
        assertEquals(ClaimState.CLAIMED, claimed("tag-a"))
        assertEquals(ClaimState.CLAIMED, claimed("tag-z"))
        assertEquals(ClaimState.FREE, claimed("tag-b"))
        prefs.map.putAll(import(mapOf(key to "{broken")))
        assertEquals("their claims are not known", ClaimState.UNKNOWN, claimed("tag-b"))
    }

    @Test
    fun claimsAddedByARejectedImport_survive_whenABlockedRoutineIsDeletedLater() {
        prefs.map[key] = file(json(routine("new", "tag-c")).apply { addProperty("schema", 2) })
        val theirs = """{"version":1,"claims":[{"kind":"NFC","source":"tag-z"}]}"""
        prefs.map.putAll(import(mapOf(key to "{broken", claimsKey to theirs, "nfc_tags" to "[]")))
        store.delete(entries().single())
        assertEquals(ClaimState.CLAIMED, claimed("tag-z"))
    }

    @Test
    fun import_ofClaimsWithoutRoutines_addsThemAndTheMarker() {
        val theirs = """{"version":1,"claims":[{"kind":"NFC","source":"tag-z"}],"incomplete":true}"""
        val values = import(mapOf(claimsKey to theirs))
        assertFalse(values.containsKey(key))
        prefs.map.putAll(values)
        assertEquals(ClaimState.UNKNOWN, claimed("tag-a"))
        store.save(routine("r1", "tag-b"))
        assertEquals(ClaimState.CLAIMED, claimed("tag-z"))
    }

    @Test
    fun import_ofUnreadableClaimsWithoutRoutines_setsTheMarker() {
        store.save(routine("r1", "tag-a"))
        val values = import(mapOf(claimsKey to "{broken"))
        assertFalse(values.containsKey(key))
        prefs.map.putAll(values)
        assertEquals(ClaimState.CLAIMED, claimed("tag-a"))
        assertEquals(ClaimState.UNKNOWN, claimed("tag-b"))
    }

    /** Every order of four steps that neither deletes, releases, resolves nor replaces a routine's sources. */
    @Test
    fun aClaimedSource_neverBecomesFree_withoutAnExplicitRelease() {
        val broken = "{broken"
        val sources = listOf(
            TriggerKind.NFC to "tag-a", TriggerKind.NFC to "tag-b", TriggerKind.NFC to "tag-c",
            TriggerKind.NFC to "tag-z", TriggerKind.WIFI to "home",
        )
        fun FakeRoutinePrefs.load(imported: Map<String, *>) {
            map.putAll(RoutineStore.importValues(imported, map[key], map[claimsKey]))
        }
        // one key is only removed while the other is there: with no keys at all everything is free by design
        fun FakeRoutinePrefs.lose(lost: String, other: String) {
            if (other in map) map.remove(lost)
        }
        val steps: List<Pair<String, FakeRoutinePrefs.() -> Unit>> = listOf(
            "save r2" to { RoutineStore(this).save(routine("r2", "tag-b")); Unit },
            "save r3" to { RoutineStore(this).save(routine("r3", "tag-c")); Unit },
            "import no routines" to { load(mapOf(key to file())) },
            "import broken routines" to { load(mapOf(key to broken)) },
            "import claims only" to {
                load(mapOf(claimsKey to """{"version":1,"claims":[{"kind":"NFC","source":"tag-z"}]}"""))
            },
            "import broken claims" to { load(mapOf(claimsKey to broken)) },
            "damage routines" to { map[key] = broken },
            "damage claims" to { map[claimsKey] = broken },
            "lose routines" to { lose(key, claimsKey) },
            "lose claims" to { lose(claimsKey, key) },
        )
        // r1 names tag-a, and the WIFI claim is a kept one
        store.save(convertedWifi())
        prefs.map.putAll(import(mapOf(key to file())))
        store.save(routine("r1", "tag-a"))

        var runs: List<List<Pair<String, FakeRoutinePrefs.() -> Unit>>> = listOf(emptyList())
        repeat(4) { runs = runs.flatMap { run -> steps.map { run + it } } }
        for (start in listOf(prefs.map, emptyMap<String, String>())) {
            for (run in runs) {
                val device = FakeRoutinePrefs().apply { map.putAll(start) }
                val held = HashSet<Pair<TriggerKind, String>>()
                fun check(done: Int) {
                    for (source in sources) {
                        val state = RoutineStore(device).isClaimed(source.first, source.second)
                        if (state != ClaimState.FREE) held += source
                        else assertFalse("$source free after ${run.take(done).map { it.first }}", source in held)
                    }
                }
                check(0)
                run.forEachIndexed { i, step ->
                    step.second(device)
                    check(i + 1)
                }
            }
        }
    }

    @Test
    fun newerClaims_areNeverOverwritten() {
        store.save(routine("r1", "tag-a"))
        val newer = """{"version":2,"claims":[]}"""
        prefs.map[claimsKey] = newer
        prefs.commits.clear()
        assertEquals(ClaimState.CLAIMED, claimed("tag-a"))
        assertEquals(ClaimState.UNKNOWN, claimed("tag-b"))
        assertEquals(RoutineWrite.NEWER_VERSION, store.save(routine("r2", "tag-b")))
        assertEquals(RoutineWrite.NEWER_VERSION, store.delete(entry("r1")))
        assertEquals(RoutineWrite.NEWER_VERSION, store.resolveUnknown())
        assertTrue(import(mapOf(key to file())).isEmpty())
        assertTrue(prefs.commits.isEmpty())
    }

    @Test
    fun deleteThenRestore_putsBothValuesBackExactly() {
        store.save(routine("r1", "tag-a"))
        store.save(routine("r2", "tag-b"))
        val routines = prefs.map[key]
        val claims = prefs.map[claimsKey]
        val (result, removed) = store.deleteForUndo(entry("r1"))
        assertEquals(RoutineWrite.OK, result)
        assertEquals(ClaimState.FREE, claimed("tag-a"))
        assertEquals(RoutineWrite.OK, store.restore(removed!!))
        assertEquals(routines, prefs.map[key])
        assertEquals(claims, prefs.map[claimsKey])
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
        assertEquals(ClaimState.CLAIMED, claimed("tag-a"))
    }

    @Test
    fun deleteOfAMissingEntry_givesNothingToRestore() {
        assertEquals(null, store.deleteForUndo(RoutineEntry.Ready(routine())).second)
        assertTrue(prefs.commits.isEmpty())
    }

    @Test
    fun heldAfterDelete_onlyWhenSomethingElseKeepsTheSource() {
        store.save(routine("r1", "tag-a"))
        assertFalse(store.heldAfterDelete(entry("r1")))
        store.save(routine("r2", "tag-a"))
        assertTrue(store.heldAfterDelete(entry("r1")))
    }

    @Test
    fun unknown_resolveFreesUnnamedSources() {
        prefs.map[key] = file(json(routine("r1", "tag-a")))
        assertTrue("routines without claims", store.cannotTell())
        assertEquals(ClaimState.UNKNOWN, claimed("tag-x"))
        assertEquals(RoutineWrite.OK, store.resolveUnknown())
        assertFalse(store.cannotTell())
        assertEquals(ClaimState.FREE, claimed("tag-x"))
        assertEquals(ClaimState.CLAIMED, claimed("tag-a"))
    }

    @Test
    fun discardUnreadable_keepsABackupAndReleasableClaims() {
        store.save(routine("r1", "tag-a"))
        prefs.map[key] = "broken{"
        assertEquals(ClaimState.CLAIMED, claimed("tag-a"))
        assertEquals(RoutineWrite.OK, store.discardUnreadable())
        assertEquals("broken{", prefs.map[RoutineStore.backupKey(key)])
        assertEquals(listOf(RoutineSource("NFC", "tag-a")), store.keptClaims())
        assertEquals(RoutineWrite.OK, store.release(TriggerKind.NFC, "tag-a"))
        assertEquals(ClaimState.FREE, claimed("tag-a"))
        assertEquals(RoutineWrite.INVALID, store.discardUnreadable())
    }

    @Test
    fun anUnreadableList_isLeftByteIdentical_bySaveDeleteAndRestore() {
        store.save(routine("r1", "tag-a"))
        store.save(routine("r2", "tag-b"))
        val removed = store.deleteForUndo(entry("r2")).second!!
        // the claims are fine, so the sources look free
        prefs.map[key] = "broken{"
        val before = HashMap(prefs.map)
        prefs.commits.clear()
        assertEquals(ClaimState.FREE, claimed("tag-c"))
        assertEquals(RoutineWrite.BLOCKED, store.save(routine("r3", "tag-c")))
        assertEquals(RoutineWrite.BLOCKED, store.restore(removed))
        assertEquals(RoutineWrite.BLOCKED, store.delete(RoutineEntry.Ready(routine("r1"))))
        assertTrue(prefs.commits.isEmpty())
        assertEquals(before, prefs.map)
    }

    @Test
    fun usedSources_coversRoutinesAndClaims() {
        store.save(routine("r1", "tag-a"))
        prefs.map[key] = "broken{"
        assertEquals(setOf("tag-a"), store.usedSources(TriggerKind.NFC))
        assertTrue(store.usedSources(TriggerKind.QR).isEmpty())
    }

    @Test
    fun claimedBy_isTrueOnlyForASureClaim() {
        store.save(routine("r1", "tag-a"))
        val claimedBy = RoutineStore.claimedBy { store }
        assertTrue(claimedBy(TriggerKind.NFC, "tag-a"))
        assertFalse(claimedBy(TriggerKind.NFC, "tag-b"))
        prefs.map[key] = "{broken"
        prefs.map[claimsKey] = "{broken"
        assertEquals(ClaimState.UNKNOWN, claimed("tag-a"))
        assertFalse(claimedBy(TriggerKind.NFC, "tag-a"))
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
            val saved = store.saveEdited(routine.copy(name = "Mine"), baseline, true, true)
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
            val values = RoutineStore.importValues(mapOf("routines" to json(file)), current?.let(::json), null)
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

    @Test fun aClaimFreeImportNeverWritesClaims() {
        val mine = RoutineFixtures.file(RoutineFixtures.json(RoutineFixtures.routine("r1", "tag-a")))
        val file = mapOf(
            "routines" to RoutineFixtures.file(RoutineFixtures.json(RoutineFixtures.routine("r2", "tag-b"))),
            "routine_claims" to "broken{",
        )
        val claims = """{"version":99}"""
        val values = RoutineStore.importValues(file, mine, claims, claimFree = true)
        assertTrue("routines" in values)
        assertFalse(values.keys.any { it.startsWith(RoutineStore.CLAIMS_KEY) })
        // claims only: nothing to write at all
        assertTrue(
            RoutineStore.importValues(mapOf("routine_claims" to "broken{"), mine, claims, claimFree = true).isEmpty(),
        )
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
        assertEquals(RoutineSave.SourceUsed, store.saveEdited(second, null, true, true))
        assertTrue(store.saveEdited(voice("b", "lights out", "night"), null, true, true) is RoutineSave.Saved)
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

    @Test fun claimFreeNeverWritesClaims() {
        val prefs = FakeRoutinePrefs().apply { map[RoutineStore.CLAIMS_KEY] = "broken{" }
        val store = RoutineStore(prefs, claimFree = true)
        assertEquals(RoutineWrite.OK, store.save(RoutineFixtures.routine()))
        val entry = (store.list() as RoutineList.Ok).entries.single()
        assertFalse(store.cannotTell())
        assertFalse(store.heldAfterDelete(entry))
        assertTrue(store.keptClaims().isEmpty())
        assertEquals(RoutineWrite.OK, store.resolveUnknown())
        assertEquals(RoutineWrite.INVALID, store.release(TriggerKind.NFC, "tag-a"))
        assertEquals(RoutineWrite.OK, store.delete(entry))
        assertEquals("broken{", prefs.map[RoutineStore.CLAIMS_KEY])
        assertEquals(setOf(RoutineStore.KEY), prefs.commits.flatten().toSet())
    }

    @Test fun claimFreeAllowsSharedStarter() {
        val store = RoutineStore(FakeRoutinePrefs(), claimFree = true)
        assertEquals(RoutineWrite.OK, store.save(RoutineFixtures.routine("a")))
        assertTrue(store.saveEdited(RoutineFixtures.routine("b"), null) is RoutineSave.Saved)
        val b = (store.list() as RoutineList.Ok).entries[1]
        assertFalse(store.heldAfterDelete(b))
        assertTrue(store.heldAfterSave(RoutineFixtures.routine("b", "other")).isEmpty())
    }

    private fun spoken(id: String) = RoutineFixtures.routine(id)
        .copy(triggers = listOf(RoutineTrigger(TriggerKind.SPEECH, "movie time", TriggerEvent.FIRE)))

    @Test fun claimFreeStillRefusesTakenPhrase() {
        val store = RoutineStore(FakeRoutinePrefs(), claimFree = true)
        assertEquals(RoutineWrite.OK, store.save(spoken("a")))
        assertEquals(RoutineSave.SourceUsed, store.saveEdited(spoken("b"), null))
    }

    @Test fun restoreWithSharedStarter() {
        val store = RoutineStore(FakeRoutinePrefs(), claimFree = true)
        store.save(RoutineFixtures.routine("a"))
        val removed = store.deleteForUndo((store.list() as RoutineList.Ok).entries.single()).second!!
        store.save(RoutineFixtures.routine("b"))
        assertEquals(RoutineWrite.OK, store.restore(removed))
        assertEquals(2, (store.list() as RoutineList.Ok).entries.size)
    }

    @Test fun claimFreeRestoreRefusesAPhraseTakenSince() {
        val store = RoutineStore(FakeRoutinePrefs(), claimFree = true)
        store.save(spoken("a"))
        val removed = store.deleteForUndo((store.list() as RoutineList.Ok).entries.single()).second!!
        store.save(spoken("b"))
        assertEquals(RoutineWrite.BLOCKED, store.restore(removed))
    }
}
