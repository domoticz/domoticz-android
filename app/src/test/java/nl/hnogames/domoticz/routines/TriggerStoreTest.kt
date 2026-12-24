package nl.hnogames.domoticz.routines

import com.google.gson.Gson
import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.containers.NFCInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerStoreTest {
    private fun <T> parse(raw: String?, dto: Class<T>) = TriggerJson.parse(Gson(), raw, dto)

    @Test
    fun missingKey_isMissing() {
        assertTrue(parse(null, NFCInfo::class.java) is TriggerJson.Parsed.Missing)
    }

    @Test
    fun storedNull_isInvalid() {
        for (kind in StarterKind.values()) {
            assertTrue(parse("null", kind.dtoClass) is TriggerJson.Parsed.Invalid)
        }
    }

    @Test
    fun badJson_isInvalid() {
        for (raw in listOf("{not json", "{}", "[1,2]", "[{\"enabled\":\"maybe\",\"switchIdx\":\"x\"}]", "")) {
            assertTrue(raw, parse(raw, NFCInfo::class.java) is TriggerJson.Parsed.Invalid)
        }
    }

    @Test
    fun backupKeys_areRecognisedForExportSkip() {
        for (kind in StarterKind.values()) {
            assertTrue(TriggerStore.isBackupKey(TriggerStore.backupKey(kind)))
            assertFalse(TriggerStore.isBackupKey(kind.prefKey))
        }
        assertFalse(TriggerStore.isBackupKey(null))
    }

    @Test
    fun geofenceWithoutAddress_isRead() {
        val raw = """[{"id":5,"name":"Home","latLng":{"latitude":52.0,"longitude":5.0},"radius":300,"switchIdx":9,"enabled":true}]"""
        val back = (parse(raw, LocationInfo::class.java) as TriggerJson.Parsed.Ok).items.single()
        assertNull(back.address)
        assertEquals(5, back.getID())
        assertEquals(300, back.radius)
        assertEquals(52.0, back.location.latitude, 0.0)
        assertEquals(9, back.switchIdx)
    }
}
