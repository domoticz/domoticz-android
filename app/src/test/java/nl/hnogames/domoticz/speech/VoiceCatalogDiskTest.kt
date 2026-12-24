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
            VoiceCandidate(VoiceKey(VoiceTargetKind.DEVICE, 1), "Lamp", DeviceFamily.TOGGLE, null, null, true, listOf(2)),
            VoiceCandidate(VoiceKey(VoiceTargetKind.GROUP, 2), "Downstairs", DeviceFamily.GROUP, VoiceRefusal.PROTECTED, null),
        ),
        1000L, "Home", listOf(VoiceRoom(2, "Kitchen")),
    )

    private fun roundTrip(json: String) = VoiceCatalogDisk.fromDisk(gson.fromJson(json, VoiceCatalogDisk.Disk::class.java), "srv")

    @Test fun roundTripsThroughGson() {
        val json = gson.toJson(VoiceCatalogDisk.toDisk(catalog))
        assertEquals(catalog, roundTrip(json))
    }

    @Test fun wrongServerWrongVersionAndNullGiveNull() {
        val d = VoiceCatalogDisk.toDisk(catalog)
        assertNull(VoiceCatalogDisk.fromDisk(d, "other"))
        assertNull(VoiceCatalogDisk.fromDisk(d.copy(v = 1), "srv"))
        assertNull(VoiceCatalogDisk.fromDisk(null, "srv"))
        assertNull(VoiceCatalogDisk.fromDisk(d.copy(serverId = null), "srv"))
    }

    @Test fun badItemsAreDropped() {
        val json = """{"v":4,"serverId":"srv","loadedAt":5,"items":[
            {"kind":"DEVICE","idx":1,"name":"Ok","family":"TOGGLE"},
            {"kind":"DEVICE","idx":2,"family":"TOGGLE"},
            {"kind":"PLANET","idx":3,"name":"X","family":"TOGGLE"},
            {"kind":"DEVICE","idx":4,"name":"X","family":"NOPE"},
            {"kind":"DEVICE","idx":5,"name":"X","family":"TOGGLE","refused":"WHO"},
            null]}"""
        assertEquals(listOf("Ok"), roundTrip(json)!!.candidates.map { it.name })
    }

    @Test fun itemCountAndNameLengthAreCapped() {
        val items = (1..2100).map { VoiceCatalogDisk.Item("DEVICE", it, "Lamp $it", "TOGGLE", null) } +
            VoiceCatalogDisk.Item("DEVICE", 5000, "x".repeat(VoiceCatalogDisk.MAX_NAME + 1), "TOGGLE", null)
        val c = VoiceCatalogDisk.fromDisk(VoiceCatalogDisk.Disk(VoiceCatalogDisk.VERSION, "srv", null, 5L, items), "srv")!!
        assertEquals(VoiceCatalogDisk.MAX_ITEMS, c.candidates.size)
        val long = VoiceCatalogDisk.Item("DEVICE", 1, "x".repeat(VoiceCatalogDisk.MAX_NAME + 1), "TOGGLE", null)
        val ok = VoiceCatalogDisk.Item("DEVICE", 2, "x".repeat(VoiceCatalogDisk.MAX_NAME), "TOGGLE", null)
        val two = VoiceCatalogDisk.fromDisk(VoiceCatalogDisk.Disk(VoiceCatalogDisk.VERSION, "srv", null, 5L, listOf(long, ok)), "srv")!!
        assertEquals(listOf(2), two.candidates.map { it.key.idx })
    }

    @Test fun badRoomsAndMembershipsAreDropped() {
        val long = "x".repeat(VoiceCatalogDisk.MAX_NAME + 1)
        val c = roundTrip(
            """{"v":4,"serverId":"srv","loadedAt":5,"rooms":[
            {"idx":2,"name":"Kitchen"},null,{"idx":0,"name":"Zero"},{"idx":3},{"idx":4,"name":" "},{"idx":5,"name":"$long"}],
            "items":[{"kind":"DEVICE","idx":1,"name":"Lamp","family":"TOGGLE","rooms":[2,null,3,9,2]},
            {"kind":"DEVICE","idx":2,"name":"Old","family":"TOGGLE","rooms":null}]}""",
        )!!
        assertEquals(listOf(VoiceRoom(2, "Kitchen")), c.rooms)
        assertEquals(listOf(listOf(2), emptyList()), c.candidates.map { it.rooms })
        assertEquals(listOf(false, false), c.candidates.map { it.light })
    }

    @Test fun anOlderCacheIsNotReadSoItIsRebuilt() {
        assertEquals(4, VoiceCatalogDisk.VERSION)
        assertNull(roundTrip("""{"v":2,"serverId":"srv","loadedAt":5,"items":[{"kind":"DEVICE","idx":1,"name":"Lamp","family":"TOGGLE"}]}"""))
        assertNull(roundTrip("""{"v":1,"serverId":"srv","loadedAt":5,"items":[{"kind":"DEVICE","idx":1,"name":"Lamp","family":"TOGGLE"}]}"""))
    }

    @Test fun noItemsIsAnEmptyCatalog() {
        assertEquals(emptyList<VoiceCandidate>(), roundTrip("""{"v":4,"serverId":"srv","loadedAt":5}""")!!.candidates)
    }

    @Test fun keyAndFreshness() {
        assertEquals("VoiceCatalog:srv", VoiceCatalogDisk.key("srv"))
        assertEquals(VoiceFreshness.FRESH, VoiceCatalogDisk.freshness(catalog, "srv", 1000L + 599_999))
        assertEquals(VoiceFreshness.STALE, VoiceCatalogDisk.freshness(catalog, "srv", 1000L + 600_000))
        assertEquals(VoiceFreshness.WRONG_SERVER, VoiceCatalogDisk.freshness(catalog, "other", 1000L))
        assertEquals(VoiceFreshness.NONE, VoiceCatalogDisk.freshness(null, "srv", 1000L))
    }
}

class VoiceCatalogSensorDiskTest {
    @Test fun sensorsAndTheirQuantitiesSurviveTheDisk() {
        val sensor = VoiceCandidate(
            VoiceKey(VoiceTargetKind.DEVICE, 5), "Hall", nl.hnogames.domoticz.ui.device.DeviceFamily.SENSOR, null, null,
            quantities = listOf(VoiceQuantity.TEMPERATURE),
        )
        val catalog = VoiceCatalog("srv", emptyList(), 1L, sensors = listOf(sensor))
        val back = VoiceCatalogDisk.fromDisk(VoiceCatalogDisk.toDisk(catalog), "srv")!!
        org.junit.Assert.assertEquals(listOf(sensor), back.sensors)
        org.junit.Assert.assertTrue(back.candidates.isEmpty())
    }
}
