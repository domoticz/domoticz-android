package nl.hnogames.domoticz.routines

import com.google.gson.Gson
import com.google.gson.JsonParser
import nl.hnogames.domoticz.containers.BluetoothInfo
import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.containers.WifiInfo
import nl.hnogames.domoticz.speech.SpeechAction
import nl.hnogames.domoticz.speech.SpeechMatch
import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.routines.engine.ClaimState
import nl.hnogames.domoticz.routines.engine.MigrationInput
import nl.hnogames.domoticz.routines.engine.MigrationResult
import nl.hnogames.domoticz.routines.engine.Observed
import nl.hnogames.domoticz.routines.engine.OldLists
import nl.hnogames.domoticz.routines.engine.RoutineCodes
import nl.hnogames.domoticz.routines.engine.RoutineCommand
import nl.hnogames.domoticz.routines.engine.WifiMemories
import nl.hnogames.domoticz.routines.engine.RoutineFixtures
import nl.hnogames.domoticz.routines.engine.RoutineMigration
import nl.hnogames.domoticz.routines.engine.RoutineStore
import nl.hnogames.domoticz.routines.engine.StarterMatch
import nl.hnogames.domoticz.routines.engine.RoutineClaims
import nl.hnogames.domoticz.routines.engine.RoutineEntry
import nl.hnogames.domoticz.routines.engine.RoutineJson
import nl.hnogames.domoticz.routines.engine.RoutineList
import nl.hnogames.domoticz.routines.engine.StoredClaims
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

    @Suppress("UNCHECKED_CAST")
    private fun <T> load(kind: StarterKind): List<T> =
        (TriggerJson.parse(Gson(), fixture(kind.prefKey), kind.dtoClass) as TriggerJson.Parsed.Ok).items as List<T>

    @Test
    fun everyList_loads() {
        for (kind in StarterKind.values()) {
            assertTrue(kind.name, load<Any>(kind).isNotEmpty())
        }
    }

    @Test
    fun bluetooth_addressBeatsName_thenLastWins() {
        val devices = load<BluetoothInfo>(StarterKind.BLUETOOTH)
        assertEquals("Bound new", BluetoothMatch.find(devices, "00:11:22:33:44:55", "Car")!!.name)
        assertEquals("By name", BluetoothMatch.find(devices, "66:77:88:99:AA:BB", "Car")!!.name)
    }

    @Test
    fun speech_firstEnabledEntryWins_onPhraseOrName() {
        val commands = load<SpeechInfo>(StarterKind.SPEECH)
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

    private inline fun <reified T> list(kind: StarterKind): ArrayList<T> = ArrayList(load<T>(kind))

    private val lists by lazy {
        OldLists(
            nfc = list(StarterKind.NFC), qr = list(StarterKind.QR), wifi = list(StarterKind.WIFI),
            bluetooth = list(StarterKind.BLUETOOTH), beacons = list(StarterKind.BEACON),
            places = list(StarterKind.GEOFENCE), speech = list(StarterKind.SPEECH),
        )
    }

    private val converted by lazy {
        val input = MigrationInput(
            StarterKind.values().associateWith { fixture(it.prefKey) }, null, null, null, emptyMap(), emptyMap(),
            TriggerMigration.Server("server-1", "Home"), normalize, RoutineFixtures.servers(),
        )
        (RoutineMigration.migrate(input) as MigrationResult.Done).values
    }

    private fun command(idx: Int, scene: Boolean, value: String?, code: String?) =
        Command(idx, scene, value?.ifEmpty { null }, code.orEmpty()).takeIf { idx > 0 }

    private fun routineCommands(observed: Observed, event: StarterEvent): List<Command> {
        val routines = (RoutineJson.read(converted[RoutineStore.KEY]) as RoutineList.Ok).entries
            .map { (it as RoutineEntry.Ready).routine }
        val codes = RoutineCodes.read(converted[RoutineStore.CODES_KEY]).orEmpty()
        return StarterMatch.hits(routines, observed, event, normalize).flatMap { hit ->
            routines.first { it.id == hit.routineId }.actions.mapNotNull {
                command(it.idx, it.isSceneOrGroup, it.levelName, codes[hit.routineId]?.get(it.id)?.code)
            }
        }
    }

    /** The routine sends [expected], which is what the list did. */
    private fun same(expected: Command?, observed: Observed, event: StarterEvent, listed: () -> Command?) {
        assertEquals("$observed, routine", listOfNotNull(expected), routineCommands(observed, event))
        assertEquals("$observed, list", expected, listed())
    }

    @Test
    fun nfc_theRoutineSendsWhatTheListDid() {
        for ((tag, expected) in listOf("04A1" to Command(2, false, null, "0000"), "04B2" to null, "FFFF" to null)) {
            same(expected, Observed.Source(StarterKind.NFC, tag), StarterEvent.FIRE) {
                lists.nfc(tag)?.let { command(it.switchIdx, it.isSceneOrGroup, it.value, it.switchPassword) }
            }
        }
    }

    @Test
    fun qr_theRoutineSendsWhatTheListDid() {
        for ((code, expected) in listOf("qr-1" to Command(2, false, "20", ""), "qr-2" to Command(5, true, null, ""))) {
            same(expected, Observed.Source(StarterKind.QR, code), StarterEvent.FIRE) {
                lists.qr(code)?.takeIf { it.isEnabled }
                    ?.let { command(it.switchIdx, it.isSceneOrGroup, it.value, it.switchPassword) }
            }
        }
    }

    @Test
    fun wifi_theRoutineSendsWhatTheListDid() {
        for (ssid in listOf("HomeNet", "Office")) {
            same(null, Observed.Source(StarterKind.WIFI, ssid), StarterEvent.CONNECT) {
                lists.wifi(ssid, null)?.takeIf { it.plan.primary == WifiPrimary.CURRENT_ON }?.current
                    ?.let { command(it.switchIdx, it.isSceneOrGroup, it.value, it.switchPassword) }
            }
        }
    }

    @Test
    fun bluetooth_theRoutineSendsWhatTheListDid() {
        for (address in listOf("00:11:22:33:44:55", "66:77:88:99:AA:BB")) {
            val found = lists.bluetooth(address, "Car")!!
            val expected = command(found.switchIdx, found.isSceneOrGroup, found.value, found.switchPassword)
            same(expected, Observed.Bluetooth(address, "Car"), StarterEvent.CONNECT) {
                lists.bluetooth(address, "Car")?.let { command(it.switchIdx, it.isSceneOrGroup, it.value, it.switchPassword) }
            }
        }
    }

    @Test
    fun beacon_onlyTheSecondOfTheSameNameDiffers_itStaysOff() {
        // today the first entry of the name acts even when it is off; a routine that is off starts nothing
        assertEquals(1, lists.beacon("Hall")!!.switchIdx)
        assertEquals(emptyList<Command>(), routineCommands(Observed.Beacon("Hall"), StarterEvent.ENTER))
        same(null, Observed.Beacon("Attic"), StarterEvent.ENTER) {
            lists.beacon("Attic")?.let { command(it.switchIdx, it.isSceneOrGroup, it.value, it.switchPassword) }
        }
    }

    @Test
    fun place_theRoutineSendsWhatTheListDid() {
        for (id in listOf(7, 8)) {
            same(null, Observed.Source(StarterKind.GEOFENCE, id.toString()), StarterEvent.ENTER) {
                lists.place(id)?.let { command(it.switchIdx, it.isSceneOrGroup, it.value, it.switchPassword) }
            }
        }
    }

    @Test
    fun speech_theRoutineSendsWhatTheListDid() {
        val matcher = SpeechMatcher("on", "off", Locale.ENGLISH)
        for ((said, expected) in listOf("lights" to Command(2, false, null, "0000"), "garden" to Command(3, false, "10", ""))) {
            same(expected, Observed.Speech(said), StarterEvent.FIRE) {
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
        val raw = mapOf(StarterKind.WIFI to networks, StarterKind.BEACON to beacons, StarterKind.GEOFENCE to places)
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
        OldLists(wifi = parse(networks), beacons = parse(beacons), places = parse(places))
    }

    /** What the run of [observed] sends: each action follows the event, as the entry did. */
    private fun started(observed: Observed, event: StarterEvent): List<Command> {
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
        for (event in listOf(StarterEvent.ENTER, StarterEvent.EXIT)) {
            val listed = commanding.beacon("Door")!!
            val expected = Command(12, false, null, "")
            assertEquals(expected, command(listed.switchIdx, listed.isSceneOrGroup, listed.value, listed.switchPassword))
            assertEquals(event.name, listOf(expected), started(Observed.Beacon("Door"), event))
        }
    }

    @Test
    fun place_enterAndExitSendTheSameCommand() {
        for (event in listOf(StarterEvent.ENTER, StarterEvent.EXIT)) {
            val listed = commanding.place(9)!!
            val expected = Command(13, false, null, "")
            assertEquals(expected, command(listed.switchIdx, listed.isSceneOrGroup, listed.value, listed.switchPassword))
            assertEquals(event.name, listOf(expected), started(Observed.Source(StarterKind.GEOFENCE, "9"), event))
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
        assertEquals(listOf(lamp), started(Observed.Source(StarterKind.WIFI, join.join!!), StarterEvent.CONNECT))

        val left = commanding.wifi("elsewhere", joined.newLast)!!
        assertEquals(WifiPrimary.PREVIOUS_OFF, left.plan.primary)
        assertEquals(lamp, left.previous!!.let { command(it.switchIdx, it.isSceneOrGroup, it.value, it.switchPassword) })
        val leave = WifiMemories.change(routines, codes, "elsewhere", join.next, "server-1", "Home")
        assertEquals("home", leave.leave)
        // the routine sends it, the memory does not send it again
        assertEquals(listOf(lamp), started(Observed.Source(StarterKind.WIFI, leave.leave!!), StarterEvent.DISCONNECT))
        assertEquals(emptyList<Any>(), leave.off)
    }

    @Test
    fun noServerAndNoDevice_areKeptAsStored() {
        val office = load<WifiInfo>(StarterKind.WIFI).last()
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
        assertEquals(ClaimState.CLAIMED, RoutineClaims.state(routines, claims, StarterKind.NFC, "04A1"))
        assertEquals(ClaimState.CLAIMED, RoutineClaims.state(routines, claims, StarterKind.QR, "qr-1"))
        assertEquals(ClaimState.FREE, RoutineClaims.state(routines, claims, StarterKind.QR, "qr-2"))
    }
}
