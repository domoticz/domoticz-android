package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.speech.SpeechMatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale

class TriggerAddVoiceTest {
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
        assertEquals("lights on", TriggerAddVoice.phrase("  Lights   ON. ", en))
        assertNull(TriggerAddVoice.phrase("   ", en))
        assertNull(TriggerAddVoice.phrase(null, en))
        assertNull(TriggerAddVoice.phrase(" ?! ", en))
    }

    @Test fun turkishPhraseIsNormalizedWithTheDisplayLocaleNotTheDeviceDefault() {
        Locale.setDefault(Locale.ENGLISH)
        assertEquals("ılık", TriggerAddVoice.phrase("ILIK", tr))
        assertEquals("ilik", TriggerAddVoice.phrase("ILIK", en))
    }

    @Test fun suggestionIsTheWholePhraseWithoutCut() {
        val phrase = "turn on all the lights in the living room please"
        assertTrue(phrase.length > 24)
        assertEquals(phrase, TriggerAddVoice.suggestion(AddTriggerState(captured = phrase)))
        assertEquals("", TriggerAddVoice.suggestion(AddTriggerState()))
    }

    @Test fun entryHasThePhraseAsIdAndTheTrimmedName() {
        val e = TriggerAddVoice.entry(AddTriggerState(captured = "lights on", name = "  Lights on "))
        assertEquals("lights on", e.id)
        assertEquals("Lights on", e.name)
    }

    @Test fun aPhraseOfExactlyTheCapIsKeptAndOneMoreIsTooLong() {
        assertEquals(200, TriggerAddVoice.MAX_PHRASE_CHARS)
        assertFalse(TriggerAddVoice.tooLong("a".repeat(200)))
        assertTrue(TriggerAddVoice.tooLong("a".repeat(201)))
    }

    @Test fun theCapCountsTheTrimmedPhraseWithWhiteSpaceCollapsed() {
        assertFalse(TriggerAddVoice.tooLong("  " + "a".repeat(200) + "  "))
        assertFalse(TriggerAddVoice.tooLong("a" + " ".repeat(500) + "b"))
        assertTrue(TriggerAddVoice.tooLong("a ".repeat(101).trim()))
        assertFalse(TriggerAddVoice.tooLong(null))
        assertFalse(TriggerAddVoice.tooLong(""))
    }

    @Test fun aSpokenPhraseGoesThroughTheSameCapAfterNormalizing() {
        val phrase = TriggerAddVoice.phrase("  " + "Word ".repeat(41) + ".", en)!!
        assertEquals(204, phrase.length)
        assertTrue(TriggerAddVoice.tooLong(phrase))
        assertFalse(TriggerAddVoice.tooLong(TriggerAddVoice.phrase("Lights   ON", en)))
    }

    @Test fun voiceNamesAreShownSanitizedButStoredRaw() {
        val raw = "Lights\u202E on"
        assertEquals("Lights⟨U+202E⟩ on", TriggerKindUi.shownName(nl.hnogames.domoticz.triggers.TriggerKind.SPEECH, raw))
        assertEquals(raw, TriggerKindUi.shownName(nl.hnogames.domoticz.triggers.TriggerKind.NFC, raw))
    }}
