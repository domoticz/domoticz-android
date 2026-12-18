package nl.hnogames.domoticz.ui.graph

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class ThresholdStoreTest {
    private class Fake : ThresholdValues {
        val map = HashMap<String, Float>()
        override fun get(key: String) = map[key]
        override fun put(key: String, value: Float) { map[key] = value }
    }

    private val fake = Fake()
    private val store = ThresholdStore(fake)

    @Test
    fun newKeyWins() {
        fake.map["threshold_5"] = 9f
        fake.map["graph_threshold_srv_5"] = 21.5f
        assertEquals(21.5, store.read("srv", 5)!!, 0.0)
    }

    @Test
    fun zeroIsValidInNewKey() {
        fake.map["graph_threshold_srv_5"] = 0f
        assertEquals(0.0, store.read("srv", 5)!!, 0.0)
    }

    @Test
    fun nanMeansClearedEvenWithLegacy() {
        fake.map["threshold_5"] = 9f
        fake.map["graph_threshold_srv_5"] = Float.NaN
        assertNull(store.read("srv", 5))
    }

    @Test
    fun legacyFallbackZeroIsNone() {
        assertNull(store.read("srv", 5))
        fake.map["threshold_5"] = 0f
        assertNull(store.read("srv", 5))
        fake.map["threshold_5"] = 7.5f
        assertEquals(7.5, store.read("srv", 5)!!, 0.0)
        assertEquals(7.5, store.read("", 5)!!, 0.0)
    }

    @Test
    fun emptyServerKeyUsesLegacyOnly() {
        fake.map["graph_threshold__5"] = 3f
        assertNull(store.read("", 5))
        store.write("", 5, 4.0)
        assertEquals(4f, fake.map["threshold_5"])
        assertEquals(3f, fake.map["graph_threshold__5"])
        store.write("", 5, null)
        assertEquals(0f, fake.map["threshold_5"])
        assertNull(store.read("", 5))
    }

    @Test
    fun writeAndClear() {
        store.write("srv", 5, 0.1)
        assertEquals(0.1, store.read("srv", 5)!!, 0.0) // no float noise
        store.write("srv", 5, 0.0)
        assertEquals(0.0, store.read("srv", 5)!!, 0.0)
        fake.map["threshold_5"] = 9f
        store.write("srv", 5, null)
        assertTrue(fake.map["graph_threshold_srv_5"]!!.isNaN())
        assertNull(store.read("srv", 5))
    }

    @Test
    fun parseLocaleAware() {
        val nl = Locale.forLanguageTag("nl-NL")
        assertEquals(ThresholdStore.Parsed.Value(21.5), ThresholdStore.parse("21,5", nl))
        assertEquals(ThresholdStore.Parsed.Value(21.5), ThresholdStore.parse("21.5", Locale.US))
        assertEquals(ThresholdStore.Parsed.Value(21.5), ThresholdStore.parse(" 21,5 ", Locale.US))
        assertEquals(ThresholdStore.Parsed.Value(-3.25), ThresholdStore.parse("-3,25", nl))
        assertEquals(ThresholdStore.Parsed.Value(1234.5), ThresholdStore.parse("1.234,5", nl))
        assertEquals(ThresholdStore.Parsed.Value(1234.5), ThresholdStore.parse("1,234.5", Locale.US))
        assertEquals(ThresholdStore.Parsed.Value(0.0), ThresholdStore.parse("0", Locale.US))
    }

    @Test
    fun parseEmptyAndInvalid() {
        assertEquals(ThresholdStore.Parsed.Cleared, ThresholdStore.parse("", Locale.US))
        assertEquals(ThresholdStore.Parsed.Cleared, ThresholdStore.parse("  ", Locale.US))
        assertEquals(ThresholdStore.Parsed.Cleared, ThresholdStore.parse(null, Locale.US))
        assertEquals(ThresholdStore.Parsed.Invalid, ThresholdStore.parse("abc", Locale.US))
        assertEquals(ThresholdStore.Parsed.Invalid, ThresholdStore.parse("-", Locale.US))
        assertEquals(ThresholdStore.Parsed.Invalid, ThresholdStore.parse("NaN", Locale.US))
        assertEquals(ThresholdStore.Parsed.Invalid, ThresholdStore.parse("1e999", Locale.US))
    }

    @Test
    fun formatForInput() {
        assertEquals("21,5", ThresholdStore.format(21.5, Locale.forLanguageTag("nl-NL")))
        assertEquals("21.5", ThresholdStore.format(21.5, Locale.US))
        assertEquals("1234", ThresholdStore.format(1234.0, Locale.US))
    }
}
