package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.speech.SpeechMatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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

    private fun row(id: String, name: String = id, occ: Int = 0) =
        TriggerRow(TriggerDraft(TriggerKey(id, occ), name = name), TriggerServerState.Active)

    @Test fun phraseIsNormalizedOrNullWhenBlank() {
        assertEquals("lights on", TriggerAddVoice.phrase("  Lights   ON. ", en))
        assertNull(TriggerAddVoice.phrase("   ", en))
        assertNull(TriggerAddVoice.phrase(null, en))
        assertNull(TriggerAddVoice.phrase(" ?! ", en))
    }

    @Test fun existingMatchesTheIdOrTheName() {
        val rows = listOf(row("lights on", "Living room"), row("good night", "sleep well"))
        assertEquals("lights on", TriggerAddVoice.existing(rows, "lights on", en)?.draft?.key?.id)
        assertEquals("good night", TriggerAddVoice.existing(rows, "Sleep Well", en)?.draft?.key?.id)
        assertEquals("lights on", TriggerAddVoice.existing(rows, "living   room.", en)?.draft?.key?.id)
        assertNull(TriggerAddVoice.existing(rows, "lights off", en))
        assertNull(TriggerAddVoice.existing(rows, " ", en))
        assertNull(TriggerAddVoice.existing(rows, null, en))
    }

    // the matcher lower-cases with the display locale: "ILIK" is "ılık" in Turkish, "ilik" otherwise
    @Test fun turkishPhraseIsFoundWithTheDisplayLocaleNotTheDeviceDefault() {
        Locale.setDefault(Locale.ENGLISH)
        val rows = listOf(row("ılık"))
        val phrase = TriggerAddVoice.phrase("ILIK", tr)
        assertEquals("ılık", phrase)
        assertNotNull(TriggerAddVoice.existing(rows, phrase, tr))
        // what a default-locale normalizer would have done: a miss
        assertNull(TriggerAddVoice.existing(rows, TriggerAddVoice.phrase("ILIK", en), en))
        assertTrue(TriggerAddVoice.nameTaken(rows, "ILIK", null, tr))
        assertFalse(TriggerAddVoice.nameTaken(rows, "ILIK", null, en))
    }

    @Test fun suggestionIsTheWholePhraseWithoutCutOrDevice() {
        val phrase = "turn on all the lights in the living room please"
        assertTrue(phrase.length > 24)
        val s = AddTriggerState(captured = phrase, deviceIdx = 5, deviceName = "Living room lamp")
        assertEquals(phrase, TriggerAddVoice.suggestion(s))
        assertEquals("", TriggerAddVoice.suggestion(AddTriggerState()))
    }

    @Test fun nameTakenChecksPhraseAndNameOfOtherEntriesOnly() {
        val rows = listOf(row("lights on", "Living room"), row("good night", "Sleep"))
        assertTrue(TriggerAddVoice.nameTaken(rows, " Lights  On ", null, en))
        assertTrue(TriggerAddVoice.nameTaken(rows, "sleep", null, en))
        assertFalse(TriggerAddVoice.nameTaken(rows, "Something else", null, en))
        assertFalse(TriggerAddVoice.nameTaken(rows, "   ", null, en))
        // an entry may keep its own phrase and name
        assertFalse(TriggerAddVoice.nameTaken(rows, "good night", TriggerKey("good night"), en))
        assertFalse(TriggerAddVoice.nameTaken(rows, "Sleep", TriggerKey("good night"), en))
        assertTrue(TriggerAddVoice.nameTaken(rows, "Sleep", TriggerKey("lights on"), en))
    }

    @Test fun entryHasThePhraseAsIdAndTheTrimmedName() {
        val s = AddTriggerState(captured = "lights on", name = "  Lights on ", deviceIdx = 7, deviceName = "Lamp", value = "Level 2", isSceneOrGroup = true)
        val e = TriggerAddVoice.entry(s, "sid", "Home", "pw", true)
        assertEquals("lights on", e.id)
        assertEquals("Lights on", e.name)
        assertEquals(7, e.switchIdx)
        assertEquals("Lamp", e.switchName)
        assertEquals("Level 2", e.value)
        assertTrue(e.isSceneOrGroup)
        assertEquals("pw", e.switchPassword)
        assertTrue(e.isEnabled)
        assertEquals("sid", e.serverId)
        assertEquals("Home", e.serverName)
    }

    @Test fun entryWithoutDeviceIsDisabledAndHoldsNoPassword() {
        val s = AddTriggerState(captured = "lights on", name = "Lights", value = "x", isSceneOrGroup = true)
        val e = TriggerAddVoice.entry(s, null, null, "pw", true)
        assertFalse(e.isEnabled)
        assertEquals("", e.switchPassword)
        assertEquals(0, e.switchIdx)
        assertNull(e.switchName)
        assertNull(e.value)
        assertFalse(e.isSceneOrGroup)
        assertFalse(TriggerAddVoice.entry(s.copy(deviceIdx = 3), null, null, null, false).isEnabled)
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
        assertEquals("Lights\u202E on", row(raw).draft.name)
    }
}
