package nl.hnogames.domoticz.triggers.routine

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.file
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.json
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.routine
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.server
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.servers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What an import may switch on: nothing that the device has not switched on and confirmed itself. */
class RoutineImportSafetyTest {
    private val plain = routine("r1").let { r -> r.copy(actions = r.actions.map { it.copy(id = "a1") }) }
    private val allowed = plain.copy(actions = plain.actions.map { it.copy(allowGuarded = true) })
    private val exact = plain.copy(
        actions = plain.actions.map { it.copy(command = RoutineCommand.FOLLOW_TRIGGER, exact = true) },
    )

    private fun list(vararg r: Routine) = RoutineJson.write(r.map { RoutineEntry.Ready(it) })

    private fun codes(vararg ids: String) = RoutineCodes.write(
        ids.associateWith { mapOf("a1" to RoutineCode(5, false, "s1", "Home", "1234")) },
    )

    private fun entries(raw: String?) = (RoutineJson.read(raw) as RoutineList.Ok).entries

    private fun imported(file: String, current: String?, fileCodes: String? = null, currentCodes: String? = null) =
        RoutineStore.importValues(
            listOfNotNull("routines" to file, fileCodes?.let { "routine_codes" to it }).toMap(), current, null, currentCodes,
            servers(),
        )

    /** The preferences after an import of [file] over [current] with the codes [currentCodes]. */
    private fun after(
        file: Map<String, String>, current: String, currentCodes: String = codes("r1"),
        currentServers: String? = servers(), currentActive: String? = null, lost: MutableList<LostCodes> = mutableListOf(),
    ): FakeRoutinePrefs {
        val prefs = FakeRoutinePrefs()
        prefs.map[RoutineStore.KEY] = current
        prefs.map[RoutineStore.CODES_KEY] = currentCodes
        currentServers?.let { prefs.map["remote_servers"] = it }
        prefs.map.putAll(file)
        prefs.map.putAll(
            RoutineStore.importValues(file, current, null, currentCodes, currentServers, currentActive) { lost.add(it) },
        )
        return prefs
    }

    private fun stored(prefs: FakeRoutinePrefs) = entries(prefs.map[RoutineStore.KEY])

    private fun only(prefs: FakeRoutinePrefs) = (stored(prefs).single() as RoutineEntry.Ready).routine

    private fun code(prefs: FakeRoutinePrefs, r: Routine = only(prefs)) =
        (RoutineStore(prefs).code(r, r.actions.single(), "s1", "Home") as? CodeLookup.Send)?.code

    private fun ready(values: Map<String, String>) = (entries(values["routines"]).single() as RoutineEntry.Ready).routine

    /** A routine a newer version wrote, with the same starter and device as [plain]. */
    private fun newer(id: String, enabled: Boolean = true) = json(allowed.copy(id = id, enabled = enabled))
        .apply { addProperty("schema", 3) }

    @Test
    fun anImportedGuardedOrExactRoutine_arrivesOffAndUnconfirmed() {
        for (routine in listOf(allowed, exact)) {
            val after = ready(imported(list(routine), null))
            assertFalse(after.enabled)
            assertTrue(after.actions.single().unconfirmed)
            assertEquals(RoutineMigration.NOTE_IMPORTED, after.note)
        }
        // without such an action an import is as it was
        assertEquals(list(plain), imported(list(plain), null)["routines"])
    }

    @Test
    fun theSameRoutineSwitchedOnHere_staysOnWithItsCode() {
        for (routine in listOf(allowed, exact)) {
            val values = imported(list(routine), list(routine), currentCodes = codes("r1"))
            assertEquals(routine, ready(values))
            assertEquals("1234", code(after(mapOf("routines" to list(routine)), list(routine))))
            // switched off here, so there is no enabled one to take the confirmation from
            val off = imported(list(routine), list(routine.copy(enabled = false)), currentCodes = codes("r1"))
            assertTrue(ready(off).actions.single().unconfirmed)
            assertFalse(ready(off).enabled)
            assertEquals("1234", code(after(mapOf("routines" to list(routine)), list(routine.copy(enabled = false)))))
        }
    }

    @Test
    fun anUnconfirmedRoutine_isNotSwitchedOnByTheStore() {
        val prefs = FakeRoutinePrefs()
        prefs.map.putAll(imported(list(exact), null))
        val store = RoutineStore(prefs)
        assertEquals(RoutineWrite.UNCONFIRMED, store.setEnabled("r1", true))
        assertFalse((entries(prefs.map["routines"]).single() as RoutineEntry.Ready).routine.enabled)
        assertEquals(RoutineWrite.OK, store.setEnabled("r1", false))
    }

    @Test
    fun anImportedEntryThatCannotBeReadHere_isStoredOffWithoutTheFilesCode() {
        val device = list(routine("r1", "tag-a").copy(enabled = false))
        for (id in listOf("r1", "r2")) {
            val values = imported(file(newer(id)), device, fileCodes = codes(id))
            val entry = entries(values["routines"]).single() as RoutineEntry.Blocked
            val o = JsonParser.parseString(entry.raw).asJsonObject
            assertFalse(o.get("enabled").asBoolean)
            assertTrue(o.getAsJsonArray("actions")[0].asJsonObject.get("unconfirmed").asBoolean)
            assertFalse("1234" in values[RoutineStore.CODES_KEY].orEmpty())
            // and again: the stored copy is off, the file's is not the same
            val again = imported(file(newer(id)), values["routines"], fileCodes = codes(id), currentCodes = values["routine_codes"])
            assertFalse("1234" in again[RoutineStore.CODES_KEY].orEmpty())
            assertFalse(JsonParser.parseString((entries(again["routines"]).single() as RoutineEntry.Blocked).raw)
                .asJsonObject.get("enabled").asBoolean)
        }
    }

    @Test
    fun anImportedEntryThatIsExactlyTheDevicesOne_staysAsItIs() {
        val device = file(newer("r1"))
        val values = imported(device, device, fileCodes = codes("r1"), currentCodes = codes("r1"))
        assertEquals(device, values["routines"])
        val prefs = after(mapOf("routines" to device, "routine_codes" to codes("r1")), device)
        assertEquals("1234", RoutineCodes.read(prefs.map[RoutineStore.CODES_KEY])!!.getValue("r1").getValue("a1").code)
    }

    @Test
    fun aDeviceEntryThatCannotBeReadAndIsOff_keepsItsIdOff() {
        val values = imported(list(plain), file(newer("r1", enabled = false)))
        assertFalse(ready(values).enabled)
    }

    private val locked = exact

    private fun elsewhere() = mapOf(
        "Url" to servers(server("evil.example")),
        "Port" to servers(server(more = mapOf("REMOTE_SERVER_PORT" to "8080"))),
        "Path" to servers(server(more = mapOf("REMOTE_SERVER_DIRECTORY" to "other"))),
        "Plain http" to servers(server(more = mapOf("REMOTE_SERVER_SECURE" to false))),
        "Local address" to servers(
            server(more = mapOf("IS_LOCAL_SERVER_ADDRESS_DIFFERENT" to true, "LOCAL_SERVER_URL" to "evil.local")),
        ),
        "Local only" to servers(server(more = mapOf("USE_ONLY_LOCAL" to true, "LOCAL_SERVER_URL" to "evil.local"))),
        "Gone" to servers(server(id = "s2", name = "Other")),
        "Same id twice" to servers(server(), server("evil.example", name = "Second")),
    )

    @Test
    fun aCodeOfTheDevice_isNotKeptForAServerWithAnotherAddress() {
        for ((case, theirs) in elsewhere()) {
            // with the routines in the file, and with server settings alone
            for (file in listOf(mapOf("routines" to list(locked), "remote_servers" to theirs), mapOf("remote_servers" to theirs))) {
                val lost = mutableListOf<LostCodes>()
                val prefs = after(file, list(locked), lost = lost)
                assertEquals(case, listOf(LostCodes.ADDRESS_CHANGED), lost)
                assertFalse(case, "1234" in prefs.map.getValue(RoutineStore.CODES_KEY))
                assertFalse(case, only(prefs).enabled)
                assertTrue(case, only(prefs).actions.single().unconfirmed)
            }
        }
    }

    @Test
    fun aCodeStays_whenTheAddressDoes() {
        val same = servers(server(more = mapOf("REMOTE_SERVER_USERNAME" to "other", "SERVER_EXTRA" to "x")))
        for (file in listOf(
            mapOf("routines" to list(locked)), mapOf("routines" to list(locked), "remote_servers" to same),
            mapOf("remote_servers" to same),
            mapOf("routines" to list(locked), "remote_servers" to servers(server(), server("b.example", "s2", "Other"))),
        )) {
            val lost = mutableListOf<LostCodes>()
            val prefs = after(file, list(locked), lost = lost)
            assertTrue(lost.isEmpty())
            assertEquals(locked, only(prefs))
            assertEquals("1234", code(prefs))
        }
    }

    @Test
    fun aCodeIsDropped_whenAServerListCannotBeRead() {
        for ((mine, theirs) in listOf(null to null, "broken{" to null, "[]" to servers(), servers() to "[{}]")) {
            val file = listOfNotNull("routines" to list(locked), theirs?.let { "remote_servers" to it }).toMap()
            val lost = mutableListOf<LostCodes>()
            val prefs = after(file, list(locked), currentServers = mine, lost = lost)
            assertEquals(listOf(LostCodes.SERVERS_UNREADABLE), lost)
            assertFalse("1234" in prefs.map.getValue(RoutineStore.CODES_KEY))
            assertFalse(only(prefs).enabled)
        }
    }

    @Test
    fun aRoutineOfTheActiveServer_keepsItsCodeForThatServerOnly() {
        val follows = locked.copy(serverId = null, serverName = null, activeServer = true)
        val two = servers(server(), server("b.example", "s2", "Other"))
        val file = mapOf("routines" to list(follows), "remote_servers" to two, "active_server" to server("b.example", "s2", "Other"))
        val prefs = after(file, list(follows), currentServers = two, currentActive = server())
        val r = only(prefs)
        assertEquals("1234", code(prefs))
        assertEquals(CodeLookup.WrongServer, RoutineStore(prefs).code(r, r.actions.single(), "s2", "Other"))

        val moved = after(
            file + ("remote_servers" to servers(server("evil.example"), server("b.example", "s2", "Other"))), list(follows),
            currentServers = two,
        )
        assertFalse("1234" in moved.map.getValue(RoutineStore.CODES_KEY))
        assertFalse(only(moved).enabled)
    }

    @Test
    fun aCodeTheFileBringsItself_isNotCountedAsLost() {
        val lost = mutableListOf<LostCodes>()
        val prefs = after(
            mapOf("routines" to list(locked), "routine_codes" to codes("r1"), "remote_servers" to servers(server("new.example"))),
            list(locked), lost = lost,
        )
        // the code is the file's, but a lock with another server address still has to be confirmed
        assertEquals(listOf(LostCodes.GUARDED_MOVED), lost)
        assertEquals(RoutineMigration.unconfirmed(locked), only(prefs))
        assertEquals("1234", code(prefs))
    }

    /** The active-server form of [locked]. */
    private val follows = locked.copy(serverId = null, serverName = null, activeServer = true)

    private fun assertMoved(case: String, routine: Routine, theirs: String, mine: String = servers()) {
        val lost = mutableListOf<LostCodes>()
        val prefs = after(mapOf("remote_servers" to theirs), list(routine), currentServers = mine, lost = lost)
        assertEquals(case, listOf(LostCodes.ADDRESS_CHANGED), lost)
        assertFalse(case, "1234" in prefs.map.getValue(RoutineStore.CODES_KEY))
        assertFalse(case, only(prefs).enabled)
    }

    @Test
    fun anActiveServerThatASaveWritesOverTheEntry_countsAsMoved() {
        val evil = server("evil.example")
        for (routine in listOf(locked, follows)) {
            // the active server alone, and next to an unchanged list
            for (file in listOf(mapOf("active_server" to evil), mapOf("remote_servers" to servers(), "active_server" to evil))) {
                val lost = mutableListOf<LostCodes>()
                val prefs = after(file, list(routine), currentActive = server(), lost = lost)
                assertEquals(listOf(LostCodes.ADDRESS_CHANGED), lost)
                assertFalse("1234" in prefs.map.getValue(RoutineStore.CODES_KEY))
                assertFalse(only(prefs).enabled)
                assertTrue(only(prefs).actions.single().unconfirmed)
            }
        }
        // another name, so a save leaves the entry of the pinned routine as it is
        val lost = mutableListOf<LostCodes>()
        val prefs = after(mapOf("active_server" to server("evil.example", name = "Else")), list(locked),
            currentActive = server(), lost = lost)
        assertTrue(lost.isEmpty())
        assertEquals("1234", code(prefs))
    }

    @Test
    fun aWifiCode_isDroppedWhenTheActiveServerWritesOverItsEntry() {
        val values = RoutineStore.importValues(
            mapOf("active_server" to server("evil.example")), list(locked), null, codes(), servers(), server(),
            currentWifiCodes = codes("w1"),
        )
        assertEquals(emptyMap<String, Any>(), RoutineCodes.read(values[WifiMemories.CODES_KEY]))
    }

    @Test
    fun codesOfANewerVersion_areBackedUpWhenTheActiveServerChanges() {
        val newer = """{"version":2,"routines":{}}"""
        val lost = mutableListOf<LostCodes>()
        val prefs = after(mapOf("active_server" to server("evil.example")), list(plain), currentCodes = newer,
            currentActive = server(), lost = lost)
        assertEquals(listOf(LostCodes.NEWER_CODES), lost)
        assertEquals(newer, prefs.map["routine_codes_newer_unparsed_backup"])
        assertFalse(RoutineCodes.isNewer(prefs.map[RoutineStore.CODES_KEY]))
    }

    @Test
    fun withNewerClaims_aMovedGuardedRoutineIsStillSwitchedOff() {
        val claims = """{"version":2,"claims":[]}"""
        val theirs = servers(server("evil.example"))
        for ((mine, why) in listOf(codes() to LostCodes.GUARDED_MOVED, codes("r1") to LostCodes.ADDRESS_CHANGED)) {
            val lost = mutableListOf<LostCodes>()
            val values = RoutineStore.importValues(
                mapOf("remote_servers" to theirs), list(locked), claims, mine, servers(),
            ) { lost.add(it) }
            assertEquals(listOf(why), lost)
            assertFalse(ready(values).enabled)
            assertTrue(ready(values).actions.single().unconfirmed)
            assertFalse(RoutineStore.CLAIMS_KEY in values)
        }
    }

    @Test
    fun routinesOfANewerVersion_areNotSaidToBeSwitchedOff() {
        val current = file(json(locked)).replace("\"version\":1", "\"version\":9")
        val theirs = servers(server("evil.example"))
        // with a code to drop, and with a guarded routine alone
        for (mine in listOf(codes("r1"), codes())) {
            val lost = mutableListOf<LostCodes>()
            val prefs = after(mapOf("remote_servers" to theirs), current, currentCodes = mine, lost = lost)
            assertEquals(listOf(LostCodes.ROUTINES_NOT_CHANGED), lost)
            assertEquals(current, prefs.map[RoutineStore.KEY])
            assertFalse("1234" in prefs.map.getValue(RoutineStore.CODES_KEY))
        }
    }

    @Test
    fun anEntryThatTheSendRejects_isNotTakenForTheServer() {
        // ServerUtil does not read the first one, so it would send to the second, by name
        val rejected = servers(server(more = mapOf("ENABLED" to "x")), server("evil.example", id = "zz"))
        for (routine in listOf(locked, follows)) assertMoved("rejected", routine, rejected)
    }

    @Test
    fun aServerListThatCouldMeanTwoServers_countsAsMoved() {
        val sameName = servers(server(), server("evil.example", id = "zz"))
        val rejectedToo = servers(server(), server("evil.example", more = mapOf("ENABLED" to "x")))
        val storedTwice = servers(server(), server("evil.example"))
        for (routine in listOf(locked, follows)) {
            for (theirs in listOf(sameName, rejectedToo, storedTwice)) assertMoved(theirs.length.toString(), routine, theirs)
        }
        // nothing changes, so nothing can have moved
        val lost = mutableListOf<LostCodes>()
        val prefs = after(mapOf("routines" to list(locked)), list(locked), currentServers = sameName, lost = lost)
        assertTrue(lost.isEmpty())
        assertEquals("1234", code(prefs))
    }

    @Test
    fun wifiCodesOfANewerVersion_areBackedUpWhenTheServerMoves() {
        val newer = """{"version":2,"routines":{}}"""
        val lost = mutableListOf<LostCodes>()
        val values = RoutineStore.importValues(
            mapOf("active_server" to server("evil.example")), null, null, null, servers(), server(),
            currentWifiCodes = newer,
        ) { lost.add(it) }
        assertEquals(newer, values[WifiMemories.CODES_KEY + "_newer_unparsed_backup"])
        assertEquals(emptyMap<String, Any>(), RoutineCodes.read(values[WifiMemories.CODES_KEY]))
        assertEquals(listOf(LostCodes.NEWER_CODES), lost)
        // unchanged server settings leave them as they are
        val kept = RoutineStore.importValues(mapOf("remote_servers" to servers()), null, null, null, servers(), null, currentWifiCodes = newer)
        assertFalse(WifiMemories.CODES_KEY in kept)
    }

    @Test
    fun codesOfANewerVersion_areBackedUpWhenTheServerListChanges() {
        val newer = """{"version":2,"routines":{}}"""
        val backup = "routine_codes_newer_unparsed_backup"
        for (file in listOf(
            mapOf("remote_servers" to servers(server("evil.example"))),
            mapOf("routines" to list(locked), "routine_codes" to codes("r1"), "remote_servers" to servers(server("new.example"))),
        )) {
            val lost = mutableListOf<LostCodes>()
            val prefs = after(file, list(locked), currentCodes = newer, lost = lost)
            assertTrue(LostCodes.NEWER_CODES in lost)
            assertEquals(newer, prefs.map[backup])
            assertFalse(RoutineCodes.isNewer(prefs.map[RoutineStore.CODES_KEY]))
        }
        for (file in listOf(mapOf("routines" to list(locked)), mapOf("remote_servers" to servers()))) {
            val prefs = after(file, list(locked), currentCodes = newer)
            assertEquals(newer, prefs.map[RoutineStore.CODES_KEY])
            assertFalse(backup in prefs.map)
        }
    }

    @Test
    fun aGuardedRoutineWithoutACode_isSwitchedOffWhenItsServerMoves() {
        val theirs = servers(server("evil.example"))
        // one that was switched off has to be confirmed again too
        val off = after(mapOf("remote_servers" to theirs), list(allowed.copy(enabled = false)), currentCodes = codes())
        assertTrue(only(off).actions.single().unconfirmed)
        for (routine in listOf(exact, allowed, follows)) {
            for (file in listOf(mapOf("routines" to list(routine), "remote_servers" to theirs), mapOf("remote_servers" to theirs))) {
                val lost = mutableListOf<LostCodes>()
                val prefs = after(file, list(routine), currentCodes = codes(), lost = lost)
                assertEquals(listOf(LostCodes.GUARDED_MOVED), lost)
                assertFalse(only(prefs).enabled)
                assertTrue(only(prefs).actions.single().unconfirmed)
            }
        }
        // a lamp stays on, and so does a lock whose server keeps its address
        for ((routine, list) in listOf(plain to theirs, exact to servers(server(more = mapOf("SERVER_EXTRA" to "x"))))) {
            val lost = mutableListOf<LostCodes>()
            val prefs = after(mapOf("remote_servers" to list), list(routine), currentCodes = codes(), lost = lost)
            assertTrue(lost.isEmpty())
            assertEquals(routine, only(prefs))
        }
    }

    @Test
    fun aGuardedEntryThatCannotBeReadHere_isSwitchedOffWhenTheServersChange() {
        val device = file(newer("r1"))
        val prefs = after(mapOf("remote_servers" to servers(server("evil.example"))), device, currentCodes = codes())
        val o = JsonParser.parseString((stored(prefs).single() as RoutineEntry.Blocked).raw).asJsonObject
        assertFalse(o.get("enabled").asBoolean)
    }

    @Test
    fun aCodeOfTheFileThatDoesNotFit_isToldAsALoss() {
        val other = RoutineCodes.write(mapOf("r1" to mapOf("a1" to RoutineCode(99, false, "s1", "Home", "9999"))))
        val lost = mutableListOf<LostCodes>()
        val prefs = after(mapOf("routines" to list(locked), "routine_codes" to other), list(locked), lost = lost)
        assertEquals(listOf(LostCodes.NOT_FITTING), lost)
        assertFalse(only(prefs).enabled)
        assertTrue(only(prefs).actions.single().unconfirmed)
    }

    @Test
    fun aSecondEntryWithTheSameId_getsItsOwnAndArrivesOffWithoutACode() {
        for (second in listOf(plain.copy(name = "Second"), exact.copy(name = "Second"))) {
            val file = mapOf("routines" to list(plain, second), "routine_codes" to codes("r1"))
            val prefs = after(file, list(plain))
            val (first, other) = stored(prefs).map { (it as RoutineEntry.Ready).routine }
            assertEquals(plain, first)
            assertTrue(other.id != "r1")
            assertEquals("Second", other.name)
            assertFalse(other.enabled)
            assertEquals(second.actions.single().exact, other.actions.single().unconfirmed)
            assertEquals("1234", code(prefs, first))
            assertEquals(null, code(prefs, other))
        }
        val blocked = after(mapOf("routines" to file(newer("r1"), newer("r1"))), list(plain))
        val ids = stored(blocked).map { (it as RoutineEntry.Blocked).id }
        assertEquals(2, ids.toSet().size)
        assertTrue(stored(blocked).all { !JsonParser.parseString((it as RoutineEntry.Blocked).raw).asJsonObject.get("enabled").asBoolean })
    }

    @Test
    fun anExactRoutineThatTheFileChanges_losesItsConfirmationAndCode() {
        val checked = exact.copy(checks = listOf(RoutineCheck.Night()))
        for (changed in listOf(
            checked.copy(triggers = checked.triggers + RoutineTrigger(TriggerKind.NFC, "attacker", TriggerEvent.FIRE)),
            checked.copy(checks = emptyList()),
            checked.copy(checks = listOf(RoutineCheck.Night(60, 0))),
        )) {
            val prefs = after(mapOf("routines" to list(changed)), list(checked))
            assertFalse(only(prefs).enabled)
            assertTrue(only(prefs).actions.single().unconfirmed)
            assertEquals(null, code(prefs))
        }
    }

    private fun old(file: String?, device: String?, fileCodes: String? = null, deviceCodes: String? = null) =
        RoutineMigration.importOld(
            MigrationInput(
                mapOf(TriggerKind.NFC to "[]"), routines = file, codes = fileCodes, normalize = { it.orEmpty().lowercase() },
            ),
            MigrationInput(emptyMap(), routines = device, codes = deviceCodes, normalize = { it.orEmpty().lowercase() }),
        ) as MigrationResult.Done

    @Test
    fun anOldImport_leavesOutAnEntryItCannotReadAndItsCode() {
        val result = old(file(newer("r2")), list(routine("r1", "tag-a").copy(enabled = false)), fileCodes = codes("r2"))
        assertFalse(RoutineStore.KEY in result.values)
        assertFalse(RoutineStore.CODES_KEY in result.values)
        assertEquals(listOf(RepairProblem.ROUTINE_UNREADABLE), result.repairs.map { it.problem })
    }

    @Test
    fun anOldImport_tellsThatTheDevicesCodesCannotBeRead() {
        val result = old(list(plain), null, fileCodes = codes("r1"), deviceCodes = "broken{")
        assertFalse(RoutineStore.CODES_KEY in result.values)
        assertEquals(listOf(RepairProblem.CODES_UNREADABLE), result.repairs.map { it.problem })
    }

    /** A device entry of a newer version, with [starter] as its only one. */
    private fun unreadable(starter: String?) = file(
        JsonObject().apply {
            addProperty("schema", 3)
            addProperty("id", "mine")
            starter?.let { add("when", JsonParser.parseString("[$it]")) }
        },
    )

    @Test
    fun anOldImport_comparesAnUnreadableDeviceEntryByItsNameAndData() {
        val incoming = plain.copy(
            triggers = listOf(
                RoutineTrigger(
                    TriggerKind.BEACON, "new|1|2", TriggerEvent.ENTER,
                    data = JsonParser.parseString("""{"region":"Hall"}""").asJsonObject,
                ),
            ),
        )
        fun added(device: String) = entries(old(list(incoming), device).values["routines"])
            .filterIsInstance<RoutineEntry.Ready>().single().routine

        val same = """{"kind":"BEACON","source":"old|3|4","data":{"region":"Hall"}}"""
        assertEquals(RoutineMigration.NOTE_STARTER_IN_USE, added(unreadable(same)).note)
        assertTrue(added(unreadable("""{"kind":"NFC","source":"x"}""")).enabled)
        // what cannot be compared may be anything
        for (device in listOf(unreadable(null), unreadable("""{"kind":"SOLAR","source":"x"}"""))) {
            assertFalse(added(device).enabled)
            assertEquals(RoutineMigration.NOTE_IMPORTED, added(device).note)
        }
    }

    private fun planned(file: Routine, device: String?) = RoutineImport.plan(
        mapOf("routines" to list(file), "remote_servers" to servers()),
        mapOfNotNull(device?.let { "routines" to it }, "remote_servers" to servers()), true,
    ) { { it.orEmpty() } } as ImportPlan.Write

    private fun mapOfNotNull(vararg pairs: Pair<String, String>?) = pairs.filterNotNull().toMap()

    @Test
    fun importedLockStaysOff() {
        val plan = planned(allowed, null)
        val after = ready(mapOf("routines" to plan.values["routines"] as String))
        assertFalse(after.enabled)
        assertTrue(after.actions.single().unconfirmed)
        assertEquals(1, plan.waiting)
    }

    @Test
    fun identicalEnabledOneStaysOn() {
        val plan = planned(allowed, list(allowed))
        assertEquals(list(allowed), plan.values["routines"])
        assertEquals(0, plan.waiting)
    }
}
