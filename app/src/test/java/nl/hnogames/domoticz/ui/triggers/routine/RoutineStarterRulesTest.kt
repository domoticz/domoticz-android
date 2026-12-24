package nl.hnogames.domoticz.ui.triggers.routine

import com.google.android.gms.maps.model.LatLng
import com.google.gson.JsonObject
import nl.hnogames.domoticz.containers.BeaconInfo
import nl.hnogames.domoticz.containers.BluetoothInfo
import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.containers.NFCInfo
import nl.hnogames.domoticz.containers.QRCodeInfo
import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.containers.WifiInfo
import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.FakeRoutinePrefs
import nl.hnogames.domoticz.triggers.routine.Routine
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures
import nl.hnogames.domoticz.triggers.routine.RoutineMigration
import nl.hnogames.domoticz.triggers.routine.RoutineSave
import nl.hnogames.domoticz.triggers.routine.RoutineStore
import nl.hnogames.domoticz.triggers.routine.RoutineTrigger
import nl.hnogames.domoticz.triggers.routine.RoutineEntry
import nl.hnogames.domoticz.triggers.routine.RoutineProblem
import nl.hnogames.domoticz.triggers.routine.RoutineSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class RoutineStarterRulesTest {
    private val normalize = SpeechMatcher("on", "off", Locale.US)::normalize

    private fun captured(kind: TriggerKind, entry: Any) = RoutineMigration.starters(kind, entry, emptySet(), normalize)

    private fun routine(id: String, vararg starters: RoutineTrigger) =
        RoutineFixtures.routine(id, "x").copy(name = "Name $id", triggers = starters.toList())

    private fun starter(kind: TriggerKind, source: String, data: Pair<String, String>? = null) = RoutineTrigger(
        kind, source, TriggerEvent.FIRE, name = "S",
        data = data?.let { JsonObject().apply { addProperty(it.first, it.second) } },
    )

    @Test
    fun aCapturedEntry_becomesAStarterPerEvent_andKeepsNoPasscode() {
        val arriveAndLeave = listOf(TriggerEvent.CONNECT, TriggerEvent.DISCONNECT)
        val inAndOut = listOf(TriggerEvent.ENTER, TriggerEvent.EXIT)
        val nfc = captured(TriggerKind.NFC, NFCInfo().apply { id = "04A1"; name = "Door"; switchPassword = "s3cr3t" })
        assertEquals("04A1", nfc.single().source)
        assertEquals("Door", nfc.single().name)
        assertNull(nfc.single().data)
        assertEquals("qr", captured(TriggerKind.QR, QRCodeInfo().apply { id = "qr" }).single().source)

        val wifi = captured(TriggerKind.WIFI, WifiInfo().apply { ssid = "Home"; switchPassword = "s3cr3t" })
        assertEquals(arriveAndLeave, wifi.map { it.event })
        assertEquals("Home", wifi[0].data!!.get("ssid").asString)
        val bluetooth = captured(TriggerKind.BLUETOOTH, BluetoothInfo().apply { id = "AA:BB:CC:DD:EE:FF"; name = "Car" })
        assertEquals(arriveAndLeave, bluetooth.map { it.event })
        assertEquals("AA:BB:CC:DD:EE:FF", bluetooth[0].data!!.get("address").asString)

        val beacon = captured(TriggerKind.BEACON, BeaconInfo().apply { id = "uuid"; major = 1; minor = 2; name = "Hall" })
        assertEquals(inAndOut, beacon.map { it.event })
        assertEquals("uuid|1|2", beacon[0].source)
        assertEquals("Hall", beacon[0].data!!.get("region").asString)
        val place = captured(TriggerKind.GEOFENCE, LocationInfo(7, "Work", LatLng(52.0, 5.0), 100).apply { switchPassword = "s3cr3t" })
        assertEquals("7", place[0].source)
        assertEquals(52.0, place[0].data!!.get("latitude").asDouble, 0.0)

        val speech = captured(TriggerKind.SPEECH, SpeechInfo().apply { id = "Good  Night."; name = "sleep" })
        assertEquals("good night", speech.single().source)
        assertEquals("sleep", speech.single().data!!.get("alias").asString)

        assertFalse("s3cr3t" in (nfc + wifi + place).map { it.data.toString() + it.extra + it }.toString())
        assertTrue(captured(TriggerKind.NFC, NFCInfo()).isEmpty())
    }

    @Test
    fun copying_keepsIdNameAndData_switchedOn() {
        val off = starter(TriggerKind.WIFI, "Home", "ssid" to "Home").copy(enabled = false)
        val copy = RoutineStarterRules.copy(listOf(routine("a", off)), TriggerKind.WIFI, "Home").single()
        assertEquals(off.copy(enabled = true), copy)
        copy.data!!.addProperty("ssid", "changed")
        assertEquals("Home", off.data!!.get("ssid").asString)
        assertTrue(RoutineStarterRules.copy(emptyList(), TriggerKind.WIFI, "Home").isEmpty())
    }

    @Test
    fun unreadableRoutinesKeepTheirPlaceIdsAndRegionNames() {
        val blocked = listOf(
            RoutineEntry.Blocked(
                """{"when":[{"kind":"BEACON","source":"b1","name":"Hall","data":{"region":"Hall"}},{"kind":"GEOFENCE","source":"40"}]}""",
                RoutineProblem.NEEDS_NEWER_VERSION, "x", "X",
                listOf(RoutineSource("BEACON", "b1"), RoutineSource("GEOFENCE", "40")), false,
            )
        )
        assertEquals(41, RoutineStarterRules.newPlaceId(emptyList(), listOf(3), blocked))
        assertEquals("Hall 2", RoutineStarterRules.regionName("Hall", "b2", emptyList(), emptyList(), blocked))
        assertEquals("Hall", RoutineStarterRules.regionName("Other", "b1", emptyList(), emptyList(), blocked))
    }

    @Test
    fun newPlaceId_isAboveTheListsAndTheRoutines() {
        val routines = listOf(routine("a", starter(TriggerKind.GEOFENCE, "9")))
        assertEquals(10, RoutineStarterRules.newPlaceId(routines, listOf(3)))
        assertEquals(13, RoutineStarterRules.newPlaceId(routines, listOf(12)))
    }

    @Test
    fun aSharedPlace_thatIsChanged_getsANewId() {
        val place = starter(TriggerKind.GEOFENCE, "4", "radius" to "100")
        val moved = starter(TriggerKind.GEOFENCE, "4", "radius" to "200")
        val both = listOf(routine("a", place), routine("b", place))
        assertEquals("5", RoutineStarterRules.placeSourceAfterEdit(both, "a", moved, emptyList()))
        assertEquals("4", RoutineStarterRules.placeSourceAfterEdit(both, "a", place, emptyList()))
        assertEquals("4", RoutineStarterRules.placeSourceAfterEdit(both.take(1), "a", moved, emptyList()))
    }

    @Test
    fun regionNames_areNotSharedByTwoBeacons() {
        val routines = listOf(routine("a", starter(TriggerKind.BEACON, "u|1|1", "region" to "Hall")))
        fun name(source: String, list: List<Pair<String?, String?>> = emptyList()) =
            RoutineStarterRules.regionName("Hall", source, routines, list)
        assertEquals("Hall", name("u|1|1"))
        assertEquals("Hall 2", name("u|2|2"))
        assertEquals("Hall 3", name("u|2|2", listOf("Hall 2" to "u|3|3")))
    }

    @Test
    fun aPhraseOrAlias_belongsToOneRoutine() {
        val mine = starter(TriggerKind.SPEECH, "sleep", "alias" to "Good night")
        val routines = listOf(routine("a", mine))
        fun taken(id: String, phrase: String) =
            RoutineStarterRules.phraseTaken(routines, id, starter(TriggerKind.SPEECH, phrase), normalize)
        assertEquals("Name a", taken("b", "good night"))
        assertNull(taken("a", "good night"))
        assertNull(taken("b", "morning"))
    }

    @Test
    fun aTag_usedElsewhere_isNamed() {
        val tag = starter(TriggerKind.NFC, "04A1")
        val routines = listOf(routine("a", tag), routine("b", tag), routine("c", starter(TriggerKind.QR, "04A1")))
        assertEquals(listOf("Name b"), RoutineStarterRules.alsoUsedBy(routines, "a", tag, normalize))
    }

    @Test
    fun savingASharedStarter_isAllowedOnlyWithOwnStarters_andNeverForAPhrase() {
        val store = RoutineStore(FakeRoutinePrefs())
        fun add(r: Routine, share: Boolean) = store.saveEdited(r, null, true, shareStarters = share)
        val tag = starter(TriggerKind.NFC, "04A1")
        val phrase = starter(TriggerKind.SPEECH, "sleep")
        assertTrue(add(routine("a", tag, phrase), false) is RoutineSave.Saved)
        assertEquals(RoutineSave.SourceUsed, add(routine("b", tag), false))
        assertTrue(add(routine("b", tag), true) is RoutineSave.Saved)
        assertEquals(RoutineSave.SourceUsed, add(routine("c", phrase), true))
    }
}
