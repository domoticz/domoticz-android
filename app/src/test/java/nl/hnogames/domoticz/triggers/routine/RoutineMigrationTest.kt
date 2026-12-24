package nl.hnogames.domoticz.triggers.routine

import com.google.gson.Gson
import com.google.gson.JsonParser
import nl.hnogames.domoticz.containers.BeaconInfo
import nl.hnogames.domoticz.containers.BluetoothInfo
import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.containers.NFCInfo
import nl.hnogames.domoticz.containers.QRCodeInfo
import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.containers.WifiInfo
import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.triggers.BluetoothMatch
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerJson
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerMigration
import nl.hnogames.domoticz.triggers.WifiPrimary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class RoutineMigrationTest {
    private val normalize = SpeechMatcher("on", "off", Locale.US)::normalize
    private val home = TriggerMigration.Server("server-1", "Home")
    private val gson = Gson()

    private val fixtureNames = mapOf(
        TriggerKind.NFC to "nfc_tags", TriggerKind.QR to "qr_codes", TriggerKind.WIFI to "wifi",
        TriggerKind.BLUETOOTH to "bluetooth", TriggerKind.BEACON to "beacon",
        TriggerKind.GEOFENCE to "geofence_locations", TriggerKind.SPEECH to "speech_commands",
    )

    private fun fixture(name: String) = javaClass.getResourceAsStream("/triggers/$name.json")!!.reader().readText()

    private val lists = TriggerKind.values().associateWith { fixture(fixtureNames.getValue(it)) }

    private fun input(
        lists: Map<TriggerKind, String> = this.lists, claims: String? = null, routines: String? = null, codes: String? = null,
        backups: Map<String, String> = emptyMap(), runs: Map<String, String> = emptyMap(),
        server: TriggerMigration.Server? = home,
    ) = MigrationInput(lists, claims, routines, codes, backups, runs, server, normalize)

    private fun done(input: MigrationInput = input()) = RoutineMigration.migrate(input) as MigrationResult.Done

    private fun routines(result: MigrationResult.Done) =
        (RoutineJson.read(result.values[RoutineStore.KEY]) as RoutineList.Ok).entries.map { (it as RoutineEntry.Ready).routine }

    private fun of(result: MigrationResult.Done, kind: TriggerKind, position: Int): Routine {
        val id = result.placements.single { it.kind == kind && it.position == position }.routineId
        return routines(result).single { it.id == id }
    }

    private fun entry(extra: String, id: String = "tag", password: String = "") =
        """{"enabled":true,"id":"$id","name":"N","switchIdx":4,"switchName":"Door","switchPassword":"$password"$extra}"""

    private fun nfc(vararg entries: String) = mapOf(TriggerKind.NFC to "[${entries.joinToString()}]")

    @Test
    fun anEntry_becomesAnExactActionOfItsOwnRoutine() {
        val r = of(done(input(nfc(entry(""","value":"Low","serverId":"server-1","serverName":"Home","isSceneOrGroup":true""")))), TriggerKind.NFC, 0)
        assertEquals("N", r.name)
        assertTrue(r.enabled)
        assertFalse(r.activeServer)
        assertEquals("server-1", r.serverId)
        val action = r.actions.single()
        assertEquals(RoutineCommand.FOLLOW_TRIGGER, action.command)
        assertTrue(action.exact)
        assertFalse(action.allowGuarded)
        assertEquals("Low", action.levelName)
        assertEquals("Door", action.name)
        assertTrue(action.isSceneOrGroup)
        assertEquals(listOf(TriggerEvent.FIRE), r.triggers.map { it.event })
        assertEquals("N", r.triggers.single().name)
    }

    @Test
    fun eachKind_hasItsEventsAndData() {
        val result = done()
        fun starter(kind: TriggerKind, position: Int) = of(result, kind, position).triggers
        val arriveAndLeave = listOf(TriggerEvent.CONNECT, TriggerEvent.DISCONNECT)
        val inAndOut = listOf(TriggerEvent.ENTER, TriggerEvent.EXIT)

        assertEquals("qr-2", starter(TriggerKind.QR, 2).single().source)
        assertEquals(arriveAndLeave, starter(TriggerKind.WIFI, 0).map { it.event })
        assertEquals("HomeNet", starter(TriggerKind.WIFI, 0)[0].data!!.get("ssid").asString)
        assertEquals("By name", starter(TriggerKind.BLUETOOTH, 0)[0].data!!.get("name").asString)
        assertEquals("Car", starter(TriggerKind.BLUETOOTH, 0)[0].data!!.get("id").asString)
        assertEquals("00:11:22:33:44:55", starter(TriggerKind.BLUETOOTH, 1)[0].data!!.get("address").asString)
        assertEquals(inAndOut, starter(TriggerKind.BEACON, 1).map { it.event })
        assertEquals("uuid-b|3|4", starter(TriggerKind.BEACON, 1)[0].source)
        assertEquals("Hall", starter(TriggerKind.BEACON, 1)[0].data!!.get("region").asString)
        assertEquals("7", starter(TriggerKind.GEOFENCE, 0)[0].source)
        assertEquals(52.0, starter(TriggerKind.GEOFENCE, 0)[0].data!!.get("latitude").asDouble, 0.0)
        assertEquals("Yard", starter(TriggerKind.SPEECH, 2).single().data!!.get("alias").asString)
        assertEquals("garden", starter(TriggerKind.SPEECH, 2).single().data!!.get("phrase").asString)
        assertEquals("kept", of(result, TriggerKind.NFC, 4).triggers[0].data!!.getAsJsonObject("legacy").get("futureField").asString)
        // no device, no action
        assertTrue(of(result, TriggerKind.WIFI, 2).actions.isEmpty())
        // without a server it follows the active one
        assertTrue(of(result, TriggerKind.NFC, 2).activeServer)
        assertEquals(lists.keys.map { it.prefKey }.toSet(), result.remove)
    }

    @Test
    fun duplicates_arriveOffExceptTheOneThatCountsToday() {
        val result = done()
        fun on(kind: TriggerKind) = result.placements.filter { it.kind == kind }.sortedBy { it.position }
            .map { p -> routines(result).single { it.id == p.routineId }.enabled }

        assertEquals(listOf(false, true, false, false, true), on(TriggerKind.NFC))
        assertEquals(listOf(false, true, true), on(TriggerKind.QR))
        assertEquals(listOf(false, false, true), on(TriggerKind.WIFI))
        assertEquals(listOf(true, false, true), on(TriggerKind.BLUETOOTH))
        assertEquals(listOf(false, false), on(TriggerKind.BEACON))
        assertEquals(listOf(false, false), on(TriggerKind.GEOFENCE))
        assertEquals(listOf(false, true, true), on(TriggerKind.SPEECH))
        assertEquals(RoutineMigration.NOTE_DUPLICATE, of(result, TriggerKind.NFC, 0).note)
        assertEquals(RoutineMigration.NOTE_BEACON_OFF, of(result, TriggerKind.BEACON, 0).note)
        assertEquals(routines(result).size, routines(result).map { it.id }.toSet().size)
    }

    /** The device that runs for an event, from the lists as the firing points read them and from the routines. */
    @Test
    fun theSameDeviceRunsAsBefore() {
        fun <T : Any> list(kind: TriggerKind, dto: Class<T>) =
            (TriggerJson.parse(gson, lists.getValue(kind), dto) as TriggerJson.Parsed.Ok).items
        val index = StartIndex(object : StartSources {
            override fun nfc() = list(TriggerKind.NFC, NFCInfo::class.java)
            override fun qr() = list(TriggerKind.QR, QRCodeInfo::class.java)
            override fun wifi() = list(TriggerKind.WIFI, WifiInfo::class.java)
            override fun bluetooth() = list(TriggerKind.BLUETOOTH, BluetoothInfo::class.java)
            override fun beacons() = list(TriggerKind.BEACON, BeaconInfo::class.java)
            override fun places() = list(TriggerKind.GEOFENCE, LocationInfo::class.java)
            override fun speech() = list(TriggerKind.SPEECH, SpeechInfo::class.java)
            override fun routines() = emptyList<Routine>()
        })
        val all = routines(done())
        fun devices(ids: List<String>) = all.filter { it.id in ids }.flatMap { r -> r.actions.map { it.idx } }
        fun new(kind: TriggerKind, source: String, event: TriggerEvent) =
            devices(StartIndex.routinesFor(all, kind, source, event))
        fun old(idx: Int?) = listOfNotNull(idx?.takeIf { it > 0 })

        for (id in listOf("04A1", "04B2", "04C3", "none")) {
            assertEquals(id, old(index.nfc(id)?.switchIdx), new(TriggerKind.NFC, id, TriggerEvent.FIRE))
        }
        for (code in listOf("qr-1", "qr-2", "none")) {
            val hit = index.qr(code)?.takeIf { it.isEnabled }
            assertEquals(code, old(hit?.switchIdx), new(TriggerKind.QR, code, TriggerEvent.FIRE))
        }
        for (ssid in listOf("HomeNet", "Office", "none")) {
            val start = index.wifi(ssid, null)!!
            val hit = start.current.takeIf { start.plan.primary == WifiPrimary.CURRENT_ON }
            assertEquals(ssid, old(hit?.switchIdx), new(TriggerKind.WIFI, ssid, TriggerEvent.CONNECT))
        }
        for (id in listOf(7, 8)) {
            assertEquals(old(index.place(id)?.switchIdx), new(TriggerKind.GEOFENCE, "$id", TriggerEvent.ENTER))
        }
        // Bluetooth is matched by the same rule over the starters, the switched off ones included
        val starters = all.mapNotNull { r ->
            val t = r.triggers.firstOrNull { it.kind == TriggerKind.BLUETOOTH } ?: return@mapNotNull null
            r to BluetoothInfo().apply {
                id = (t.data!!.get("address") ?: t.data!!.get("id")).asString
                name = t.data!!.get("name")?.asString
            }
        }
        for ((address, name) in listOf("00:11:22:33:44:55" to "Car", "AA:BB:CC:DD:EE:FF" to "Car", null to "none")) {
            val hit = BluetoothMatch.find(starters.map { it.second }, address, name)
            val routine = starters.firstOrNull { it.second === hit }?.first?.takeIf { it.enabled }
            assertEquals(name, old(index.bluetooth(address, name)?.switchIdx), routine?.actions?.map { it.idx }.orEmpty())
        }
        // speech: the first starter that is on and knows the phrase
        for (phrase in listOf("lights", "lamp", "garden", "yard", "none")) {
            val before = list(TriggerKind.SPEECH, SpeechInfo::class.java)
                .firstOrNull { it.isEnabled && phrase in listOf(normalize(it.id), normalize(it.name)) }
            val after = all.firstOrNull { r ->
                r.enabled && r.triggers.any { t ->
                    t.kind == TriggerKind.SPEECH &&
                        listOf("phrase", "alias").any { normalize(t.data?.get(it)?.asString) == phrase }
                }
            }
            assertEquals(phrase, old(before?.switchIdx), after?.actions?.map { it.idx }.orEmpty())
        }
        // the one difference: a beacon the list shows as off no longer fires
        assertEquals(1, index.beacon("Hall")!!.switchIdx)
        assertEquals(emptyList<Int>(), new(TriggerKind.BEACON, "uuid-a|1|2", TriggerEvent.ENTER))
    }

    @Test
    fun passcodes_goOnlyIntoTheCodesAndTheBackups() {
        val secret = "s3cr3t-9"
        val own = entry(""","serverId":"server-2","serverName":"Other","myPin":"x","note2":"a $secret b"""", password = secret)
        val follows = entry("", id = "other", password = secret)
        val result = done(input(nfc(own, follows)))
        val codes = RoutineCodes.read(result.values[RoutineStore.CODES_KEY])!!
        val first = of(result, TriggerKind.NFC, 0)
        val second = of(result, TriggerKind.NFC, 1)
        assertEquals("server-2", codes.getValue(first.id).getValue(first.actions.single().id!!).serverId)
        // the server that is active now
        assertEquals("server-1", codes.getValue(second.id).getValue(second.actions.single().id!!).serverId)
        for ((key, value) in result.values) {
            if (key != RoutineStore.CODES_KEY && !key.endsWith("_unparsed_backup")) assertFalse(key, secret in value)
        }
        assertFalse(secret in result.toString() + result.repairs + result.runs + first + input(nfc(own)))
        assertFalse("myPin" in result.values.getValue(RoutineStore.KEY))

        val unknown = done(input(nfc(follows), server = null))
        assertEquals(RepairProblem.CODE_SERVER_UNKNOWN, unknown.repairs.single().problem)
        val r = routines(unknown).single()
        val code = RoutineCodes.read(unknown.values[RoutineStore.CODES_KEY])!!.getValue(r.id).values.single()
        assertEquals(CodeLookup.WrongServer, code.lookup(r, r.actions.single(), "server-1", "Home"))
    }

    @Test
    fun damagedData_isKeptAndRunsNothing() {
        val result = done(input(mapOf(TriggerKind.NFC to "[${entry("")}, 5]", TriggerKind.QR to "broken{", TriggerKind.WIFI to "null")))
        assertEquals(
            listOf(RepairProblem.ENTRY_UNREADABLE, RepairProblem.LIST_UNREADABLE), result.repairs.map { it.problem },
        )
        assertEquals(RoutineMigration.NOTE_DAMAGED_LIST, routines(result).single().note)
        assertFalse(routines(result).single().enabled)
        assertEquals("broken{", result.values["qr_codes_before_routines_unparsed_backup"])

        // an older backup that differs stays
        val again = done(input(nfc(entry("")), backups = mapOf("nfc_tags_before_routines_unparsed_backup" to "older")))
        assertFalse("nfc_tags_before_routines_unparsed_backup" in again.values)
        assertTrue("nfc_tags_before_routines_2_unparsed_backup" in again.values)
    }

    @Test
    fun unreadableOrNewerRoutines_makeItWait() {
        fun wait(input: MigrationInput) = (RoutineMigration.migrate(input) as MigrationResult.Wait).reason
        assertEquals(MigrationWait.ROUTINES_UNREADABLE, wait(input(routines = "broken{")))
        assertEquals(MigrationWait.NEWER, wait(input(routines = """{"version":9,"routines":[]}""")))
        assertEquals(MigrationWait.NEWER, wait(input(claims = """{"version":9,"claims":[]}""")))
        assertEquals(MigrationWait.NEWER, wait(input(codes = """{"version":9,"routines":{}}""")))
        assertEquals(MigrationWait.NOTHING_TO_MIGRATE, wait(input(emptyMap())))
    }

    @Test
    fun claims_decideWhetherAnEntryStillActs() {
        val lists = nfc(entry(""","serverId":"s1","serverName":"Home""""))
        fun claimsOf(source: String) = """{"version":1,"claims":[{"kind":"NFC","source":"$source"}]}"""
        val free = done(input(lists, claims = claimsOf("else")))
        assertTrue(routines(free).single().enabled)

        for (claims in listOf("broken{", null)) {
            val unknown = done(input(lists, claims = claims, routines = RoutineFixtures.file(RoutineFixtures.json(
                RoutineFixtures.routine("r9", "else")))))
            val r = of(unknown, TriggerKind.NFC, 0)
            assertEquals(RoutineMigration.NOTE_UNKNOWN, r.note)
            assertFalse(r.enabled)
        }

        val claimedOnly = done(input(lists, claims = claimsOf("tag")))
        assertEquals(RoutineMigration.NOTE_REPLACED, routines(claimedOnly).single().note)
        assertFalse(routines(claimedOnly).single().enabled)

        val other = RoutineFixtures.routine("r1", "tag")
        val different = done(input(lists, claims = claimsOf("tag"), routines = RoutineFixtures.file(RoutineFixtures.json(other))))
        assertEquals("replaced_by:r1", of(different, TriggerKind.NFC, 0).note)
        assertFalse(of(different, TriggerKind.NFC, 0).enabled)
        assertEquals(PlacedAs.EXTRA_OFF, different.placements.single().how)

        val same = other.copy(actions = listOf(RoutineAction(4, "Door", false, RoutineCommand.FOLLOW_TRIGGER)))
        val inside = done(input(lists, claims = claimsOf("tag"), routines = RoutineFixtures.file(RoutineFixtures.json(same))))
        assertEquals(PlacedAs.EXISTING, inside.placements.single().how)
        val kept = routines(inside).single()
        assertEquals("N", kept.triggers.single().name)
        assertTrue(kept.triggers.single().enabled)
    }

    @Test
    fun startersOfStoredRoutines_getTheirDataOrAreSwitchedOff() {
        val v1 = fixture("routines_v1")
        val result = done(input(claims = fixture("routine_claims"), routines = v1))
        val after = (RoutineJson.read(result.values[RoutineStore.KEY]) as RoutineList.Ok).entries
        val evening = after.filterIsInstance<RoutineEntry.Ready>().first { it.routine.id == "r-1" }.routine
        val before = (RoutineJson.read(v1) as RoutineList.Ok).entries.filterIsInstance<RoutineEntry.Ready>().first().routine
        assertEquals(before.checks, evening.checks)
        assertEquals(before.actions, evening.actions)
        val starters = evening.triggers.associateBy { it.kind }
        assertTrue(starters.getValue(TriggerKind.NFC).enabled)
        // the first place with the id is off, so it blocks today
        assertFalse(starters.getValue(TriggerKind.GEOFENCE).enabled)
        assertFalse(starters.getValue(TriggerKind.WIFI).enabled)

        val missing = done(input(nfc(entry("")), routines = v1))
        val without = routines(missing).first { it.id == "r-1" }.triggers.single { it.kind == TriggerKind.WIFI }
        assertFalse(without.enabled)
        assertTrue(without.data!!.get("missing").asBoolean)
    }

    @Test
    fun everyEntry_endsUpSomewhere() {
        val damaged = lists + (TriggerKind.QR to "[1, ${entry("")}]")
        for (given in listOf(lists, damaged)) {
            val result = done(input(given, claims = fixture("routine_claims"), routines = fixture("routines_v1")))
            val ids = (RoutineJson.read(result.values[RoutineStore.KEY]) as RoutineList.Ok).entries
                .mapNotNull { (it as? RoutineEntry.Ready)?.routine?.id }.toSet()
            for ((kind, raw) in given) for (position in 0 until JsonParser.parseString(raw).asJsonArray.size()) {
                val placed = result.placements.filter { it.kind == kind && it.position == position }
                assertTrue("$kind $position", placed.size == 1 && placed.single().routineId in ids ||
                    result.repairs.any { it.kind == kind && it.position == position })
            }
        }
    }

    @Test
    fun convertingAgain_addsNothing() {
        val first = done()
        assertEquals(first, done())
        val routines = first.values.getValue(RoutineStore.KEY)
        val codes = first.values[RoutineStore.CODES_KEY]
        assertEquals(routines, done(input(routines = routines, codes = codes)).values[RoutineStore.KEY])
        assertEquals(
            MigrationWait.NOTHING_TO_MIGRATE,
            (RoutineMigration.migrate(input(emptyMap(), routines = routines, codes = codes)) as MigrationResult.Wait).reason,
        )
    }

    @Test
    fun lastRuns_moveToTheRoutineThatCounts() {
        val result = done(input(runs = mapOf("nfc_tags|04A1" to "5|FIRE|SENT", "beacon|uuid-b|3|4" to "6|EXIT|FAILED")))
        val run = result.runs.getValue(of(result, TriggerKind.NFC, 1).id)
        assertEquals(5L, run.eventTime)
        assertEquals(ActionStatus.SENT, run.actions.single().status)
        assertFalse(of(result, TriggerKind.NFC, 0).id in result.runs)
    }

    private fun imported(file: MigrationInput, device: MigrationInput = input(emptyMap())) =
        RoutineMigration.importOld(file, device) as MigrationResult.Done

    @Test
    fun anOldExport_isConvertedAndNoListIsWritten() {
        val secret = "s3cr3t-9"
        val result = imported(input(nfc(entry("", password = secret))))
        assertTrue(result.remove.isEmpty())
        assertTrue(result.values.keys.none { key -> TriggerKind.values().any { it.prefKey == key } })
        assertTrue(routines(result).single().enabled)
        assertTrue(secret in result.values.getValue(RoutineStore.CODES_KEY))
        assertFalse(secret in result.values.getValue(RoutineStore.KEY))
    }

    @Test
    fun anOldExport_keepsWhatIsOnTheDeviceAndSwitchesOffWhatWouldRunTwice() {
        val mine = RoutineFixtures.routine("r1", "tag")
        val device = input(emptyMap(), routines = RoutineFixtures.file(RoutineFixtures.json(mine)))
        val result = imported(input(nfc(entry(""))), device)
        val after = routines(result)
        assertEquals(mine, after.first())
        assertFalse(after.last().enabled)
        assertEquals(RoutineMigration.NOTE_STARTER_IN_USE, after.last().note)
        assertEquals(device.routines, result.values["routines_before_routines_unparsed_backup"])
    }

    @Test
    fun anOldExportWithRoutines_needsItsOwnCodeForAChangedRoutine() {
        val lock = RoutineFixtures.routine("r1", "tag").let { r -> r.copy(actions = listOf(r.actions[0].copy(id = "a1"))) }
        val codes = RoutineCodes.write(mapOf("r1" to mapOf("a1" to RoutineCode(5, false, "s1", "Home", "1234"))))
        fun file(incoming: Routine) = input(nfc(entry("")), routines = RoutineJson.write(listOf(RoutineEntry.Ready(incoming))))
        // as the device holds it after its own migration
        val device = input(emptyMap(), routines = imported(file(lock)).values.getValue(RoutineStore.KEY), codes = codes)
        fun codesAfter(incoming: Routine) =
            RoutineCodes.read(imported(file(incoming), device).values[RoutineStore.CODES_KEY])!!["r1"]

        assertEquals("1234", codesAfter(lock)!!.getValue("a1").code)
        assertEquals(null, codesAfter(lock.copy(triggers = lock.triggers + RoutineTrigger(TriggerKind.NFC, "attacker", TriggerEvent.FIRE))))
    }

    @Test
    fun anOldImport_waitsForRoutinesItCannotRead() {
        val result = RoutineMigration.importOld(input(), input(emptyMap(), routines = "broken{"))
        assertEquals(MigrationWait.ROUTINES_UNREADABLE, (result as MigrationResult.Wait).reason)
    }
}
