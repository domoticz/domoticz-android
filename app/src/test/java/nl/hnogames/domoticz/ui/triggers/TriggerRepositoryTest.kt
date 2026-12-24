package nl.hnogames.domoticz.ui.triggers

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.android.gms.maps.model.LatLng
import nl.hnogames.domoticz.containers.BeaconInfo
import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.containers.NFCInfo
import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerLastRun
import nl.hnogames.domoticz.triggers.TriggerOutcome
import nl.hnogames.domoticz.triggers.TriggerRunId
import nl.hnogames.domoticz.triggers.TriggerRunLog
import nl.hnogames.domoticz.triggers.TriggerRunStore
import nl.hnogames.domoticz.triggers.TriggerPrefs
import nl.hnogames.domoticz.triggers.TriggerStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class TriggerRepositoryTest {
    private val gson = Gson()
    private val events = ArrayList<String>()

    /** Raw string storage, the same way SharedPrefUtil stores the lists. */
    private val raw = HashMap<String, String>()
    private val store = TriggerStore(object : TriggerPrefs {
        override fun getString(key: String): String? = raw[key]
        override fun putString(key: String, value: String) {
            raw[key] = value
        }
    }, gson)

    private val fakePrefs = object : TriggerListPrefs {
        @Suppress("UNCHECKED_CAST")
        override fun <T : Any> load(kind: TriggerKind): List<T>? = if (store.contains(kind)) store.load<T>(kind) else null
        override fun <T : Any> save(kind: TriggerKind, list: List<T>, carried: List<JsonObject>) {
            events.add("save ${kind.name}")
            store.save(kind, list, carried)
        }

        override fun rawEntries(kind: TriggerKind): List<JsonObject> = store.rawEntries(kind)
    }

    private val effects = object : TriggerSideEffects {
        override fun beforeSave(kind: TriggerKind) { events.add("before ${kind.name}") }
        override fun afterSave(kind: TriggerKind) { events.add("after ${kind.name}") }
        override fun masterChanged(kind: TriggerKind, on: Boolean) { events.add("master ${kind.name} $on") }
    }

    private val runMap = HashMap<String, String>()
    private val runLog = TriggerRunLog(object : TriggerRunStore {
        override fun get(key: String): String? = runMap[key]
        override fun put(key: String, value: String) {
            runMap[key] = value
        }
        override fun remove(key: String) {
            runMap.remove(key)
        }
    })

    private val repo = TriggerRepository(fakePrefs, effects, { emptyList() }, { null }, runLog)

    @Test
    fun closedListsShowAsEmpty_andAreNeverWritten() {
        seed(TriggerKind.NFC, """{"id":"a","name":"A"}""")
        val before = raw[TriggerKind.NFC.prefKey]
        val closed = TriggerRepository(fakePrefs, effects, { emptyList() }, { null }, runLog, listsClosed = true)
        assertTrue(closed.rows(TriggerKind.NFC).isEmpty())
        assertNull(closed.add(TriggerKind.NFC, NFCInfo().also { it.id = "b" }))
        assertEquals(before, raw[TriggerKind.NFC.prefKey])
        assertTrue(events.isEmpty())
    }

    private fun seed(kind: TriggerKind, vararg json: String) {
        raw[kind.prefKey] = "[" + json.joinToString(",") + "]"
    }

    private fun stored(kind: TriggerKind) = JsonParser.parseString(raw[kind.prefKey]!!).asJsonArray

    private val nfcA = """{"id":"a","name":"A","switchIdx":1,"futureField":"keep-a"}"""
    private val nfcB = """{"id":"b","name":"B","switchIdx":2,"futureField":{"x":1}}"""
    private val nfcC = """{"id":"c","name":"C","switchIdx":3}"""

    @Test fun addKeepsUnknownFields() {
        seed(TriggerKind.NFC, nfcA, nfcB)
        repo.add(TriggerKind.NFC, NFCInfo().apply { id = "z"; name = "Z" })
        val arr = stored(TriggerKind.NFC)
        assertEquals(listOf("a", "b", "z"), arr.map { it.asJsonObject["id"].asString })
        assertEquals("keep-a", arr[0].asJsonObject["futureField"].asString)
        assertEquals(1, arr[1].asJsonObject["futureField"].asJsonObject["x"].asInt)
    }

    @Test fun everyWriteRunsEffectsAroundTheSave() {
        repo.add(TriggerKind.BEACON, BeaconInfo().apply { id = "u"; name = "Door" })
        assertEquals(listOf("before BEACON", "save BEACON", "after BEACON"), events)
    }

    @Test fun rowsMapStoredEntries() {
        seed(TriggerKind.NFC, nfcA, nfcB)
        val rows = repo.rows(TriggerKind.NFC)
        assertEquals(listOf("A", "B"), rows.map { it.draft.name })
        assertNotNull(repo.draft(TriggerKind.NFC, TriggerKey("a")))
        assertNull(repo.draft(TriggerKind.NFC, TriggerKey("q")))
        assertTrue(repo.rows(TriggerKind.WIFI).isEmpty())
    }

    @Test fun addForgetsTheLastRunOfAnOlderEntryWithTheSameId() {
        seed(TriggerKind.NFC, nfcA, nfcB)
        val run = TriggerLastRun(5, TriggerEvent.FIRE, TriggerOutcome.SENT)
        runLog.record(TriggerKind.NFC, "b", run)
        repo.add(TriggerKind.NFC, NFCInfo().apply { id = "b"; name = "New" })
        assertNull(runLog.last(TriggerKind.NFC, "b"))
    }

    @Test fun sameUuidBeaconsKeepSeparateLastRuns() {
        seed(TriggerKind.BEACON,
            """{"id":"u","name":"A","major":1,"minor":2}""",
            """{"id":"u","name":"B","major":1,"minor":3}""")
        val ids = repo.rows(TriggerKind.BEACON).map { it.draft.runId }
        assertEquals(listOf(TriggerRunId.beacon("u", 1, 2), TriggerRunId.beacon("u", 1, 3)), ids)
        val run = TriggerLastRun(5, TriggerEvent.ENTER, TriggerOutcome.SENT)
        runLog.record(TriggerKind.BEACON, TriggerRunId.beacon("u", 1, 2), run)
        assertEquals(run, runLog.last(TriggerKind.BEACON, ids[0]))
        assertNull(runLog.last(TriggerKind.BEACON, ids[1]))
        // adding a third beacon with the same UUID leaves the history of the first alone
        repo.add(TriggerKind.BEACON, BeaconInfo().apply { id = "u"; name = "C"; major = 1; minor = 4 })
        assertEquals(run, runLog.last(TriggerKind.BEACON, ids[0]))
        // adding one that reuses A's UUID, major and minor drops only A's history
        runLog.record(TriggerKind.BEACON, ids[1], run)
        repo.add(TriggerKind.BEACON, BeaconInfo().apply { id = "u"; name = "A2"; major = 1; minor = 2 })
        assertNull(runLog.last(TriggerKind.BEACON, ids[0]))
        assertEquals(run, runLog.last(TriggerKind.BEACON, ids[1]))
    }

    @Test fun addToMissingListCreatesIt() {
        repo.add(TriggerKind.BEACON, BeaconInfo().apply { id = "u"; name = "Door" })
        assertEquals(1, stored(TriggerKind.BEACON).size())
    }

    @Test fun masterChangeRunsEffect() {
        repo.masterChanged(TriggerKind.WIFI, true)
        assertEquals(listOf("master WIFI true"), events)
    }

    private fun place(id: Int, name: String, radius: Int = 400, lat: Double = 52.0) =
        LocationInfo(id, name, LatLng(lat, 5.0), radius).apply { enabled = true; switchIdx = 3 }

    @Test fun aNewPlaceDoesNotGetTheIdOfARoutinesPlace() {
        val r = TriggerRepository(fakePrefs, effects, { emptyList() }, { null }, runLog, reservedPlaceIds = { listOf("9") })
        assertEquals(10, r.nextPlaceId())
    }

    /** The real side effect of a geofence save, with the registrations counted. */
    private class ResyncEffects(private val read: () -> List<LocationInfo>?) : TriggerSideEffects {
        var registered = 0
        private val sync = GeofenceResync(read) { registered++ }
        override fun beforeSave(kind: TriggerKind) { if (kind == TriggerKind.GEOFENCE) sync.before() }
        override fun afterSave(kind: TriggerKind) { if (kind == TriggerKind.GEOFENCE) sync.after() }
        override fun masterChanged(kind: TriggerKind, on: Boolean) = Unit
    }

    @Test fun addingAPlaceRegisters() {
        val fx = ResyncEffects { fakePrefs.load<LocationInfo>(TriggerKind.GEOFENCE) }
        TriggerRepository(fakePrefs, fx, { emptyList() }, { null }, runLog).add(TriggerKind.GEOFENCE, place(1, "One"))
        assertEquals(1, fx.registered)
    }

    @Test fun addingVoiceKeepsEveryOldEntryAndItsCarriedFieldsUnnormalized() {
        seed(
            TriggerKind.SPEECH,
            """{"id":"Lights  ON","name":"Mixed Case","switchIdx":4,"enabled":true,"futureField":"keep-a"}""",
            """{"id":"good night","name":"Night","switchIdx":5,"futureField":{"x":1}}""",
        )
        val s = AddTriggerState(captured = "all off", name = "All off", deviceIdx = 9, deviceName = "Lamp")
        repo.add(TriggerKind.SPEECH, TriggerAddVoice.entry(s, "sid", "Home", null, true))
        val list = stored(TriggerKind.SPEECH)
        assertEquals(3, list.size())
        // the old ones are untouched: not re-normalized, unknown fields kept
        assertEquals("Lights  ON", list[0].asJsonObject["id"].asString)
        assertEquals("Mixed Case", list[0].asJsonObject["name"].asString)
        assertEquals("keep-a", list[0].asJsonObject["futureField"].asString)
        assertEquals(1, list[1].asJsonObject["futureField"].asJsonObject["x"].asInt)
        assertEquals("all off", list[2].asJsonObject["id"].asString)
        assertEquals(9, list[2].asJsonObject["switchIdx"].asInt)
    }

    // B1: keys use the display locale of the app, not the device default. With a Turkish display language on an English phone
    // "ILIK" is "ılık" for the matcher; the repository must agree.
    @Test fun voiceKeysUseTheGivenNormalizerNotTheDefaultLocale() {
        val saved = Locale.getDefault()
        try {
            Locale.setDefault(Locale.ENGLISH)
            seed(TriggerKind.SPEECH, """{"id":"ILIK","name":"Warm"}""")
            val tr = SpeechMatcher("", "", Locale.forLanguageTag("tr"))::normalize
            val turkish = TriggerRepository(fakePrefs, effects, { emptyList() }, { null }, runLog, tr)
            assertEquals("ılık", turkish.rows(TriggerKind.SPEECH)[0].draft.key.id)
            assertEquals("ilik", repo.rows(TriggerKind.SPEECH)[0].draft.key.id)
            assertNotNull(turkish.draft(TriggerKind.SPEECH, TriggerKey("ılık")))
        } finally {
            Locale.setDefault(saved)
        }
    }
}
