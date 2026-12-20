package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.speech.SpeechLaunch.Gate
import nl.hnogames.domoticz.speech.SpeechLaunch.Ready
import nl.hnogames.domoticz.speech.SpeechLaunch.ShortcutChange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechLaunchTest {
    private val mainClass = "nl.hnogames.domoticz.MainActivity"
    private val premiums = listOf(true, false, null)
    private val bools = listOf(true, false)

    @Test fun onlyTheAliasStartsListening() {
        assertTrue(SpeechLaunch.isListenRequest(SpeechLaunch.ACTION_LISTEN, SpeechLaunch.ALIAS_CLASS, false))
        assertFalse("spoof straight at MainActivity", SpeechLaunch.isListenRequest(SpeechLaunch.ACTION_LISTEN, mainClass, false))
        assertFalse(SpeechLaunch.isListenRequest(SpeechLaunch.ACTION_LISTEN, null, false))
    }

    @Test fun historyRelaunchRefused() {
        assertFalse(SpeechLaunch.isListenRequest(SpeechLaunch.ACTION_LISTEN, SpeechLaunch.ALIAS_CLASS, true))
    }

    @Test fun nullOrWrongActionRefused() {
        assertFalse(SpeechLaunch.isListenRequest(null, SpeechLaunch.ALIAS_CLASS, false))
        assertFalse(SpeechLaunch.isListenRequest("open_dashboard", SpeechLaunch.ALIAS_CLASS, false))
    }

    @Test fun readinessMatchesTheMicMenu() {
        for (p in premiums) for (on in bools) for (saved in listOf(0, 2)) for (t in bools) {
            val r = SpeechLaunch.readiness(p, on, saved, t)
            val menu = SpeechEntry.menuVisible(on, saved, t)
            when {
                p == false -> assertEquals(Ready.NOT_PREMIUM, r)
                !on -> assertEquals(Ready.SPEECH_OFF, r)
                !menu -> assertEquals(Ready.NOTHING_TO_SAY, r)
                p == null -> assertEquals(Ready.PREMIUM_UNKNOWN, r)
                else -> assertEquals(Ready.READY, r)
            }
            if (r == Ready.READY) assertTrue(menu)
        }
    }

    @Test fun unknownPremiumNeverRemovesWhenPrefsReady() {
        assertEquals(ShortcutChange.NONE, SpeechLaunch.shortcutChange(null, true, 1, false, true))
        assertEquals(ShortcutChange.NONE, SpeechLaunch.shortcutChange(null, true, 1, false, false))
    }

    @Test fun prefsOffRemovesEvenWhenPremiumUnknown() {
        for (p in premiums) {
            assertEquals(ShortcutChange.REMOVE, SpeechLaunch.shortcutChange(p, false, 3, true, true))
            assertEquals(ShortcutChange.REMOVE, SpeechLaunch.shortcutChange(p, true, 0, false, true))
            assertEquals(ShortcutChange.NONE, SpeechLaunch.shortcutChange(p, false, 3, true, false))
        }
    }

    @Test fun premiumPublishesAndFreeRemoves() {
        assertEquals(ShortcutChange.PUBLISH, SpeechLaunch.shortcutChange(true, true, 1, false, false))
        assertEquals(ShortcutChange.NONE, SpeechLaunch.shortcutChange(true, true, 1, false, true))
        assertEquals(ShortcutChange.REMOVE, SpeechLaunch.shortcutChange(false, true, 1, false, true))
        assertEquals(ShortcutChange.NONE, SpeechLaunch.shortcutChange(false, true, 1, false, false))
    }

    @Test fun authPendingAlwaysWaits() {
        for (fin in bools) for (w in bools) for (saved in bools) {
            val g = SpeechLaunch.gate(true, fin, w, true, saved, 0L)
            assertNotEquals(Gate.CHECK, g)
            if (!fin && w) assertEquals(Gate.WAIT, g)
        }
    }

    @Test fun gateRules() {
        assertEquals(Gate.NONE, SpeechLaunch.gate(false, true, false, true, true, 0L))
        assertEquals(Gate.DROP, SpeechLaunch.gate(true, true, true, false, false, 0L))
        assertEquals(Gate.DROP, SpeechLaunch.gate(true, false, false, false, false, 0L))
        assertEquals(Gate.WAIT, SpeechLaunch.gate(true, false, true, false, true, 0L))
        assertEquals(Gate.CHECK, SpeechLaunch.gate(true, false, true, false, false, 0L))
    }

    @Test fun staleRequestDropped() {
        val max = SpeechLaunch.LISTEN_MAX_AGE_MS
        assertEquals(Gate.CHECK, SpeechLaunch.gate(true, false, true, false, false, max))
        assertEquals(Gate.DROP, SpeechLaunch.gate(true, false, true, false, false, max + 1))
        assertEquals(Gate.DROP, SpeechLaunch.gate(true, false, true, true, false, max + 1))
        assertEquals(Gate.DROP, SpeechLaunch.gate(true, false, true, false, false, -1L))
        assertEquals(Gate.NONE, SpeechLaunch.gate(false, false, true, false, false, max + 1))
    }
}
