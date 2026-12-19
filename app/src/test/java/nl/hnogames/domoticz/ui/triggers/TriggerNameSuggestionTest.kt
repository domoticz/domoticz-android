package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerNameSuggestionTest {
    private fun s(k: TriggerKind, p: String?, sec: String? = null, d: String? = null) = TriggerNameSuggestion.suggest(k, p, sec, d)

    @Test fun sourceAndDevice() {
        assertEquals("MyNet · Lamp", s(TriggerKind.WIFI, "MyNet", null, "Lamp"))
    }

    @Test fun sourceOnly() {
        assertEquals("MyNet", s(TriggerKind.WIFI, "MyNet"))
        assertEquals("turn on the light", s(TriggerKind.SPEECH, "turn on the light"))
    }

    @Test fun deviceOnlyFallback() {
        assertEquals("Lamp", s(TriggerKind.NFC, null, null, "Lamp"))
        assertEquals("Lamp", s(TriggerKind.WIFI, "  ", null, "Lamp"))
    }

    @Test fun nothingGivesEmpty() {
        assertEquals("", s(TriggerKind.QR, null))
        assertEquals("", s(TriggerKind.BLUETOOTH, "", " ", null))
    }

    @Test fun bluetoothNameThenAddress() {
        assertEquals("Car", s(TriggerKind.BLUETOOTH, "Car", "AA:BB"))
        assertEquals("AA:BB:CC", s(TriggerKind.BLUETOOTH, null, "AA:BB:CC"))
        assertEquals("AA:BB:CC · Lamp", s(TriggerKind.BEACON, " ", "AA:BB:CC", "Lamp"))
    }

    @Test fun qrTextShortened() {
        val url = "https://example.com/some/very/long/path?with=query&and=more"
        val r = s(TriggerKind.QR, url)
        assertEquals(TriggerNameSuggestion.MAX_PART, r.length)
        assertTrue(r.endsWith("…"))
        assertTrue(url.startsWith(r.dropLast(1)))
    }

    @Test fun shortenKeepsFirstLineAndCollapsesSpaces() {
        assertEquals("a b c", TriggerNameSuggestion.shorten("  a   b\tc \nsecond line"))
        assertEquals("", TriggerNameSuggestion.shorten(null))
        assertEquals("12345", TriggerNameSuggestion.shorten("12345", 5))
        assertEquals("1234…", TriggerNameSuggestion.shorten("123456", 5))
    }
}
