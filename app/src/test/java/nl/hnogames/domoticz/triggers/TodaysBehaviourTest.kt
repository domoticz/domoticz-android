package nl.hnogames.domoticz.triggers

import com.google.gson.Gson
import com.google.gson.JsonParser
import nl.hnogames.domoticz.containers.BeaconInfo
import nl.hnogames.domoticz.containers.BluetoothInfo
import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.containers.NFCInfo
import nl.hnogames.domoticz.containers.QRCodeInfo
import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.containers.WifiInfo
import nl.hnogames.domoticz.speech.SpeechAction
import nl.hnogames.domoticz.speech.SpeechMatch
import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.triggers.routine.ClaimState
import nl.hnogames.domoticz.triggers.routine.FiringPath
import nl.hnogames.domoticz.triggers.routine.MigrationInput
import nl.hnogames.domoticz.triggers.routine.MigrationResult
import nl.hnogames.domoticz.triggers.routine.Observed
import nl.hnogames.domoticz.triggers.routine.Routine
import nl.hnogames.domoticz.triggers.routine.RoutineCodes
import nl.hnogames.domoticz.triggers.routine.RoutineCommand
import nl.hnogames.domoticz.triggers.routine.WifiMemories
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures
import nl.hnogames.domoticz.triggers.routine.RoutineMigration
import nl.hnogames.domoticz.triggers.routine.RoutineStore
import nl.hnogames.domoticz.triggers.routine.StartIndex
import nl.hnogames.domoticz.triggers.routine.StartSources
import nl.hnogames.domoticz.triggers.routine.StarterMatch
import nl.hnogames.domoticz.triggers.routine.RoutineClaims
import nl.hnogames.domoticz.triggers.routine.RoutineEntry
import nl.hnogames.domoticz.triggers.routine.RoutineJson
import nl.hnogames.domoticz.triggers.routine.RoutineList
import nl.hnogames.domoticz.triggers.routine.StoredClaims
import nl.hnogames.domoticz.ui.triggers.TriggerAddQr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * What the stored data of today means: fixtures of all trigger lists, the claims and version 1 routines. The move to
 * routines has to keep these answers.
 */
class TodaysBehaviourTest {
    private fun fixture(name: String): String =
        javaClass.getResourceAsStream("/triggers/$name.json")!!.bufferedReader().use { it.readText() }

    private val prefs = object : TriggerPrefs {
        override fun getString(key: String): String = fixture(key)
        override fun putString(key: String, value: String) = error("reading must not write")
    }
    private val store = TriggerStore(prefs, Gson())

    @Test
    fun everyList_loadsAndIsWrittenBackUnchanged() {
        for (kind in TriggerKind.values()) {
            val items = store.load<Any>(kind)
            assertTrue(kind.name, items.isNotEmpty())
            val raw = fixture(kind.prefKey)
            assertEquals(
                kind.name,
                JsonParser.parseString(raw),
                JsonParser.parseString(TriggerJson.serialize(Gson(), items, raw, kind)),
            )
        }
    }

    @Test
    fun nfc_lastEntryWins_evenWhenItIsOff() {
        val tags = store.load<NFCInfo>(TriggerKind.NFC)
        val tag = TriggerMatch.nfc(tags, "04A1")!!
        assertEquals("New", tag.name)
        assertEquals("0000", tag.switchPassword)
        assertNull(TriggerMatch.nfc(tags, "04B2"))
        assertNull(TriggerMatch.nfc(tags, "FFFF"))
    }

    @Test
    fun qr_lastEntryWins() {
        val codes = store.load<QRCodeInfo>(TriggerKind.QR)
        assertEquals("New", codes[TriggerAddQr.find(codes.map { it.id }, "qr-1")].name)
    }

    @Test
    fun wifi_lastEntryWins_evenWhenItIsOff() {
        val networks = store.load<WifiInfo>(TriggerKind.WIFI)
        val facts = networks.map { WifiFacts(it.ssid, it.isEnabled) }
        assertEquals(facts[1], WifiTransition.match(facts, "HomeNet"))
    }

    @Test
    fun bluetooth_addressBeatsName_thenLastWins() {
        val devices = store.load<BluetoothInfo>(TriggerKind.BLUETOOTH)
        assertEquals("Bound new", BluetoothMatch.find(devices, "00:11:22:33:44:55", "Car")!!.name)
        assertEquals("By name", BluetoothMatch.find(devices, "66:77:88:99:AA:BB", "Car")!!.name)
    }

    @Test
    fun beacon_firstByNameWins_evenWhenItIsOff() {
        val beacons = store.load<BeaconInfo>(TriggerKind.BEACON)
        val found = TriggerMatch.beacon(beacons, "Hall")!!
        assertEquals("uuid-a", found.id)
        assertEquals(false, found.isEnabled)
        assertNull(TriggerMatch.beacon(beacons, "Attic"))
    }

    @Test
    fun place_firstByRequestIdWins_evenWhenItIsOff() {
        val places = store.load<LocationInfo>(TriggerKind.GEOFENCE)
        assertEquals("First", TriggerMatch.place(places, 7)!!.name)
        assertNull(TriggerMatch.place(places, 8))
    }

    @Test
    fun speech_firstEnabledEntryWins_onPhraseOrName() {
        val commands = store.load<SpeechInfo>(TriggerKind.SPEECH)
        val matcher = SpeechMatcher("on", "off", Locale.ENGLISH)
        val byPhrase = matcher.match(listOf("lights off"), commands) as SpeechMatch.Matched
        assertEquals(2, byPhrase.info.switchIdx)
        assertEquals(SpeechAction.OFF, byPhrase.action)
        val byName = matcher.match(listOf("yard"), commands) as SpeechMatch.Matched
        assertEquals("10", byName.info.value)
        assertEquals(SpeechAction.TOGGLE, byName.action)
    }

    /** What one event sends: device or scene, its value and code. */
    private data class Command(val idx: Int, val scene: Boolean, val value: String?, val code: String)

    private val normalize = SpeechMatcher("on", "off", Locale.ENGLISH)::normalize

    private inline fun <reified T> list(kind: TriggerKind): ArrayList<T> = ArrayList(store.load<T>(kind))

    private val lists by lazy {
        StartIndex(object : StartSources {
            override fun nfc() = list<NFCInfo>(TriggerKind.NFC)
            override fun qr() = list<QRCodeInfo>(TriggerKind.QR)
            override fun wifi() = list<WifiInfo>(TriggerKind.WIFI)
            override fun bluetooth() = list<BluetoothInfo>(TriggerKind.BLUETOOTH)
            override fun beacons() = list<BeaconInfo>(TriggerKind.BEACON)
            override fun places() = list<LocationInfo>(TriggerKind.GEOFENCE)
            override fun speech() = list<SpeechInfo>(TriggerKind.SPEECH)
            override fun routines() = emptyList<Routine>()
        })
    }

    private val converted by lazy {
        val input = MigrationInput(
            TriggerKind.values().associateWith { fixture(it.prefKey) }, null, null, null, emptyMap(), emptyMap(),
            TriggerMigration.Server("server-1", "Home"), normalize, RoutineFixtures.servers(),
        )
        (RoutineMigration.migrate(input) as MigrationResult.Done).values
    }

    private fun command(idx: Int, scene: Boolean, value: String?, code: String?) =
        Command(idx, scene, value?.ifEmpty { null }, code.orEmpty()).takeIf { idx > 0 }

    private fun routineCommands(observed: Observed, event: TriggerEvent): List<Command> {
        val routines = (RoutineJson.read(converted[RoutineStore.KEY]) as RoutineList.Ok).entries
            .map { (it as RoutineEntry.Ready).routine }
        val codes = RoutineCodes.read(converted[RoutineStore.CODES_KEY]).orEmpty()
        return StarterMatch.hits(routines, observed, event, normalize).flatMap { hit ->
            routines.first { it.id == hit.routineId }.actions.mapNotNull {
                command(it.idx, it.isSceneOrGroup, it.levelName, codes[hit.routineId]?.get(it.id)?.code)
            }
        }
    }

    /** The same event in both states of the switch. */
    private fun same(expected: Command?, observed: Observed, event: TriggerEvent, listed: () -> Command?) {
        for (ownStarters in listOf(false, true)) {
            assertEquals(
                "$observed, own starters $ownStarters", listOfNotNull(expected),
                FiringPath.pick(ownStarters, { routineCommands(observed, event) }, { listOfNotNull(listed()) }),
            )
        }
    }

    @Test
    fun nfc_sameCommandInBothStates() {
        for ((tag, expected) in listOf("04A1" to Command(2, false, null, "0000"), "04B2" to null, "FFFF" to null)) {
            same(expected, Observed.Source(TriggerKind.NFC, tag), TriggerEvent.FIRE) {
                lists.nfc(tag)?.let { command(it.switchIdx, it.isSceneOrGroup, it.value, it.switchPassword) }
            }
        }
    }

    @Test
    fun qr_sameCommandInBothStates() {
        for ((code, expected) in listOf("qr-1" to Command(2, false, "20", ""), "qr-2" to Command(5, true, null, ""))) {
            same(expected, Observed.Source(TriggerKind.QR, code), TriggerEvent.FIRE) {
                lists.qr(code)?.takeIf { it.isEnabled }
                    ?.let { command(it.switchIdx, it.isSceneOrGroup, it.value, it.switchPassword) }
            }
        }
    }

    @Test
    fun wifi_sameCommandInBothStates() {
        for (ssid in listOf("HomeNet", "Office")) {
            same(null, Observed.Source(TriggerKind.WIFI, ssid), TriggerEvent.CONNECT) {
                lists.wifi(ssid, null)?.takeIf { it.plan.primary == WifiPrimary.CURRENT_ON }?.current
                    ?.let { command(it.switchIdx, it.isSceneOrGroup, it.value, it.switchPassword) }
            }
        }
    }

    @Test
    fun bluetooth_sameCommandInBothStates() {
        for (address in listOf("00:11:22:33:44:55", "66:77:88:99:AA:BB")) {
            val found = lists.bluetooth(address, "Car")!!
            val expected = command(found.switchIdx, found.isSceneOrGroup, found.value, found.switchPassword)
            same(expected, Observed.Bluetooth(address, "Car"), TriggerEvent.CONNECT) {
                lists.bluetooth(address, "Car")?.let { command(it.switchIdx, it.isSceneOrGroup, it.value, it.switchPassword) }
            }
        }
    }

    @Test
    fun beacon_onlyTheSecondOfTheSameNameDiffers_itStaysOff() {
        // today the first entry of the name acts even when it is off; a routine that is off starts nothing
        assertEquals(1, lists.beacon("Hall")!!.switchIdx)
        assertEquals(emptyList<Command>(), routineCommands(Observed.Beacon("Hall"), TriggerEvent.ENTER))
        same(null, Observed.Beacon("Attic"), TriggerEvent.ENTER) {
            lists.beacon("Attic")?.let { command(it.switchIdx, it.isSceneOrGroup, it.value, it.switchPassword) }
        }
    }

    @Test
    fun place_sameCommandInBothStates() {
        for (id in listOf(7, 8)) {
            same(null, Observed.Source(TriggerKind.GEOFENCE, id.toString()), TriggerEvent.ENTER) {
                lists.place(id)?.let { command(it.switchIdx, it.isSceneOrGroup, it.value, it.switchPassword) }
            }
        }
    }

    @Test
    fun speech_sameCommandInBothStates() {
        val matcher = SpeechMatcher("on", "off", Locale.ENGLISH)
        for ((said, expected) in listOf("lights" to Command(2, false, null, "0000"), "garden" to Command(3, false, "10", ""))) {
            same(expected, Observed.Speech(said), TriggerEvent.FIRE) {
                (matcher.match(listOf(said), lists.phrases().orEmpty()) as? SpeechMatch.Matched)?.info
                    ?.let { command(it.switchIdx, it.isSceneOrGroup, it.value, it.switchPassword) }
            }
        }
    }

    /*
     * The fixtures above have no command for a network, a place or the beacon "Attic". These lists have one for every
     * event of them, also for leaving, so the two ways are compared on something that is sent.
     */

    private val networks = listOf(
        """{"enabled":true,"name":"Home net","ssid":"home","switchIdx":11,"switchName":"Lamp","switchPassword":"12",
           "isSceneOrGroup":false,"serverId":"server-1","serverName":"Home"}""",
    )
    private val beacons = listOf(
        """{"enabled":true,"id":"2f234454-cf6d-4a0f-adf2-f4911ba9ffa6","name":"Door","major":1,"minor":2,"switchIdx":12,
           "switchName":"Lamp","switchPassword":"","isSceneOrGroup":false,"serverId":"server-1","serverName":"Home"}""",
    )
    private val places = listOf(
        """{"name":"House","latLng":{"latitude":52.0,"longitude":5.0},"id":9,"radius":400,"enabled":true,"switchIdx":13,
           "switchName":"Lamp","switchPassword":"","isSceneOrGroup":false,"serverId":"server-1","serverName":"Home"}""",
    )

    private val sent by lazy {
        val raw = mapOf(TriggerKind.WIFI to networks, TriggerKind.BEACON to beacons, TriggerKind.GEOFENCE to places)
        val input = MigrationInput(
            raw.mapValues { it.value.toString() }, null, null, null, emptyMap(), emptyMap(),
            TriggerMigration.Server("server-1", "Home"), normalize, RoutineFixtures.servers(),
        )
        val values = (RoutineMigration.migrate(input) as MigrationResult.Done).values
        val routines = (RoutineJson.read(values[RoutineStore.KEY]) as RoutineList.Ok).entries
            .map { (it as RoutineEntry.Ready).routine }
        routines to RoutineCodes.read(values[RoutineStore.CODES_KEY]).orEmpty()
    }

    private inline fun <reified T> parse(raw: List<String>) = ArrayList(raw.map { Gson().fromJson(it, T::class.java) })

    private val commanding by lazy {
        StartIndex(object : StartSources {
            override fun nfc() = null
            override fun qr() = null
            override fun wifi() = parse<WifiInfo>(networks)
            override fun bluetooth() = null
            override fun beacons() = parse<BeaconInfo>(this@TodaysBehaviourTest.beacons)
            override fun places() = parse<LocationInfo>(this@TodaysBehaviourTest.places)
            override fun speech() = null
            override fun routines() = emptyList<Routine>()
        })
    }

    /** What the run of [observed] sends: each action follows the event, as the entry did. */
    private fun started(observed: Observed, event: TriggerEvent): List<Command> {
        val (routines, codes) = sent
        return StarterMatch.hits(routines, observed, event, normalize).flatMap { hit ->
            routines.first { it.id == hit.routineId }.actions.map {
                assertTrue(it.exact && !it.unconfirmed && it.command == RoutineCommand.FOLLOW_TRIGGER)
                Command(it.idx, it.isSceneOrGroup, it.levelName?.ifEmpty { null }, codes[hit.routineId]?.get(it.id)?.code.orEmpty())
            }
        }
    }

    @Test
    fun beacon_enterAndExitSendTheSameCommand() {
        for (event in listOf(TriggerEvent.ENTER, TriggerEvent.EXIT)) {
            val listed = commanding.beacon("Door")!!
            val expected = Command(12, false, null, "")
            assertEquals(expected, command(listed.switchIdx, listed.isSceneOrGroup, listed.value, listed.switchPassword))
            assertEquals(event.name, listOf(expected), started(Observed.Beacon("Door"), event))
        }
    }

    @Test
    fun place_enterAndExitSendTheSameCommand() {
        for (event in listOf(TriggerEvent.ENTER, TriggerEvent.EXIT)) {
            val listed = commanding.place(9)!!
            val expected = Command(13, false, null, "")
            assertEquals(expected, command(listed.switchIdx, listed.isSceneOrGroup, listed.value, listed.switchPassword))
            assertEquals(event.name, listOf(expected), started(Observed.Source(TriggerKind.GEOFENCE, "9"), event))
        }
    }

    @Test
    fun wifi_joiningAndLeavingSendTheSameCommandOnce() {
        val lamp = Command(11, false, null, "12")
        val (routines, codes) = sent

        val joined = commanding.wifi("home", null)!!
        assertEquals(WifiPrimary.CURRENT_ON, joined.plan.primary)
        assertEquals(lamp, joined.current!!.let { command(it.switchIdx, it.isSceneOrGroup, it.value, it.switchPassword) })
        val join = WifiMemories.change(routines, codes, "home", null, "server-1", "Home")
        assertEquals("home", join.join)
        assertEquals(listOf(lamp), started(Observed.Source(TriggerKind.WIFI, join.join!!), TriggerEvent.CONNECT))

        val left = commanding.wifi("elsewhere", joined.newLast)!!
        assertEquals(WifiPrimary.PREVIOUS_OFF, left.plan.primary)
        assertEquals(lamp, left.previous!!.let { command(it.switchIdx, it.isSceneOrGroup, it.value, it.switchPassword) })
        val leave = WifiMemories.change(routines, codes, "elsewhere", join.next, "server-1", "Home")
        assertEquals("home", leave.leave)
        // the routine sends it, the memory does not send it again
        assertEquals(listOf(lamp), started(Observed.Source(TriggerKind.WIFI, leave.leave!!), TriggerEvent.DISCONNECT))
        assertEquals(emptyList<Any>(), leave.off)
    }

    @Test
    fun noServerAndNoDevice_areKeptAsStored() {
        val office = store.load<WifiInfo>(TriggerKind.WIFI).last()
        assertEquals(0, office.switchIdx)
        assertNull(office.serverId)
        assertNull(office.serverName)
    }

    @Test
    fun version1RoutinesAndClaims_areRead() {
        val routines = RoutineJson.read(fixture("routines_v1")) as RoutineList.Ok
        val ready = routines.entries.map { (it as RoutineEntry.Ready).routine }
        assertEquals(listOf(true, false), ready.map { it.enabled })
        assertEquals(4, ready[0].checks.size)
        assertEquals(
            JsonParser.parseString(fixture("routines_v1")),
            JsonParser.parseString(RoutineJson.write(routines.entries, routines.extra)),
        )

        val claims = RoutineClaims.read(fixture("routine_claims")) as StoredClaims.Ok
        assertEquals(5, claims.claims.size)
        assertEquals(ClaimState.CLAIMED, RoutineClaims.state(routines, claims, TriggerKind.NFC, "04A1"))
        assertEquals(ClaimState.CLAIMED, RoutineClaims.state(routines, claims, TriggerKind.QR, "qr-1"))
        assertEquals(ClaimState.FREE, RoutineClaims.state(routines, claims, TriggerKind.QR, "qr-2"))
    }
}
