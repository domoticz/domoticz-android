package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.speech.SpeechMatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale

class StarterAddVoiceTest {
    private val en: (String?) -> String = SpeechMatcher("", "", Locale.ENGLISH)::normalize
    private val tr: (String?) -> String = SpeechMatcher("", "", Locale.forLanguageTag("tr"))::normalize
    private lateinit var saved: Locale

    @Before fun setUp() {
        saved = Locale.getDefault()
    }

    @After fun tearDown() {
        Locale.setDefault(saved)
    }

    @Test fun phraseIsNormalizedOrNullWhenBlank() {
        assertEquals("lights on", StarterAddVoice.phrase("  Lights   ON. ", en))
        assertNull(StarterAddVoice.phrase("   ", en))
        assertNull(StarterAddVoice.phrase(null, en))
        assertNull(StarterAddVoice.phrase(" ?! ", en))
    }

    @Test fun turkishPhraseIsNormalizedWithTheDisplayLocaleNotTheDeviceDefault() {
        Locale.setDefault(Locale.ENGLISH)
        assertEquals("ılık", StarterAddVoice.phrase("ILIK", tr))
        assertEquals("ilik", StarterAddVoice.phrase("ILIK", en))
    }

    @Test fun suggestionIsTheWholePhraseWithoutCut() {
        val phrase = "turn on all the lights in the living room please"
        assertTrue(phrase.length > 24)
        assertEquals(phrase, StarterAddVoice.suggestion(AddStarterState(captured = phrase)))
        assertEquals("", StarterAddVoice.suggestion(AddStarterState()))
    }

    @Test fun entryHasThePhraseAsIdAndTheTrimmedName() {
        val e = StarterAddVoice.entry(AddStarterState(captured = "lights on", name = "  Lights on "))
        assertEquals("lights on", e.id)
        assertEquals("Lights on", e.name)
    }

    @Test fun aPhraseOfExactlyTheCapIsKeptAndOneMoreIsTooLong() {
        assertEquals(200, StarterAddVoice.MAX_PHRASE_CHARS)
        assertFalse(StarterAddVoice.tooLong("a".repeat(200)))
        assertTrue(StarterAddVoice.tooLong("a".repeat(201)))
    }

    @Test fun theCapCountsTheTrimmedPhraseWithWhiteSpaceCollapsed() {
        assertFalse(StarterAddVoice.tooLong("  " + "a".repeat(200) + "  "))
        assertFalse(StarterAddVoice.tooLong("a" + " ".repeat(500) + "b"))
        assertTrue(StarterAddVoice.tooLong("a ".repeat(101).trim()))
        assertFalse(StarterAddVoice.tooLong(null))
        assertFalse(StarterAddVoice.tooLong(""))
    }

    @Test fun aSpokenPhraseGoesThroughTheSameCapAfterNormalizing() {
        val phrase = StarterAddVoice.phrase("  " + "Word ".repeat(41) + ".", en)!!
        assertEquals(204, phrase.length)
        assertTrue(StarterAddVoice.tooLong(phrase))
        assertFalse(StarterAddVoice.tooLong(StarterAddVoice.phrase("Lights   ON", en)))
    }

    @Test fun voiceNamesAreShownSanitizedButStoredRaw() {
        val raw = "Lights\u202E on"
        assertEquals("Lights⟨U+202E⟩ on", StarterKindUi.shownName(nl.hnogames.domoticz.routines.StarterKind.SPEECH, raw))
        assertEquals("Lights⟨U+202E⟩ on", StarterKindUi.shownName(nl.hnogames.domoticz.routines.StarterKind.NFC, raw))
    }}
