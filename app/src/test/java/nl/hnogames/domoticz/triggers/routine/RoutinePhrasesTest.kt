package nl.hnogames.domoticz.triggers.routine

import com.google.gson.JsonObject
import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.speech.SpeechMatch
import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.routine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class RoutinePhrasesTest {
    private val matcher = SpeechMatcher("on", "off", Locale.ENGLISH)
    private val normalize: (String?) -> String = matcher::normalize

    private fun data(phrase: String, alias: String) = JsonObject().apply {
        addProperty("phrase", phrase)
        addProperty("alias", alias)
    }

    private fun voice(source: String, alias: String = source, on: Boolean = true) =
        RoutineTrigger(TriggerKind.SPEECH, source, TriggerEvent.FIRE, data = data(source, alias), enabled = on)

    private fun action(command: RoutineCommand = RoutineCommand.FOLLOW_TRIGGER) =
        RoutineAction(1, "Kitchen", false, command, id = "a")

    private fun spoken(id: String, trigger: RoutineTrigger, action: RoutineAction = action()) =
        routine(id).copy(triggers = listOf(trigger), checks = emptyList(), actions = listOf(action))

    private fun entry(phrase: String, on: Boolean = true) = SpeechInfo().apply {
        id = phrase
        name = phrase
        isEnabled = on
        switchIdx = 1
    }

    private class Sources(val list: List<SpeechInfo>?, val stored: List<Routine>) : StartSources {
        override fun nfc() = null
        override fun qr() = null
        override fun wifi() = null
        override fun bluetooth() = null
        override fun beacons() = null
        override fun places() = null
        override fun speech() = list
        override fun routines() = stored
    }

    private fun index(list: List<SpeechInfo>?, vararg routines: Routine, own: Boolean = true) =
        StartIndex(Sources(list, routines.toList()), own, normalize)

    @Test
    fun withoutOwnPhrasesTheListIsAllThereIs() {
        val list = listOf(entry("lamp"))
        val index = index(list, spoken("r1", voice("movie")), own = false)
        assertTrue(index.phrases() === list)
        assertEquals(1, index.phraseCount())
        assertNull(index(null, own = false).phrases())
    }

    @Test
    fun aRoutinesOwnPhraseAndAliasAnswerAndCountOnce() {
        val index = index(listOf(entry("lamp")), spoken("r1", voice("movie", "cinema")))
        for (heard in listOf("movie", "cinema on")) {
            val match = matcher.match(listOf(heard), index.phrases()) as SpeechMatch.Matched
            assertEquals("movie", match.info.id)
            assertEquals(0, match.info.switchIdx)
        }
        assertEquals(2, index.phraseCount())
        assertEquals(listOf("lamp", "movie"), index.shownPhrases()!!.map { it.name })
    }

    @Test
    fun aListedPhraseIsNotRepeated_butARenamedOneAnswersToItsNewName() {
        val index = index(listOf(entry("lamp")), spoken("r1", voice("lamp", "desk")))
        assertEquals(listOf("lamp", "desk"), index.phrases()!!.map { it.name })
        assertEquals(1, index.phraseCount())
    }

    @Test
    fun aSwitchedOffStarterOrEntryStaysSwitchedOff() {
        val index = index(listOf(entry("lamp", on = false)), spoken("r1", voice("lamp")), spoken("r2", voice("movie", on = false)))
        assertTrue(matcher.match(listOf("lamp"), index.phrases()) is SpeechMatch.Disabled)
        assertTrue(matcher.match(listOf("movie"), index.phrases()) is SpeechMatch.Disabled)
    }

    @Test
    fun aPhraseEndingInAnOnWordIsTriedInFull() {
        val index = index(listOf(entry("lights")), spoken("r1", voice("lights on")))
        val match = matcher.match(listOf("lights on"), index.phrases()) as SpeechMatch.Matched
        assertEquals("lights on", match.info.id)
    }

    private fun lone(vararg routines: Routine, coded: Boolean = false) =
        RoutinePhrases.lone(routines.toList(), { _, _ -> coded }, normalize)

    @Test
    fun aPlainSwitchingRoutineMayBeAPart() {
        for (command in listOf(RoutineCommand.ON, RoutineCommand.OFF, RoutineCommand.FOLLOW_TRIGGER)) {
            val phrase = lone(spoken("r1", voice("movie"), action(command))).single()
            assertEquals("movie", phrase.source)
            assertEquals(command, phrase.command)
        }
    }

    @Test
    fun anythingMoreThanSwitchingIsNotAPart() {
        val base = spoken("r1", voice("movie"))
        val tag = RoutineTrigger(TriggerKind.NFC, "t", TriggerEvent.FIRE)
        val more = listOf(
            base.copy(enabled = false),
            base.copy(triggers = listOf(voice("movie", on = false))),
            base.copy(triggers = listOf(voice("movie"), tag)),
            base.copy(triggers = listOf(voice("movie"), voice("film"))),
            base.copy(checks = listOf(RoutineCheck.Weekdays(setOf(1)))),
            base.copy(actions = listOf(action(), action().copy(idx = 2, id = "b"))),
            base.copy(actions = listOf(action(RoutineCommand.TOGGLE))),
            base.copy(actions = listOf(action(RoutineCommand.LEVEL).copy(value = 10.0))),
            base.copy(actions = listOf(action().copy(levelName = "Movie"))),
            base.copy(actions = listOf(action().copy(unconfirmed = true))),
        )
        for (r in more) assertTrue(r.toString(), lone(r).isEmpty())
        assertTrue(lone(base, coded = true).isEmpty())
        // two routines by one name
        assertTrue(lone(base, spoken("r2", voice("other", "movie"))).none { "movie" in it.names })
    }

    private val prefs = FakeRoutinePrefs()
    private val store = RoutineStore(prefs)

    private fun save(phrase: String, id: String) = store.saveEdited(
        RoutinePhrases.routine(entry(phrase), phrase, id), null, schema2 = true, shareStarters = true, normalize = normalize,
    )

    @Test
    fun savingAPhraseMakesOneRoutineThatAnswersToIt() {
        assertTrue(save("movie time", "r1") is RoutineSave.Saved)
        val routine = (store.list() as RoutineList.Ok).entries.filterIsInstance<RoutineEntry.Ready>().single().routine
        assertEquals(TriggerKind.SPEECH, routine.triggers.single().kind)
        assertEquals(RoutineCommand.FOLLOW_TRIGGER, routine.actions.single().command)
        assertTrue(routine.activeServer)
        assertEquals(listOf("r1"), DispatchDecision.of(store, TriggerKind.SPEECH, "movie time", TriggerEvent.FIRE).routineIds)
        assertEquals("movie time", lone(routine).single().source)
    }

    @Test
    fun aPhraseOrAliasOfARoutineIsNotSavedAgain() {
        store.saveEdited(spoken("r1", voice("movie", "cinema")), null, schema2 = true, shareStarters = true, normalize = normalize)
        assertEquals(RoutineSave.SourceUsed, save("movie", "r2"))
        assertEquals(RoutineSave.SourceUsed, save("cinema", "r3"))
        assertEquals(1, (store.list() as RoutineList.Ok).entries.size)
    }
}
