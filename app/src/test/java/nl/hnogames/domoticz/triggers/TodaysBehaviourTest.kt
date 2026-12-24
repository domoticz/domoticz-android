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
