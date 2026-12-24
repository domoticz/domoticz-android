package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.routines.StarterKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StarterNameSuggestionTest {
    private fun s(k: StarterKind, p: String?, sec: String? = null) = StarterNameSuggestion.suggest(k, p, sec)

    @Test fun theSourceIsTheName() {
        assertEquals("MyNet", s(StarterKind.WIFI, "MyNet"))
        assertEquals("turn on the light", s(StarterKind.SPEECH, "turn on the light"))
    }

    @Test fun nothingGivesEmpty() {
        assertEquals("", s(StarterKind.QR, null))
        assertEquals("", s(StarterKind.BLUETOOTH, "", " "))
    }

    @Test fun bluetoothNameThenAddress() {
        assertEquals("Car", s(StarterKind.BLUETOOTH, "Car", "AA:BB"))
        assertEquals("AA:BB:CC", s(StarterKind.BLUETOOTH, null, "AA:BB:CC"))
        assertEquals("AA:BB:CC", s(StarterKind.BEACON, " ", "AA:BB:CC"))
    }

    @Test fun qrTextShortened() {
        val url = "https://example.com/some/very/long/path?with=query&and=more"
        val r = s(StarterKind.QR, url)
        assertEquals(StarterNameSuggestion.MAX_PART, r.length)
        assertTrue(r.endsWith("…"))
        assertTrue(url.startsWith(r.dropLast(1)))
    }

    @Test fun shortenKeepsFirstLineAndCollapsesSpaces() {
        assertEquals("a b c", StarterNameSuggestion.shorten("  a   b\tc \nsecond line"))
        assertEquals("", StarterNameSuggestion.shorten(null))
        assertEquals("12345", StarterNameSuggestion.shorten("12345", 5))
        assertEquals("1234…", StarterNameSuggestion.shorten("123456", 5))
    }
}
