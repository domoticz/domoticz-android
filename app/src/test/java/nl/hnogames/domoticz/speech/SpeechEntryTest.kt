package nl.hnogames.domoticz.speech

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechEntryTest {
    @Test fun truthTable() {
        for (enabled in listOf(true, false)) for (saved in listOf(0, 1, 5)) for (templates in listOf(true, false))
            assertEquals(
                "enabled=$enabled saved=$saved templates=$templates",
                enabled && (saved > 0 || templates), SpeechEntry.menuVisible(enabled, saved, templates),
            )
    }

    @Test fun offStaysOffAndOnNeedsSomething() {
        assertEquals(false, SpeechEntry.menuVisible(false, 3, true))
        assertEquals(false, SpeechEntry.menuVisible(true, 0, false))
        assertEquals(true, SpeechEntry.menuVisible(true, 0, true))
        assertEquals(true, SpeechEntry.menuVisible(true, 1, false))
    }
}
