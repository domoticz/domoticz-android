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
        val key = repo.rows(TriggerKind.NFC).single().draft.key
        assertNull(closed.add(TriggerKind.NFC, NFCInfo().also { it.id = "b" }))
        assertNull(closed.remove(TriggerKind.NFC, key))
        closed.restore(repo.remove(TriggerKind.NFC, key)!!.also { raw[TriggerKind.NFC.prefKey] = before!! ; events.clear() })
        assertEquals(TriggerEntryEditor.Outcome.Refused(TriggerRefusal.LISTS_CLOSED),
            TriggerEntryEditor(closed).apply(TriggerKind.NFC, key, TriggerEdit.Rename("B")))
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

    @Test fun editKeepsUnknownFields() {
        seed(TriggerKind.NFC, nfcA, nfcB)
        val key = TriggerKey("b")
        val draft = repo.draft(TriggerKind.NFC, key)!!
        assertTrue(repo.update(TriggerKind.NFC, key, draft.copy(name = "Renamed")))
        val arr = stored(TriggerKind.NFC)
        assertEquals(2, arr.size())
        assertEquals("keep-a", arr[0].asJsonObject["futureField"].asString)
        assertEquals("Renamed", arr[1].asJsonObject["name"].asString)
        assertEquals(1, arr[1].asJsonObject["futureField"].asJsonObject["x"].asInt)
    }

    @Test fun deleteThenUndoKeepsUnknownFieldsAndPosition() {
        seed(TriggerKind.NFC, nfcA, nfcB, nfcC)
        val removed = repo.remove(TriggerKind.NFC, TriggerKey("b"))!!
        var arr = stored(TriggerKind.NFC)
        assertEquals(listOf("a", "c"), arr.map { it.asJsonObject["id"].asString })
        assertFalse(raw[TriggerKind.NFC.prefKey]!!.contains("futureField\":{"))
        repo.restore(removed)
        arr = stored(TriggerKind.NFC)
        assertEquals(listOf("a", "b", "c"), arr.map { it.asJsonObject["id"].asString })
        assertEquals(1, arr[1].asJsonObject["futureField"].asJsonObject["x"].asInt)
        assertEquals("keep-a", arr[0].asJsonObject["futureField"].asString)
    }

    @Test fun undoTwiceDoesNotDuplicate() {
        seed(TriggerKind.NFC, nfcA, nfcB)
        val removed = repo.remove(TriggerKind.NFC, TriggerKey("a"))!!
        repo.restore(removed)
        val saves = events.count { it.startsWith("save") }
        repo.restore(removed)
        assertEquals(2, stored(TriggerKind.NFC).size())
        assertEquals(saves, events.count { it.startsWith("save") })
    }

    @Test fun undoKeepsEntriesAddedMeanwhile() {
        seed(TriggerKind.NFC, nfcA, nfcB)
        val removed = repo.remove(TriggerKind.NFC, TriggerKey("a"))!!
        repo.add(TriggerKind.NFC, NFCInfo().apply { id = "z"; name = "Z" })
        repo.restore(removed)
        assertEquals(listOf("a", "b", "z"), stored(TriggerKind.NFC).map { it.asJsonObject["id"].asString })
    }

    @Test fun removeOfMissingEntryDoesNothing() {
        seed(TriggerKind.NFC, nfcA)
        assertNull(repo.remove(TriggerKind.NFC, TriggerKey("zzz")))
        assertFalse(repo.update(TriggerKind.NFC, TriggerKey("zzz"), TriggerDraft(TriggerKey("zzz"))))
        assertTrue(events.isEmpty())
    }

    @Test fun updateLoadsFreshSoNewerDataIsKept() {
        seed(TriggerKind.NFC, nfcA)
        val draft = repo.draft(TriggerKind.NFC, TriggerKey("a"))!!
        // another writer adds an entry after the screen read its copy
        seed(TriggerKind.NFC, nfcA, nfcC)
        repo.update(TriggerKind.NFC, TriggerKey("a"), draft.copy(name = "New"))
        assertEquals(listOf("a", "c"), stored(TriggerKind.NFC).map { it.asJsonObject["id"].asString })
    }

    @Test fun everyWriteRunsEffectsAroundTheSave() {
        seed(TriggerKind.BEACON, """{"id":"u","name":"Door","major":1,"minor":2}""")
        val draft = repo.draft(TriggerKind.BEACON, TriggerKey("u"))!!
        repo.update(TriggerKind.BEACON, TriggerKey("u"), draft.copy(name = "Gate"))
        assertEquals(listOf("before BEACON", "save BEACON", "after BEACON"), events)
        assertEquals("Gate", stored(TriggerKind.BEACON)[0].asJsonObject["name"].asString)
        assertEquals(1, stored(TriggerKind.BEACON)[0].asJsonObject["major"].asInt)
    }

    @Test fun rowsMapStoredEntries() {
        seed(TriggerKind.NFC, nfcA, nfcB)
        val rows = repo.rows(TriggerKind.NFC)
        assertEquals(listOf("A", "B"), rows.map { it.draft.name })
        assertNotNull(repo.draft(TriggerKind.NFC, TriggerKey("a")))
        assertNull(repo.draft(TriggerKind.NFC, TriggerKey("q")))
        assertTrue(repo.rows(TriggerKind.WIFI).isEmpty())
    }

    @Test fun addForgetsTheLastRunOfAnOlderEntryWithTheSameIdButUndoKeepsIt() {
        seed(TriggerKind.NFC, nfcA, nfcB)
        val run = TriggerLastRun(5, TriggerEvent.FIRE, TriggerOutcome.SENT)
        runLog.record(TriggerKind.NFC, "b", run)
        val removed = repo.remove(TriggerKind.NFC, TriggerKey("b"))!!
        repo.restore(removed)
        assertEquals(run, runLog.last(TriggerKind.NFC, "b"))
        repo.remove(TriggerKind.NFC, TriggerKey("b"))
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

    private fun geoIds() = stored(TriggerKind.GEOFENCE).map { it.asJsonObject["id"].asInt }

    @Test fun undoOfAPlaceWhoseIdWasTakenGetsAFreshIdAndKeepsItsRawFields() {
        seed(TriggerKind.GEOFENCE,
            """{"id":4,"name":"Four","radius":400,"enabled":true,"future":"four"}""",
            """{"id":5,"name":"Five","radius":300,"enabled":true,"future":{"x":9}}""")
        val removed = repo.remove(TriggerKind.GEOFENCE, TriggerKey("5"))!!
        // the new place gets the id of the removed one: highest + 1
        val id = TriggerAddPlace.nextId(geoIds())
        assertEquals(5, id)
        repo.add(TriggerKind.GEOFENCE, place(id, "New", radius = 600))
        repo.restore(removed)
        val arr = stored(TriggerKind.GEOFENCE).map { it.asJsonObject }
        assertEquals(3, arr.size)
        assertEquals(3, geoIds().toSet().size)
        val fresh = arr.single { it["name"].asString == "Five" }
        val new = arr.single { it["name"].asString == "New" }
        // the new entry is unchanged
        assertEquals(5, new["id"].asInt)
        assertEquals(600, new["radius"].asInt)
        assertFalse(new.has("future"))
        // the restored one has another id, its own data, and its carried unknown field
        assertEquals(6, fresh["id"].asInt)
        assertEquals(300, fresh["radius"].asInt)
        assertEquals(9, fresh["future"].asJsonObject["x"].asInt)
        assertEquals("four", arr.single { it["id"].asInt == 4 }["future"].asString)
        // undo twice does not add it again
        val saves = events.count { it.startsWith("save") }
        repo.restore(removed)
        assertEquals(saves, events.count { it.startsWith("save") })
        assertEquals(3, stored(TriggerKind.GEOFENCE).size())
    }

    @Test fun undoOfAPlaceWhoseIdIsFreeKeepsTheId() {
        seed(TriggerKind.GEOFENCE,
            """{"id":4,"name":"Four","radius":400,"enabled":true}""",
            """{"id":5,"name":"Five","radius":300,"enabled":true,"future":1}""")
        val removed = repo.remove(TriggerKind.GEOFENCE, TriggerKey("5"))!!
        repo.add(TriggerKind.GEOFENCE, place(9, "Other"))
        repo.restore(removed)
        assertEquals(listOf(4, 5, 9), geoIds().sorted())
        assertEquals(1, stored(TriggerKind.GEOFENCE).map { it.asJsonObject }.single { it["id"].asInt == 5 }["future"].asInt)
    }

    /** The real side effect of a geofence save, with the registrations counted. */
    private class ResyncEffects(private val read: () -> List<LocationInfo>?) : TriggerSideEffects {
        var registered = 0
        private val sync = GeofenceResync(read) { registered++ }
        override fun beforeSave(kind: TriggerKind) { if (kind == TriggerKind.GEOFENCE) sync.before() }
        override fun afterSave(kind: TriggerKind) { if (kind == TriggerKind.GEOFENCE) sync.after() }
        override fun masterChanged(kind: TriggerKind, on: Boolean) = Unit
    }

    @Test fun renameDoesNotRegisterButARadiusChangeDoes() {
        seed(TriggerKind.GEOFENCE, """{"id":1,"name":"One","radius":400,"enabled":true,"latLng":{"latitude":52.0,"longitude":5.0}}""")
        val fx = ResyncEffects { fakePrefs.load<LocationInfo>(TriggerKind.GEOFENCE) }
        val r = TriggerRepository(fakePrefs, fx, { emptyList() }, { null }, runLog)
        val key = TriggerKey("1")
        r.update(TriggerKind.GEOFENCE, key, r.draft(TriggerKind.GEOFENCE, key)!!.copy(name = "Renamed", password = "pw"))
        assertEquals(0, fx.registered)
        assertEquals("Renamed", stored(TriggerKind.GEOFENCE)[0].asJsonObject["name"].asString)
        r.update(TriggerKind.GEOFENCE, key, r.draft(TriggerKind.GEOFENCE, key)!!.copy(radius = 800))
        assertEquals(1, fx.registered)
        assertEquals(800, stored(TriggerKind.GEOFENCE)[0].asJsonObject["radius"].asInt)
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
            // the stored id itself is never rewritten
            turkish.update(TriggerKind.SPEECH, TriggerKey("ılık"), turkish.draft(TriggerKind.SPEECH, TriggerKey("ılık"))!!.copy(name = "Warm 2"))
            assertEquals("ILIK", stored(TriggerKind.SPEECH)[0].asJsonObject["id"].asString)
            assertEquals("Warm 2", stored(TriggerKind.SPEECH)[0].asJsonObject["name"].asString)
        } finally {
            Locale.setDefault(saved)
        }
    }
}
