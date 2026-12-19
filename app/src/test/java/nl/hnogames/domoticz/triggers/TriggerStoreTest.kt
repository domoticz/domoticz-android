package nl.hnogames.domoticz.triggers

import com.google.android.gms.maps.model.LatLng
import com.google.gson.Gson
import com.google.gson.JsonParser
import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.containers.NFCInfo
import nl.hnogames.domoticz.containers.WifiInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerStoreTest {
    private class FakePrefs(val map: MutableMap<String, String> = HashMap()) : TriggerPrefs {
        var writes = 0
        override fun getString(key: String): String? = map[key]
        override fun putString(key: String, value: String) {
            writes++
            map[key] = value
        }
    }

    private val prefs = FakePrefs()
    private val store = TriggerStore(prefs, Gson())

    @Test
    fun missingKey_isEmpty_andNotContained() {
        assertFalse(store.contains(TriggerKind.NFC))
        assertTrue(store.load<NFCInfo>(TriggerKind.NFC).isEmpty())
        assertEquals(0, prefs.writes)
    }

    @Test
    fun storedNull_isEmpty_neverWritten() {
        for (kind in TriggerKind.values()) {
            prefs.map[kind.prefKey] = "null"
            assertTrue(store.load<Any>(kind).isEmpty())
            assertTrue(store.isUnreadable(kind))
        }
        assertEquals(0, prefs.writes)
        assertEquals("null", prefs.map["nfc_tags"])
    }

    @Test
    fun badJson_isEmpty_neverWritten() {
        for (raw in listOf("{not json", "{}", "[1,2]", "[{\"enabled\":\"maybe\",\"switchIdx\":\"x\"}]", "")) {
            prefs.map["nfc_tags"] = raw
            assertTrue(raw, store.load<NFCInfo>(TriggerKind.NFC).isEmpty())
            assertEquals(raw, prefs.map["nfc_tags"])
        }
        assertEquals(0, prefs.writes)
    }

    @Test
    fun saveOverUnreadable_keepsBackup_untilLaterSaveIsReadable() {
        prefs.map["nfc_tags"] = "{broken"
        store.save(TriggerKind.NFC, listOf(NFCInfo().apply { id = "a" }))
        assertEquals("{broken", prefs.map[TriggerStore.backupKey(TriggerKind.NFC)])
        store.save(TriggerKind.NFC, listOf(NFCInfo().apply { id = "b" }))
        assertEquals("{broken", prefs.map[TriggerStore.backupKey(TriggerKind.NFC)])
    }

    @Test
    fun laterCorruption_replacesBackupWithNewestUnreadableText() {
        prefs.map["nfc_tags"] = "{broken"
        store.save(TriggerKind.NFC, listOf(NFCInfo().apply { id = "a" }))
        prefs.map["nfc_tags"] = "{broken again"
        store.save(TriggerKind.NFC, listOf(NFCInfo().apply { id = "b" }))
        assertEquals("{broken again", prefs.map[TriggerStore.backupKey(TriggerKind.NFC)])
    }

    @Test
    fun sameUnreadableText_doesNotRewriteBackup() {
        prefs.map["nfc_tags"] = "{broken"
        prefs.map[TriggerStore.backupKey(TriggerKind.NFC)] = "{broken"
        val before = prefs.writes
        store.save(TriggerKind.NFC, listOf(NFCInfo().apply { id = "a" }))
        assertEquals(before + 1, prefs.writes) // only the list itself
    }

    @Test
    fun backupKeys_areRecognisedForExportSkip() {
        for (kind in TriggerKind.values()) {
            assertTrue(TriggerStore.isBackupKey(TriggerStore.backupKey(kind)))
            assertFalse(TriggerStore.isBackupKey(kind.prefKey))
        }
        assertFalse(TriggerStore.isBackupKey(null))
    }

    @Test
    fun saveOverNull_makesNoBackup() {
        prefs.map["nfc_tags"] = "null"
        store.save(TriggerKind.NFC, listOf(NFCInfo().apply { id = "a" }))
        assertNull(prefs.map[TriggerStore.backupKey(TriggerKind.NFC)])
    }

    @Test
    fun roundTrip_keepsEveryField() {
        val nfc = NFCInfo().apply {
            id = "04:AA"; name = "Door"; switchIdx = 7; switchName = "Lamp"; switchPassword = "pw"
            value = "Set Level"; isEnabled = true; isSceneOrGroup = true
        }
        store.save(TriggerKind.NFC, listOf(nfc))
        val back = store.load<NFCInfo>(TriggerKind.NFC).single()
        assertEquals(Gson().toJson(nfc), Gson().toJson(back))
    }

    @Test
    fun roundTrip_preservesUnknownFields() {
        prefs.map["wifi"] =
            """[{"ssid":"home","name":"H","switchIdx":3,"enabled":true,"futureField":{"a":1},"other":"x"},
               {"ssid":"work","name":"W","extra":[1,2]}]"""
        val list = store.load<WifiInfo>(TriggerKind.WIFI)
        assertEquals(2, list.size)
        list[0].name = "Home"
        store.save(TriggerKind.WIFI, list)
        val saved = JsonParser.parseString(prefs.map["wifi"]).asJsonArray
        assertEquals("Home", saved[0].asJsonObject.get("name").asString)
        assertEquals(1, saved[0].asJsonObject.getAsJsonObject("futureField").get("a").asInt)
        assertEquals("x", saved[0].asJsonObject.get("other").asString)
        assertEquals(2, saved[1].asJsonObject.getAsJsonArray("extra").size())
    }

    @Test
    fun unknownFields_followTheirEntryWhenReordered() {
        prefs.map["nfc_tags"] = """[{"id":"a","fa":1},{"id":"b","fb":2}]"""
        val list = store.load<NFCInfo>(TriggerKind.NFC)
        store.save(TriggerKind.NFC, listOf(list[1]))
        val saved = JsonParser.parseString(prefs.map["nfc_tags"]).asJsonArray
        assertEquals(1, saved.size())
        assertEquals(2, saved[0].asJsonObject.get("fb").asInt)
        assertFalse(saved[0].asJsonObject.has("fa"))
    }

    @Test
    fun removedFieldValue_isNotResurrected() {
        prefs.map["nfc_tags"] = """[{"id":"a","switchName":"Old"}]"""
        val list = store.load<NFCInfo>(TriggerKind.NFC)
        list[0].switchName = null
        store.save(TriggerKind.NFC, list)
        assertFalse(JsonParser.parseString(prefs.map["nfc_tags"]).asJsonArray[0].asJsonObject.has("switchName"))
    }

    @Test
    fun geofenceWithNullAddress_isKept() {
        val loc = LocationInfo(5, "Home", LatLng(52.0, 5.0), 300).apply { enabled = true; switchIdx = 9 }
        store.save(TriggerKind.GEOFENCE, listOf(loc))
        val back = store.load<LocationInfo>(TriggerKind.GEOFENCE)
        assertEquals(1, back.size)
        assertNull(back[0].address)
        assertEquals(5, back[0].getID())
        assertEquals(300, back[0].radius)
        assertNotNull(back[0].location)
        assertEquals(52.0, back[0].location.latitude, 0.0)
        assertEquals(9, back[0].switchIdx)
    }
}
