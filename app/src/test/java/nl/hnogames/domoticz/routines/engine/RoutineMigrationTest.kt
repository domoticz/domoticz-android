package nl.hnogames.domoticz.routines.engine

import com.google.gson.Gson
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerMatch
import com.google.gson.JsonParser
import nl.hnogames.domoticz.containers.BeaconInfo
import nl.hnogames.domoticz.containers.BluetoothInfo
import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.containers.NFCInfo
import nl.hnogames.domoticz.containers.QRCodeInfo
import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.containers.WifiInfo
import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.TriggerJson
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.TriggerMigration
import nl.hnogames.domoticz.routines.WifiPrimary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import java.util.UUID

class RoutineMigrationTest {
    private val normalize = SpeechMatcher("on", "off", Locale.US)::normalize
    private val home = TriggerMigration.Server("server-1", "Home")
    private val gson = Gson()

    private val fixtureNames = mapOf(
        StarterKind.NFC to "nfc_tags", StarterKind.QR to "qr_codes", StarterKind.WIFI to "wifi",
        StarterKind.BLUETOOTH to "bluetooth", StarterKind.BEACON to "beacon",
        StarterKind.GEOFENCE to "geofence_locations", StarterKind.SPEECH to "speech_commands",
    )

    private fun fixture(name: String) = javaClass.getResourceAsStream("/triggers/$name.json")!!.reader().readText()

    private val lists = StarterKind.values().associateWith { fixture(fixtureNames.getValue(it)) }

    private fun input(
        lists: Map<StarterKind, String> = this.lists, claims: String? = null, routines: String? = null, codes: String? = null,
        backups: Map<String, String> = emptyMap(), runs: Map<String, String> = emptyMap(),
        server: TriggerMigration.Server? = home, serverList: String? = RoutineFixtures.servers(),
    ) = MigrationInput(lists, claims, routines, codes, backups, runs, server, normalize, serverList)

    private fun done(input: MigrationInput = input()) = RoutineMigration.migrate(input) as MigrationResult.Done

    private fun routines(result: MigrationResult.Done) =
        (RoutineJson.read(result.values[RoutineStore.KEY]) as RoutineList.Ok).entries.map { (it as RoutineEntry.Ready).routine }

    private fun of(result: MigrationResult.Done, kind: StarterKind, position: Int): Routine {
        val id = result.placements.single { it.kind == kind && it.position == position }.routineId
        return routines(result).single { it.id == id }
    }

    private fun entry(extra: String, id: String = "tag", password: String = "") =
        """{"enabled":true,"id":"$id","name":"N","switchIdx":4,"switchName":"Door","switchPassword":"$password"$extra}"""

    private fun nfc(vararg entries: String) = mapOf(StarterKind.NFC to "[${entries.joinToString()}]")

    @Test
    fun anEntryOfASharedId_stillMeansTheServerItNamed() {
        val entry = entry(""","serverId":"x","serverName":"admin"""")
        val r = of(done(input(nfc(entry))), StarterKind.NFC, 0)
        val guest = ServerInfo().apply {
            serverUniqueId = "n2"
            serverName = "guest"
            setSharedIdentity("x", "guest")
        }
        assertNull(ServerMatch.find(listOf(guest), r.serverId, r.serverName))
        guest.setSharedIdentity("x", "admin")
        assertSame(guest, ServerMatch.find(listOf(guest), r.serverId, r.serverName))
    }

    @Test
    fun anEntry_becomesAnExactActionOfItsOwnRoutine() {
        val r = of(done(input(nfc(entry(""","value":"Low","serverId":"server-1","serverName":"Home","isSceneOrGroup":true""")))), StarterKind.NFC, 0)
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
        assertEquals(listOf(StarterEvent.FIRE), r.starters.map { it.event })
        assertEquals("N", r.starters.single().name)
    }

    @Test
    fun eachKind_hasItsEventsAndData() {
        val result = done()
        fun starter(kind: StarterKind, position: Int) = of(result, kind, position).starters
        val arriveAndLeave = listOf(StarterEvent.CONNECT, StarterEvent.DISCONNECT)
        val inAndOut = listOf(StarterEvent.ENTER, StarterEvent.EXIT)

        assertEquals("qr-2", starter(StarterKind.QR, 2).single().source)
        assertEquals(arriveAndLeave, starter(StarterKind.WIFI, 0).map { it.event })
        assertEquals("HomeNet", starter(StarterKind.WIFI, 0)[0].data!!.get("ssid").asString)
        assertEquals("By name", starter(StarterKind.BLUETOOTH, 0)[0].data!!.get("name").asString)
        assertEquals("Car", starter(StarterKind.BLUETOOTH, 0)[0].data!!.get("id").asString)
        assertEquals("00:11:22:33:44:55", starter(StarterKind.BLUETOOTH, 1)[0].data!!.get("address").asString)
        assertEquals(inAndOut, starter(StarterKind.BEACON, 1).map { it.event })
        assertEquals("uuid-b|3|4", starter(StarterKind.BEACON, 1)[0].source)
        assertEquals("Hall", starter(StarterKind.BEACON, 1)[0].data!!.get("region").asString)
        assertEquals("7", starter(StarterKind.GEOFENCE, 0)[0].source)
        assertEquals(52.0, starter(StarterKind.GEOFENCE, 0)[0].data!!.get("latitude").asDouble, 0.0)
        assertEquals("Yard", starter(StarterKind.SPEECH, 2).single().data!!.get("alias").asString)
        assertEquals("garden", starter(StarterKind.SPEECH, 2).single().data!!.get("phrase").asString)
        assertEquals("kept", of(result, StarterKind.NFC, 4).starters[0].data!!.getAsJsonObject("legacy").get("futureField").asString)
        // no device, no action
        assertTrue(of(result, StarterKind.WIFI, 2).actions.isEmpty())
        // without a server it follows the active one
        assertTrue(of(result, StarterKind.NFC, 2).activeServer)
        assertEquals(lists.keys.map { it.prefKey }.toSet(), result.remove)
    }

    @Test
    fun duplicates_arriveOffExceptTheOneThatCountsToday() {
        val result = done()
        fun on(kind: StarterKind) = result.placements.filter { it.kind == kind }.sortedBy { it.position }
            .map { p -> routines(result).single { it.id == p.routineId }.enabled }

        assertEquals(listOf(false, true, false, false, true), on(StarterKind.NFC))
        assertEquals(listOf(false, true, true), on(StarterKind.QR))
        assertEquals(listOf(false, false, true), on(StarterKind.WIFI))
        assertEquals(listOf(true, false, true), on(StarterKind.BLUETOOTH))
        assertEquals(listOf(false, false), on(StarterKind.BEACON))
        assertEquals(listOf(false, false), on(StarterKind.GEOFENCE))
        assertEquals(listOf(false, true, true), on(StarterKind.SPEECH))
        assertEquals(RoutineMigration.NOTE_DUPLICATE, of(result, StarterKind.NFC, 0).note)
        assertEquals(RoutineMigration.NOTE_BEACON_OFF, of(result, StarterKind.BEACON, 0).note)
        assertEquals(routines(result).size, routines(result).map { it.id }.toSet().size)
    }

    private fun <T : Any> read(kind: StarterKind, dto: Class<T>, from: Map<StarterKind, String>) =
        from[kind]?.let { (TriggerJson.parse(gson, it, dto) as TriggerJson.Parsed.Ok).items }

    /** The firing points as they read the lists. */
    private fun oldIndex(from: Map<StarterKind, String> = lists) = OldLists(
        nfc = read(StarterKind.NFC, NFCInfo::class.java, from),
        qr = read(StarterKind.QR, QRCodeInfo::class.java, from),
        wifi = read(StarterKind.WIFI, WifiInfo::class.java, from),
        bluetooth = read(StarterKind.BLUETOOTH, BluetoothInfo::class.java, from),
        beacons = read(StarterKind.BEACON, BeaconInfo::class.java, from),
        places = read(StarterKind.GEOFENCE, LocationInfo::class.java, from),
        speech = read(StarterKind.SPEECH, SpeechInfo::class.java, from),
    )

    /** The devices the routines switch for what the phone saw, matched as the app will match it. */
    private fun devices(all: List<Routine>, observed: Observed, event: StarterEvent): List<Int> {
        val ids = StarterMatch.routinesFor(all, observed, event, normalize)
        return all.filter { it.id in ids }.flatMap { r -> r.actions.map { it.idx } }
    }

    private fun old(idx: Int?) = listOfNotNull(idx?.takeIf { it > 0 })

    /** The device of the network's own entry for joining and for leaving it. */
    private fun oldWifi(index: OldLists, ssid: String, event: StarterEvent): List<Int> {
        val joined = index.wifi(ssid, null)!!
        if (event == StarterEvent.CONNECT) {
            return old(joined.current.takeIf { joined.plan.primary == WifiPrimary.CURRENT_ON }?.switchIdx)
        }
        val left = index.wifi("elsewhere", joined.newLast)!!
        return old(left.previous.takeIf { left.plan.primary == WifiPrimary.PREVIOUS_OFF }?.switchIdx)
    }

    /** The device that runs for every event, from the lists as the firing points read them and from the routines. */
    @Test
    fun theSameDeviceRunsAsBefore() {
        val index = oldIndex()
        val all = routines(done())
        fun source(kind: StarterKind, id: String, event: StarterEvent) = devices(all, Observed.Source(kind, id), event)

        for (id in listOf("04A1", "04B2", "04C3", "none")) {
            assertEquals(id, old(index.nfc(id)?.switchIdx), source(StarterKind.NFC, id, StarterEvent.FIRE))
        }
        for (code in listOf("qr-1", "qr-2", "none")) {
            val hit = index.qr(code)?.takeIf { it.isEnabled }
            assertEquals(code, old(hit?.switchIdx), source(StarterKind.QR, code, StarterEvent.FIRE))
        }
        for (event in listOf(StarterEvent.CONNECT, StarterEvent.DISCONNECT)) {
            for (ssid in listOf("HomeNet", "Office", "none")) {
                assertEquals("$ssid $event", oldWifi(index, ssid, event), source(StarterKind.WIFI, ssid, event))
            }
            for ((address, name) in listOf(
                "00:11:22:33:44:55" to "Car", "AA:BB:CC:DD:EE:FF" to "Car", null to "none",
            )) {
                assertEquals(
                    "$address $event", old(index.bluetooth(address, name)?.switchIdx),
                    devices(all, Observed.Bluetooth(address, name), event),
                )
            }
        }
        for (event in listOf(StarterEvent.ENTER, StarterEvent.EXIT)) {
            for (id in listOf(7, 8)) {
                assertEquals("$id $event", old(index.place(id)?.switchIdx), source(StarterKind.GEOFENCE, "$id", event))
            }
            // the one difference: a beacon the list shows as off no longer fires
            assertEquals(1, index.beacon("Hall")!!.switchIdx)
            assertEquals(emptyList<Int>(), devices(all, Observed.Beacon("Hall"), event))
        }
        for (phrase in listOf("lights", "lamp", "garden", "yard", "none")) {
            val before = read(StarterKind.SPEECH, SpeechInfo::class.java, lists)!!
                .firstOrNull { it.isEnabled && phrase in listOf(normalize(it.id), normalize(it.name)) }
            assertEquals(phrase, old(before?.switchIdx), devices(all, Observed.Speech(phrase), StarterEvent.FIRE))
        }
    }

    /** With a routine that took a starter over, the routine runs and the entry's own action does not run beside it. */
    @Test
    fun theSameDeviceRunsAsBefore_besideExistingRoutines() {
        val networks = mapOf(StarterKind.WIFI to lists.getValue(StarterKind.WIFI), StarterKind.NFC to lists.getValue(StarterKind.NFC))
        fun routine(id: String, kind: StarterKind, source: String, idx: Int, vararg events: StarterEvent) =
            RoutineFixtures.routine(id, "x").copy(
                starters = events.map { RoutineStarter(kind, source, it) }, checks = emptyList(),
                actions = listOf(RoutineAction(idx, "Lamp", false, RoutineCommand.ON)),
            )
        val existing = listOf(
            routine("tag", StarterKind.NFC, "04A1", 9, StarterEvent.FIRE),
            routine("office", StarterKind.WIFI, "Office", 8, StarterEvent.DISCONNECT),
            routine("home", StarterKind.WIFI, "HomeNet", 7, StarterEvent.CONNECT, StarterEvent.DISCONNECT),
        )
        val result = done(input(
            networks, routines = RoutineJson.write(existing.map { RoutineEntry.Ready(it) }),
            claims = """{"version":1,"claims":[{"kind":"NFC","source":"04A1"},{"kind":"WIFI","source":"Office"},{"kind":"WIFI","source":"HomeNet"}]}""",
        ))
        val all = routines(result)

        assertEquals(listOf(9), devices(all, Observed.Source(StarterKind.NFC, "04A1"), StarterEvent.FIRE))
        fun wifi(ssid: String, event: StarterEvent) = devices(all, Observed.Source(StarterKind.WIFI, ssid), event)
        // the entry without a device did nothing itself, only the routine did
        assertEquals(emptyList<Int>(), wifi("Office", StarterEvent.CONNECT))
        assertEquals(listOf(8), wifi("Office", StarterEvent.DISCONNECT))
        // the entry that counts for this network is off, which blocks its routine too
        assertEquals(emptyList<Int>(), wifi("HomeNet", StarterEvent.CONNECT))
        assertEquals(emptyList<Int>(), wifi("HomeNet", StarterEvent.DISCONNECT))
    }

    @Test
    fun bluetooth_theAddressBeatsTheName_alsoWhenItIsOff() {
        fun starter(id: String, source: String, on: Boolean, data: String) = RoutineFixtures.routine(id, "x").copy(
            starters = listOf(RoutineStarter(
                StarterKind.BLUETOOTH, source, StarterEvent.CONNECT, name = "Car", enabled = on,
                data = JsonParser.parseString(data).asJsonObject,
            )),
        )
        val named = starter("named", "Car", true, """{"id":"Car","name":"Car"}""")
        val bound = starter("bound", "AA:BB:CC:DD:EE:FF", false, """{"address":"AA:BB:CC:DD:EE:FF"}""")
        fun started(address: String) =
            StarterMatch.routinesFor(listOf(named, bound), Observed.Bluetooth(address, "Car"), StarterEvent.CONNECT, normalize)

        assertEquals(emptyList<String>(), started("aa:bb:cc:dd:ee:ff"))
        assertEquals(listOf("named"), started("11:22:33:44:55:66"))
    }

    @Test
    fun beacon_anEntryWithoutAnIdStillHidesTheLaterOneOfItsName() {
        val noId = """{"enabled":true,"name":"Hall","switchIdx":1,"switchPassword":""}"""
        val later = """{"enabled":true,"id":"u","name":"Hall","switchIdx":2,"switchPassword":""}"""
        val result = done(input(mapOf(StarterKind.BEACON to "[$noId, $later]")))
        assertEquals(RoutineMigration.NOTE_NO_ID, of(result, StarterKind.BEACON, 0).note)
        assertEquals(RoutineMigration.NOTE_DUPLICATE, of(result, StarterKind.BEACON, 1).note)
        assertTrue(routines(result).none { it.enabled })
    }

    @Test
    fun aPlace_takesThePositionOfTheLastEntryThatHasOne() {
        fun place(extra: String) = """{"enabled":true,"id":7,"name":"P","switchIdx":1,"radius":100$extra}"""
        val entries = mapOf(StarterKind.GEOFENCE to "[${place(""","latLng":{"latitude":1.0,"longitude":2.0}""")}, ${place("")}]")
        val result = done(input(entries))
        assertEquals(1.0, of(result, StarterKind.GEOFENCE, 0).starters[0].data!!.get("latitude").asDouble, 0.0)

        val stored = RoutineFixtures.routine("r1", "tag").copy(
            starters = listOf(RoutineStarter(StarterKind.GEOFENCE, "7", StarterEvent.ENTER)),
        )
        val described = done(input(entries, routines = RoutineFixtures.file(RoutineFixtures.json(stored))))
        assertEquals(1.0, routines(described).first().starters.single().data!!.get("latitude").asDouble, 0.0)
    }

    @Test
    fun passcodes_goOnlyIntoTheCodesAndTheBackups() {
        val secret = "s3cr3t-9"
        val own = entry(""","serverId":"server-2","serverName":"Other","myPin":"x","note2":"a $secret b"""", password = secret)
        val follows = entry("", id = "other", password = secret)
        val result = done(input(nfc(own, follows)))
        val codes = RoutineCodes.read(result.values[RoutineStore.CODES_KEY])!!
        val first = of(result, StarterKind.NFC, 0)
        val second = of(result, StarterKind.NFC, 1)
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
        val result = done(input(mapOf(StarterKind.NFC to "[${entry("")}, 5]", StarterKind.QR to "broken{", StarterKind.WIFI to "null")))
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
    fun inADamagedList_thatAnotherDoesItCountsForMoreThanTheDamage() {
        // the 5 damages the list
        val replaced = done(input(mapOf(StarterKind.NFC to "[${entry("")}, 5]"), claims = """{"version":1,"claims":[{"kind":"NFC","source":"tag"}]}"""))
        assertEquals(RoutineMigration.NOTE_REPLACED, routines(replaced).single().note)
        val twice = done(input(mapOf(StarterKind.NFC to "[${entry("")}, ${entry("")}, 5]")))
        assertEquals(
            listOf(RoutineMigration.NOTE_DUPLICATE, RoutineMigration.NOTE_DAMAGED_LIST),
            listOf(of(twice, StarterKind.NFC, 0).note, of(twice, StarterKind.NFC, 1).note),
        )
    }

    @Test
    fun claims_decideWhetherAnEntryStillActs() {
        val lists = nfc(entry(""","serverId":"s1","serverName":"Home""""))
        fun claimsOf(source: String) = """{"version":1,"claims":[{"kind":"NFC","source":"$source"}]}"""
        val free = done(input(lists, claims = claimsOf("else")))
        assertTrue(routines(free).single().enabled)

        val whole = RoutineFixtures.json(RoutineFixtures.routine("r9", "else"))
        // claims that cannot be read; none at all next to an entry that may name more than can be read
        for ((claims, stored) in listOf("broken{" to whole.toString(), null to """{"id":"r9"}""")) {
            val unknown = done(input(lists, claims = claims, routines = RoutineFixtures.file(stored)))
            val r = (RoutineJson.read(unknown.values[RoutineStore.KEY]) as RoutineList.Ok).entries
                .filterIsInstance<RoutineEntry.Ready>().map { it.routine }.single { it.id != "r9" }
            assertEquals(RoutineMigration.NOTE_UNKNOWN, r.note)
            assertFalse(r.enabled)
        }

        val claimedOnly = done(input(lists, claims = claimsOf("tag")))
        assertEquals(RoutineMigration.NOTE_REPLACED, routines(claimedOnly).single().note)
        assertFalse(routines(claimedOnly).single().enabled)

        val other = RoutineFixtures.routine("r1", "tag")
        val different = done(input(lists, claims = claimsOf("tag"), routines = RoutineFixtures.file(RoutineFixtures.json(other))))
        assertEquals("replaced_by:r1", of(different, StarterKind.NFC, 0).note)
        assertFalse(of(different, StarterKind.NFC, 0).enabled)
        assertEquals(PlacedAs.EXTRA_OFF, different.placements.single().how)

        val same = other.copy(actions = listOf(RoutineAction(4, "Door", false, RoutineCommand.FOLLOW_TRIGGER)))
        val inside = done(input(lists, claims = claimsOf("tag"), routines = RoutineFixtures.file(RoutineFixtures.json(same))))
        assertEquals(PlacedAs.EXISTING, inside.placements.single().how)
        val kept = routines(inside).single()
        assertEquals("N", kept.starters.single().name)
        assertTrue(kept.starters.single().enabled)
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
        val starters = evening.starters.associateBy { it.kind }
        assertTrue(starters.getValue(StarterKind.NFC).enabled)
        // the first place with the id is off, so it blocks today
        assertFalse(starters.getValue(StarterKind.GEOFENCE).enabled)
        assertFalse(starters.getValue(StarterKind.WIFI).enabled)

        val missing = done(input(nfc(entry("")), routines = v1))
        val without = routines(missing).first { it.id == "r-1" }.starters.single { it.kind == StarterKind.WIFI }
        assertFalse(without.enabled)
        assertTrue(without.data!!.get("missing").asBoolean)
    }

    @Test
    fun withNoListStored_startersOfStoredRoutinesStayAsTheyAre() {
        val mine = RoutineFixtures.routine("r1", "tag")
        val result = done(
            input(emptyMap(), claims = """{"version":1,"claims":[{"kind":"NFC","source":"tag"}]}""", routines = RoutineFixtures.file(RoutineFixtures.json(mine))),
        )
        assertTrue(routines(result).single().starters.single().enabled)
    }

    @Test
    fun everyEntry_endsUpSomewhere() {
        val damaged = lists + (StarterKind.QR to "[1, ${entry("")}]")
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
        // the ids follow from the entry, not from the run
        assertEquals(
            UUID.nameUUIDFromBytes("NFC|04A1|1".toByteArray()).toString(), of(first, StarterKind.NFC, 1).id,
        )
        val routines = first.values.getValue(RoutineStore.KEY)
        val codes = first.values[RoutineStore.CODES_KEY]
        // the lists are still there, as after a commit that did not remove them
        val second = done(input(routines = routines, codes = codes))
        assertEquals(routines, second.values[RoutineStore.KEY])
        assertTrue(second.placements.all { it.how == PlacedAs.EXISTING })
        assertEquals(first.placements.map { it.routineId }, second.placements.map { it.routineId })
        assertEquals(
            MigrationWait.NOTHING_TO_MIGRATE,
            (RoutineMigration.migrate(input(emptyMap(), routines = routines, codes = codes)) as MigrationResult.Wait).reason,
        )
    }

    /** A downgrade, a change in the old app, and the upgrade again. */
    @Test
    fun anEntryChangedSinceItsConversion_isKeptAsACopyThatIsOff() {
        val first = done(input(nfc(entry("", password = "1111"))))
        val routines = first.values.getValue(RoutineStore.KEY)
        val codes = first.values[RoutineStore.CODES_KEY]
        val id = routines(first).single().id
        for (changed in listOf(
            entry("", password = "1111").replace("\"switchIdx\":4", "\"switchIdx\":5"),
            entry("", password = "2222"),
        )) {
            val again = done(input(nfc(changed), routines = routines, codes = codes))
            val after = routines(again)
            assertEquals(2, after.size)
            assertEquals(routines(first).single(), after.first())
            assertFalse(after.last().enabled)
            assertEquals("replaced_by:$id", after.last().note)
            assertEquals(PlacedAs.EXTRA_OFF, again.placements.single().how)
            // once more: the copy is there
            val third = done(input(
                nfc(changed), routines = again.values.getValue(RoutineStore.KEY), codes = again.values[RoutineStore.CODES_KEY],
            ))
            assertEquals(2, routines(third).size)
            assertEquals(after.last().id, third.placements.single().routineId)
        }
    }

    @Test
    fun lastRuns_moveToTheRoutineThatCounts() {
        val result = done(input(runs = mapOf("nfc_tags|04A1" to "5|FIRE|SENT", "beacon|uuid-b|3|4" to "6|EXIT|FAILED")))
        val run = result.runs.getValue(of(result, StarterKind.NFC, 1).id)
        assertEquals(5L, run.eventTime)
        assertEquals(ActionStatus.SENT, run.actions.single().status)
        assertFalse(of(result, StarterKind.NFC, 0).id in result.runs)
    }

    private fun imported(file: MigrationInput, device: MigrationInput = input(emptyMap())) =
        RoutineMigration.importOld(file, device) as MigrationResult.Done

    @Test
    fun anOldExport_isConvertedAndNoListIsWritten() {
        val secret = "s3cr3t-9"
        val result = imported(input(nfc(entry("", password = secret))))
        assertTrue(result.remove.isEmpty())
        assertTrue(result.values.keys.none { key -> StarterKind.values().any { it.prefKey == key } })
        // an exact action is only switched on after a confirmation
        val added = routines(result).single()
        assertFalse(added.enabled)
        assertTrue(added.actions.single().unconfirmed)
        assertEquals(RoutineMigration.NOTE_IMPORTED, added.note)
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
    fun anOldExport_importedAgain_leavesTheChangedRoutineAndItsCode() {
        val export = input(nfc(entry("", password = "1111")))
        val first = imported(export)
        val migrated = routines(first).single()
        // afterwards: a night check, a new code, and off
        val changed = migrated.copy(checks = listOf(RoutineCheck.Night()), enabled = false)
        val codes = RoutineCodes.write(mapOf(changed.id to mapOf(
            changed.actions.single().id!! to RoutineCode(4, false, "server-1", "Home", "2222"),
        )))
        val device = input(emptyMap(), routines = RoutineJson.write(listOf(RoutineEntry.Ready(changed))), codes = codes)
        val again = imported(export, device)

        assertFalse(RoutineStore.KEY in again.values)
        assertFalse(RoutineStore.CODES_KEY in again.values)
        assertEquals(setOf(changed.id), again.skipped)
        assertEquals(PlacedAs.SKIPPED, again.placements.single().how)

        // a damaged one on the device stays as it is too
        val damaged = """{"version":2,"routines":[{"id":"${changed.id}","name":"x"}]}"""
        val blocked = imported(export, input(emptyMap(), routines = damaged, codes = codes))
        assertFalse(RoutineStore.KEY in blocked.values)
        assertEquals(setOf(changed.id), blocked.skipped)
    }

    @Test
    fun anOldExport_arrivesOffForAStarterTheDeviceUses_byThatKindsRule() {
        fun device(t: RoutineStarter, on: Boolean) = input(emptyMap(), routines = RoutineJson.write(listOf(
            RoutineEntry.Ready(RoutineFixtures.routine("r1", "x").copy(starters = listOf(t), enabled = on)),
        )))
        fun arrivesOff(kind: StarterKind, fileEntry: String, mine: RoutineStarter) {
            for (on in listOf(true, false)) {
                val added = routines(imported(input(mapOf(kind to "[$fileEntry]")), device(mine, on))).last()
                assertFalse("$kind $on", added.enabled)
                assertEquals(RoutineMigration.NOTE_STARTER_IN_USE, added.note)
            }
        }
        fun data(json: String) = JsonParser.parseString(json).asJsonObject

        arrivesOff(StarterKind.BLUETOOTH, entry("", id = "aa:bb:cc:dd:ee:ff"), RoutineStarter(
            StarterKind.BLUETOOTH, "AA:BB:CC:DD:EE:FF", StarterEvent.CONNECT, data = data("""{"address":"AA:BB:CC:DD:EE:FF"}"""),
        ))
        arrivesOff(StarterKind.SPEECH, entry("", id = "good night"), RoutineStarter(
            StarterKind.SPEECH, "sleep", StarterEvent.FIRE, data = data("""{"phrase":"sleep","alias":"Good night"}"""),
        ))
        arrivesOff(StarterKind.BEACON, entry(""","major":1,"minor":2""", id = "new-uuid"), RoutineStarter(
            StarterKind.BEACON, "old-uuid|3|4", StarterEvent.ENTER, data = data("""{"region":"N"}"""),
        ))
    }

    @Test
    fun anOldImport_backsUpTheListsOfTheFile() {
        val export = input(nfc(entry("")))
        val result = imported(export)
        assertEquals(export.lists[StarterKind.NFC], result.values["nfc_tags_before_routines_unparsed_backup"])
    }

    @Test
    fun anOldExportWithRoutines_needsItsOwnCodeForAChangedRoutine() {
        val lock = RoutineFixtures.routine("r1", "tag").let { r -> r.copy(actions = listOf(r.actions[0].copy(id = "a1"))) }
        val codes = RoutineCodes.write(mapOf("r1" to mapOf("a1" to RoutineCode(5, false, "s1", "Home", "1234"))))
        fun file(incoming: Routine) = input(nfc(entry("")), routines = RoutineJson.write(listOf(RoutineEntry.Ready(incoming))))
        // as the device holds it after its own migration
        val device = input(emptyMap(), routines = imported(file(lock)).values.getValue(RoutineStore.KEY), codes = codes)
        // the device keeps its routine and its code, whatever the file holds under the same id
        for (incoming in listOf(
            lock, lock.copy(starters = lock.starters + RoutineStarter(StarterKind.NFC, "attacker", StarterEvent.FIRE)),
        )) {
            val result = imported(file(incoming), device)
            assertFalse(RoutineStore.CODES_KEY in result.values)
            assertTrue("r1" in result.skipped)
        }
    }

    private fun list(url: String) = RoutineFixtures.servers(RoutineFixtures.server(url))

    @Test
    fun anOldImport_dropsADeviceCodeThatTheNewSettingsWouldSendElsewhere() {
        val lock = RoutineFixtures.routine("r1", "other").let { r -> r.copy(actions = listOf(r.actions[0].copy(id = "a1"))) }
        val codes = RoutineCodes.write(mapOf("r1" to mapOf("a1" to RoutineCode(5, false, "s1", "Home", "1234"))))
        val device = input(emptyMap(), routines = RoutineJson.write(listOf(RoutineEntry.Ready(lock))), codes = codes)

        val moved = imported(input(nfc(entry("")), serverList = list("elsewhere.example")), device)
        assertFalse("1234" in moved.values.getValue(RoutineStore.CODES_KEY))
        assertFalse(routines(moved).first().enabled)
        assertEquals(LostCodes.ADDRESS_CHANGED, moved.lostCodes)

        val unread = imported(input(nfc(entry("")), serverList = "broken"), device)
        assertFalse("1234" in unread.values.getValue(RoutineStore.CODES_KEY))
        assertEquals(LostCodes.SERVERS_UNREADABLE, unread.lostCodes)

        // the same address, and a file that brings no settings at all, keep it
        for (serverList in listOf(RoutineFixtures.servers(), null)) {
            val kept = imported(input(nfc(entry("")), serverList = serverList), device)
            assertEquals(null, kept.lostCodes)
            assertFalse(RoutineStore.CODES_KEY in kept.values)
        }
    }

    @Test
    fun anOldImport_switchesOffAGuardedRoutineWhoseServerMoves() {
        val lock = RoutineFixtures.routine("r1", "other").let { r ->
            r.copy(actions = listOf(r.actions[0].copy(id = "a1", allowGuarded = true)))
        }
        val device = input(emptyMap(), routines = RoutineJson.write(listOf(RoutineEntry.Ready(lock))))
        val moved = imported(input(nfc(entry("")), serverList = list("elsewhere.example")), device)
        assertTrue(moved.guardedOff)
        assertFalse(routines(moved).first().enabled)
        assertTrue(routines(moved).first().actions.single().unconfirmed)
        val kept = imported(input(nfc(entry("")), serverList = RoutineFixtures.servers()), device)
        assertFalse(kept.guardedOff)
        assertTrue(routines(kept).first().enabled)
    }

    @Test
    fun anOldImport_takesACodeOfTheFileOnlyForTheAddressOfTheFile() {
        val export = input(nfc(entry("", password = "s3cr3t-9")), serverList = null)
        val result = imported(export)
        assertFalse(RoutineStore.CODES_KEY in result.values)
        assertEquals(LostCodes.SERVERS_UNREADABLE, result.lostCodes)
        assertFalse(routines(result).single().enabled)
    }

    @Test
    fun anOldImport_waitsForRoutinesItCannotRead() {
        val result = RoutineMigration.importOld(input(), input(emptyMap(), routines = "broken{"))
        assertEquals(MigrationWait.ROUTINES_UNREADABLE, (result as MigrationResult.Wait).reason)
    }
}
