package nl.hnogames.domoticz.speech

import com.google.gson.Gson
import nl.hnogames.domoticz.ui.device.DeviceFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceCatalogDiskTest {
    private val gson = Gson()
    private val catalog = VoiceCatalog(
        "srv",
        listOf(
            VoiceCandidate(VoiceKey(VoiceTargetKind.DEVICE, 1), "Lamp", DeviceFamily.TOGGLE, null, null),
            VoiceCandidate(VoiceKey(VoiceTargetKind.GROUP, 2), "Downstairs", DeviceFamily.GROUP, VoiceRefusal.PROTECTED, null),
        ),
        1000L, "Home",
    )

    private fun roundTrip(json: String) = VoiceCatalogDisk.fromDisk(gson.fromJson(json, VoiceCatalogDisk.Disk::class.java), "srv")

    @Test fun roundTripsThroughGson() {
        val json = gson.toJson(VoiceCatalogDisk.toDisk(catalog))
        assertEquals(catalog, roundTrip(json))
    }

    @Test fun wrongServerWrongVersionAndNullGiveNull() {
        val d = VoiceCatalogDisk.toDisk(catalog)
        assertNull(VoiceCatalogDisk.fromDisk(d, "other"))
        assertNull(VoiceCatalogDisk.fromDisk(d.copy(v = 2), "srv"))
        assertNull(VoiceCatalogDisk.fromDisk(null, "srv"))
        assertNull(VoiceCatalogDisk.fromDisk(d.copy(serverId = null), "srv"))
    }

    @Test fun badItemsAreDropped() {
        val json = """{"v":1,"serverId":"srv","loadedAt":5,"items":[
            {"kind":"DEVICE","idx":1,"name":"Ok","family":"TOGGLE"},
            {"kind":"DEVICE","idx":2,"family":"TOGGLE"},
            {"kind":"PLANET","idx":3,"name":"X","family":"TOGGLE"},
            {"kind":"DEVICE","idx":4,"name":"X","family":"NOPE"},
            {"kind":"DEVICE","idx":5,"name":"X","family":"TOGGLE","refused":"WHO"},
            null]}"""
        assertEquals(listOf("Ok"), roundTrip(json)!!.candidates.map { it.name })
    }

    @Test fun noItemsIsAnEmptyCatalog() {
        assertEquals(emptyList<VoiceCandidate>(), roundTrip("""{"v":1,"serverId":"srv","loadedAt":5}""")!!.candidates)
    }

    @Test fun keyAndFreshness() {
        assertEquals("VoiceCatalog:srv", VoiceCatalogDisk.key("srv"))
        assertEquals(VoiceFreshness.FRESH, VoiceCatalogDisk.freshness(catalog, "srv", 1000L + 599_999))
        assertEquals(VoiceFreshness.STALE, VoiceCatalogDisk.freshness(catalog, "srv", 1000L + 600_000))
        assertEquals(VoiceFreshness.WRONG_SERVER, VoiceCatalogDisk.freshness(catalog, "other", 1000L))
        assertEquals(VoiceFreshness.NONE, VoiceCatalogDisk.freshness(null, "srv", 1000L))
    }
}
