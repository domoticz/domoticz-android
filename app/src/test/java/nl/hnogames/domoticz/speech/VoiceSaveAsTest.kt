package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.triggers.TriggerDraft
import nl.hnogames.domoticz.ui.triggers.TriggerKey
import nl.hnogames.domoticz.ui.triggers.TriggerRow
import nl.hnogames.domoticz.ui.triggers.TriggerServerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class VoiceSaveAsTest {
    private val en = Locale.ENGLISH
    private val matcher = SpeechMatcher("On", "Off", en)
    private val grammar = VoiceTemplates.grammar(
        "turn on {name}|turn {name} on", "turn off {name}|turn {name} off", "", "", "the", "On", "Off", en,
        VoiceNumberWords.NONE, VoiceUnits.NONE, "{name} lights",
    )
    private val lamp = VoiceKey(VoiceTargetKind.DEVICE, 5)
    private fun cand(idx: Int, name: String) =
        VoiceCandidate(VoiceKey(VoiceTargetKind.DEVICE, idx), name, DeviceFamily.TOGGLE, null, null)
    private val index = VoiceIndex(
        VoiceCatalog(
            null,
            listOf(cand(1, "Kitchen"), cand(3, "Bedroom"), cand(5, "Lamp"), cand(6, "Beam").copy(rooms = listOf(1), light = true)),
            0L, rooms = listOf(VoiceRoom(1, "Attic")),
        ),
        en,
    )
    private val saver = VoiceSaveAs("On", "Off", grammar, en, matcher::normalize, index, "and") { it.startsWith("is ") }

    private fun step(action: VoiceAction, key: VoiceKey = lamp) = VoiceStep(key, "Lamp", action)

    private fun offer(heard: String, action: VoiceAction = VoiceAction.On, key: VoiceKey = lamp) =
        saver.offer(heard, step(action, key), "srv", "Home")

    private fun row(phrase: String) =
        TriggerRow(TriggerDraft(TriggerKey(phrase, 0), name = phrase, deviceIdx = 9), TriggerServerState.Active)

    private fun check(raw: String, rows: List<TriggerRow> = emptyList(), claimed: Set<String> = emptySet()) =
        saver.check(raw, offer("lamp on")!!, rows, claimed)

    @Test fun theSavedPhraseDoesTheSameAgain() {
        for ((heard, action) in listOf(
            "Lamp on" to VoiceAction.On, "turn on the lamp" to VoiceAction.On, "turn the lamp off" to VoiceAction.Off,
        )) {
            val offer = offer(heard, action)!!
            val entry = (saver.check(offer.phrase, offer, emptyList(), emptySet()) as VoiceSaveCheck.Ok).entry
            val match = matcher.match(listOf("${offer.phrase} ${offer.word}"), listOf(entry)) as SpeechMatch.Matched
            assertEquals(if (action == VoiceAction.On) SpeechAction.ON else SpeechAction.OFF, match.action)
        }
    }

    @Test fun theSuggestionIsNeverABuiltInCommand() {
        assertEquals("lamp", offer("turn on the lamp")!!.phrase)
        assertEquals("lamp", offer("lamp on")!!.phrase)
        assertEquals("turn the lamp", offer("turn the lamp on")!!.phrase)
    }

    @Test fun roomsAndValuesAreNotOffered() {
        assertNull(offer("kitchen on", key = VoiceKey(VoiceTargetKind.ROOM, 2)))
        assertNull(offer("set lamp to 40", VoiceAction.Value(VoiceIntent.LEVEL, VoiceValue(40.toBigDecimal(), VoiceUnit.PERCENT))))
    }

    @Test fun theEntryKeepsTheServerAndNoPassword() {
        val entry = (check("Movie Light") as VoiceSaveCheck.Ok).entry
        assertEquals("movie light", entry.id)
        assertEquals(5, entry.switchIdx)
        assertEquals("srv", entry.serverId)
        assertEquals("", entry.switchPassword)
        assertTrue(entry.isEnabled)
    }

    @Test fun takenAndShadowingPhrasesAreRefused() {
        assertEquals(VoiceSaveCheck.Exists("movie"), check("Movie", listOf(row("movie"))))
        assertEquals(VoiceSaveCheck.Exists("movie off"), check("movie", listOf(row("movie off"))))
        assertEquals(VoiceSaveCheck.Exists("movie on"), check("movie", claimed = setOf("movie on")))
        assertTrue(check("turn on lamp") is VoiceSaveCheck.Unusable)
        assertTrue(check("lamp off") is VoiceSaveCheck.Unusable)
        assertTrue(check("...") is VoiceSaveCheck.Unusable)
        assertTrue(check("a".repeat(201)) is VoiceSaveCheck.Unusable)
    }

    @Test fun aPhraseNeverTakesTheNameOfSomethingElse() {
        for (typed in listOf("bedroom", "the kitchen", "attic")) assertTrue(typed, check(typed) is VoiceSaveCheck.Unusable)
        assertTrue(check("lamp") is VoiceSaveCheck.Ok)
        assertEquals("lamp", offer("bedroom on")!!.phrase)
    }

    @Test fun aRoomSaidThroughAPatternIsNotTaken() {
        assertTrue(check("attic lights") is VoiceSaveCheck.Unusable)
    }

    @Test fun aPhraseThatReadsAsSeveralCommandsIsRefused() {
        for (typed in listOf("kitchen off and bedroom", "movie and turn on lamp"))
            assertTrue(typed, check(typed) is VoiceSaveCheck.Unusable)
        assertTrue(check("salt and pepper") is VoiceSaveCheck.Ok)
    }

    @Test fun aQuestionWordInFrontIsRefused() {
        assertTrue(check("is movie time") is VoiceSaveCheck.Unusable)
    }

    @Test fun theOfferSurvivesTheSavedState() {
        val offer = offer("lamp on")!!
        assertEquals(offer, VoiceSaveAs.decode(VoiceSaveAs.encode(offer)))
        assertNull(VoiceSaveAs.decode("garbage"))
    }

    @Test fun aConfirmedPhraseIsNotOfferedAgainWhileItIsSaved() {
        val offer = offer("lamp on")!!
        val sent = SpeechUiState.Sent("Lamp", SpeechAction.ON, save = offer)
        val saving = SpeechReducer.reduce(sent, SpeechEvent.SaveStarted)
        assertEquals(sent.copy(save = null, saving = true), saving)
        assertEquals(sent.copy(save = null, note = "n"), SpeechReducer.reduce(saving, SpeechEvent.Saved(offer, "n", saved = true)))
        assertEquals(sent.copy(note = "n"), SpeechReducer.reduce(saving, SpeechEvent.Saved(offer, "n", saved = false)))
        assertEquals(SpeechUiState.Idle, SpeechReducer.reduce(SpeechUiState.Idle, SpeechEvent.SaveStarted))
    }

    @Test fun onlyASentCommandTakesAnOfferAndUndoDropsIt() {
        val offer = offer("lamp on")!!
        val sent = SpeechUiState.Sent("Lamp", SpeechAction.ON, undoUntil = 10L)
        val offered = SpeechReducer.reduce(sent, SpeechEvent.SaveOffer(offer))
        assertEquals(sent.copy(save = offer), offered)
        assertEquals(SpeechUiState.Idle, SpeechReducer.reduce(SpeechUiState.Idle, SpeechEvent.SaveOffer(offer)))
        assertEquals(SpeechUiState.UndoSending("Lamp"), SpeechReducer.reduce(offered, SpeechEvent.UndoStart))
        assertEquals(sent.copy(note = "n"), SpeechReducer.reduce(offered, SpeechEvent.Saved(offer, "n", saved = true)))
        assertEquals(
            sent.copy(save = offer, note = "n"), SpeechReducer.reduce(offered, SpeechEvent.Saved(offer, "n", saved = false)),
        )
    }
}
