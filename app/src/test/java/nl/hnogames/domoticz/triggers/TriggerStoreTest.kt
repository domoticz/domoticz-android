package nl.hnogames.domoticz.triggers

import com.google.gson.Gson
import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.containers.NFCInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerStoreTest {
    private class FakePrefs(val map: MutableMap<String, String> = HashMap()) : TriggerPrefs {
        override fun getString(key: String): String? = map[key]
    }

    private val prefs = FakePrefs()
    private val store = TriggerStore(prefs, Gson())

    @Test
    fun missingKey_isEmpty_andNotContained() {
        assertFalse(store.contains(TriggerKind.NFC))
        assertTrue(store.load<NFCInfo>(TriggerKind.NFC).isEmpty())
    }

    @Test
    fun storedNull_isEmpty() {
        for (kind in TriggerKind.values()) {
            prefs.map[kind.prefKey] = "null"
            assertTrue(store.load<Any>(kind).isEmpty())
        }
    }

    @Test
    fun badJson_isEmpty() {
        for (raw in listOf("{not json", "{}", "[1,2]", "[{\"enabled\":\"maybe\",\"switchIdx\":\"x\"}]", "")) {
            prefs.map["nfc_tags"] = raw
            assertTrue(raw, store.load<NFCInfo>(TriggerKind.NFC).isEmpty())
        }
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
    fun geofenceWithoutAddress_isRead() {
        prefs.map["geofence_locations"] =
            """[{"id":5,"name":"Home","latLng":{"latitude":52.0,"longitude":5.0},"radius":300,"switchIdx":9,"enabled":true}]"""
        val back = store.load<LocationInfo>(TriggerKind.GEOFENCE).single()
        assertNull(back.address)
        assertEquals(5, back.getID())
        assertEquals(300, back.radius)
        assertEquals(52.0, back.location.latitude, 0.0)
        assertEquals(9, back.switchIdx)
    }
}
