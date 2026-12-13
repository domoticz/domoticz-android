package nl.hnogames.domoticz.ui.device.color

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentColorsTest {
    private fun rgb(v: Int) = ColorValue.Rgb(0xFF000000.toInt() or v)

    private class Mem : KeyValue {
        val map = mutableMapOf<String, String>()
        override fun get(key: String) = map[key]
        override fun put(key: String, value: String) {
            map[key] = value
        }
    }

    @Test
    fun seventhEntryEvictsTheOldest() {
        var list = emptyList<ColorValue>()
        for (i in 1..7) list = RecentColors.add(list, rgb(i * 0x20 shl 8))
        assertEquals(RecentColors.MAX, list.size)
        assertEquals(rgb(7 * 0x20 shl 8), list.first())
        assertTrue(rgb(0x20 shl 8) !in list)
    }

    @Test
    fun duplicateMovesToTheFront() {
        var list = listOf<ColorValue>(rgb(0xFF0000), ColorValue.Kelvin(40), rgb(0x00FF00))
        list = RecentColors.add(list, ColorValue.Kelvin(40))
        assertEquals(listOf<ColorValue>(ColorValue.Kelvin(40), rgb(0xFF0000), rgb(0x00FF00)), list)
    }

    @Test
    fun nearDuplicatesMergeAndTheNewerWins() {
        val list = RecentColors.add(listOf<ColorValue>(rgb(0xFF8800)), rgb(0xF88F08))
        assertEquals(listOf<ColorValue>(rgb(0xF88F08)), list)
        // 9 apart in one channel is another colour
        assertEquals(2, RecentColors.add(listOf<ColorValue>(rgb(0xFF8800)), rgb(0xF68800)).size)
    }

    @Test
    fun alphaIsIgnoredAndWhiteIsRgbWhite() {
        val list = RecentColors.add(listOf<ColorValue>(ColorValue.Rgb(ColorCommands.WHITE)), ColorValue.Rgb(0x00FFFFFF))
        assertEquals(1, list.size)
    }

    @Test
    fun kelvinWithinThreeMerges() {
        assertEquals(listOf<ColorValue>(ColorValue.Kelvin(43)), RecentColors.add(listOf<ColorValue>(ColorValue.Kelvin(40)), ColorValue.Kelvin(43)))
        assertEquals(listOf<ColorValue>(ColorValue.Kelvin(37)), RecentColors.add(listOf<ColorValue>(ColorValue.Kelvin(40)), ColorValue.Kelvin(37)))
        assertEquals(2, RecentColors.add(listOf<ColorValue>(ColorValue.Kelvin(40)), ColorValue.Kelvin(44)).size)
        assertEquals(2, RecentColors.add(listOf<ColorValue>(ColorValue.Kelvin(40)), ColorValue.Kelvin(36)).size)
    }

    @Test
    fun rgbNeedsSixHexDigitsWithoutSign() {
        assertTrue(RecentColors.decode("r:-12345").isEmpty())
        assertTrue(RecentColors.decode("r:+12345").isEmpty())
        assertTrue(RecentColors.decode("r:-1234F").isEmpty())
        assertEquals(listOf<ColorValue>(rgb(0xAbCdEf)), RecentColors.decode("r:AbCdEf"))
    }

    @Test
    fun encodeDecodeRoundTrip() {
        val list = listOf<ColorValue>(rgb(0xFF8800), ColorValue.Kelvin(40), rgb(0x00010F))
        assertEquals("r:FF8800,k:40,r:00010F", RecentColors.encode(list))
        assertEquals(list, RecentColors.decode(RecentColors.encode(list)))
    }

    @Test
    fun garbageGivesAnEmptyList() {
        assertTrue(RecentColors.decode(null).isEmpty())
        assertTrue(RecentColors.decode("").isEmpty())
        assertTrue(RecentColors.decode("hello,r:,k:x,r:12,k:500,x:1,::").isEmpty())
        assertEquals(listOf<ColorValue>(ColorValue.Kelvin(3)), RecentColors.decode("junk,k:3,r:ZZZZZZ"))
    }

    @Test
    fun forModeFiltersByLampType() {
        val list = listOf<ColorValue>(rgb(0xFF0000), ColorValue.Kelvin(40))
        assertEquals(listOf<ColorValue>(rgb(0xFF0000)), RecentColors.forMode(list, ColorLightMode.RGB))
        assertEquals(listOf<ColorValue>(ColorValue.Kelvin(40)), RecentColors.forMode(list, ColorLightMode.WW))
        assertEquals(list, RecentColors.forMode(list, ColorLightMode.RGBWW))
    }

    @Test
    fun serversAreKeptSeparate() {
        val kv = Mem()
        var server: String? = "a"
        val store = RecentColorStore(kv) { server }
        store.add(rgb(0xFF0000))
        server = "b"
        assertTrue(store.list().isEmpty())
        store.add(ColorValue.Kelvin(10))
        assertEquals(listOf<ColorValue>(ColorValue.Kelvin(10)), store.list())
        server = "a"
        assertEquals(listOf<ColorValue>(rgb(0xFF0000)), store.list())
        assertEquals(setOf("recent_a", "recent_b"), kv.map.keys)
    }

    @Test
    fun noServerStoresNothing() {
        val kv = Mem()
        val store = RecentColorStore(kv) { null }
        store.add(rgb(0xFF0000))
        RecentColorStore(kv) { "" }.add(rgb(0xFF0000))
        assertTrue(kv.map.isEmpty())
        assertTrue(store.list().isEmpty())
    }
}
