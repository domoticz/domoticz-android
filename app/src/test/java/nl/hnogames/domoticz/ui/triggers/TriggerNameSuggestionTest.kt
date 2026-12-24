package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerNameSuggestionTest {
    private fun s(k: TriggerKind, p: String?, sec: String? = null) = TriggerNameSuggestion.suggest(k, p, sec)

    @Test fun theSourceIsTheName() {
        assertEquals("MyNet", s(TriggerKind.WIFI, "MyNet"))
        assertEquals("turn on the light", s(TriggerKind.SPEECH, "turn on the light"))
    }

    @Test fun nothingGivesEmpty() {
        assertEquals("", s(TriggerKind.QR, null))
        assertEquals("", s(TriggerKind.BLUETOOTH, "", " "))
    }

    @Test fun bluetoothNameThenAddress() {
        assertEquals("Car", s(TriggerKind.BLUETOOTH, "Car", "AA:BB"))
        assertEquals("AA:BB:CC", s(TriggerKind.BLUETOOTH, null, "AA:BB:CC"))
        assertEquals("AA:BB:CC", s(TriggerKind.BEACON, " ", "AA:BB:CC"))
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
