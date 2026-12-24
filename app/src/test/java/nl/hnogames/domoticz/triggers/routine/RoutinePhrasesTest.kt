package nl.hnogames.domoticz.triggers.routine

import com.google.gson.JsonObject
import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.speech.SpeechMatch
import nl.hnogames.domoticz.speech.SpeechEvent
import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.speech.SpeechReducer
import nl.hnogames.domoticz.speech.SpeechUiState
import nl.hnogames.domoticz.speech.VoiceCandidate
import nl.hnogames.domoticz.speech.VoiceCatalog
import nl.hnogames.domoticz.speech.VoiceGrammar
import nl.hnogames.domoticz.speech.VoiceIndex
import nl.hnogames.domoticz.speech.VoiceIntent
import nl.hnogames.domoticz.speech.VoiceKey
import nl.hnogames.domoticz.speech.VoiceNumberWords
import nl.hnogames.domoticz.speech.VoicePlan
import nl.hnogames.domoticz.speech.VoiceSplit
import nl.hnogames.domoticz.speech.VoiceSplitProblem
import nl.hnogames.domoticz.speech.VoiceTargetKind
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures.routine
import nl.hnogames.domoticz.ui.device.DeviceFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import nl.hnogames.domoticz.ui.triggers.HubItem
import nl.hnogames.domoticz.ui.triggers.RoutineHubInput
import nl.hnogames.domoticz.ui.triggers.RoutineHubSection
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
        RoutinePhrases.lone(routines.toList(), { _, _ -> coded }, Locale.ENGLISH)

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
        assertFalse(routine.actions.single().exact)
    }

    /** What the sheet reads a sentence with several commands from, built as the view model does. */
    private fun read(
        heard: String, routines: List<Routine>, listed: List<SpeechInfo>? = null, serverId: String? = "home",
        serverName: String? = "Home", names: Map<Int, String> = mapOf(1 to "Lamp", 2 to "Kitchen"),
    ): VoicePlan {
        val en = Locale.ENGLISH
        val index = index(listed, *routines.toTypedArray())
        val catalog = VoiceCatalog(
            serverId, names.map { (idx, name) ->
                VoiceCandidate(VoiceKey(VoiceTargetKind.DEVICE, idx), name, DeviceFamily.TOGGLE, null, null)
            }, 0L, serverName,
        )
        val grammar = VoiceGrammar(
            mapOf(VoiceIntent.ON to listOf("turn on {name}")), setOf("the"), "on", "off", en, VoiceNumberWords(
                emptyList(), emptyList(), emptySet(), emptySet(), emptySet(), emptySet(), emptySet(),
            ),
        )
        val claimed = routines.flatMap { r -> r.triggers.map { it.source } }.toSet() + RoutinePhrases.all(routines)
        return VoiceSplit(
            grammar, VoiceIndex(catalog, en), "and", matcher, index.phrases().orEmpty(), claimed, { false },
            RoutinePhrases.lone(routines, { _, _ -> false }, en),
        ).plan(listOf(heard), VoicePlan.None(heard))
    }

    private fun lamp(id: String, phrase: String, name: String = "Lamp", idx: Int = 1) =
        spoken(id, voice(phrase), action().copy(idx = idx, name = name))
            .copy(activeServer = true, serverId = null, serverName = null)

    private fun switched(plan: VoicePlan) = (plan as VoicePlan.Several).steps.map { it.step.key.idx }

    private fun problem(plan: VoicePlan) = (plan as VoicePlan.NotAll).problem

    @Test
    fun aRenamedOrReusedTargetIsNotSwitchedInASentence() {
        val sentence = "movie on and kitchen off"
        assertEquals(listOf(1, 2), switched(read(sentence, listOf(lamp("r1", "movie")))))
        val renamed = mapOf(1 to "Garage relay", 2 to "Kitchen")
        assertEquals(VoiceSplitProblem.PHRASE, problem(read(sentence, listOf(lamp("r1", "movie")), names = renamed)))
        // an old trigger's own action switches whatever its number names, as on its own
        val exact = lamp("r1", "movie").copy(actions = listOf(action().copy(name = "Lamp", exact = true)))
        assertEquals(listOf(1, 2), switched(read(sentence, listOf(exact), names = renamed)))
    }

    @Test
    fun aRoutineOfAnotherServerIsNotAPart() {
        val sentence = "movie on and kitchen off"
        fun pinned(id: String?, name: String?) =
            listOf(lamp("r1", "movie").copy(activeServer = false, serverId = id, serverName = name))
        assertEquals(listOf(1, 2), switched(read(sentence, pinned("home", "Home"))))
        assertEquals(listOf(1, 2), switched(read(sentence, pinned("home", null))))
        // known by name only
        assertEquals(VoiceSplitProblem.PHRASE, problem(read(sentence, pinned(null, "Cabin"))))
        assertEquals(VoiceSplitProblem.PHRASE, problem(read(sentence, pinned(null, "Home"))))
        assertEquals(VoiceSplitProblem.PHRASE, problem(read(sentence, pinned("home", "Cabin"))))
        assertEquals(VoiceSplitProblem.PHRASE, problem(read(sentence, pinned("cabin", "Home"))))
    }

    @Test
    fun phrasesThatDifferInAccentsOnlyRunNothing() {
        val checked = lamp("r2", "cafe", "Kitchen", 2).copy(checks = listOf(RoutineCheck.Weekdays(setOf(1))))
        val routines = listOf(lamp("r1", "caf\u00e9"), checked)
        assertEquals(VoiceSplitProblem.PHRASE, problem(read("cafe on and kitchen off", routines)))
        assertTrue(lone(*routines.toTypedArray()).isEmpty())
    }

    @Test
    fun aRoutineChangedAfterTheCommandsWereShownIsNotRun() {
        val routine = lamp("r1", "movie")
        val steps = (read("movie on and kitchen off", listOf(routine)) as VoicePlan.Several).steps
        assertTrue(RoutinePhrases.stillLone(steps, lone(routine)))
        assertFalse(RoutinePhrases.stillLone(steps, lone(routine.copy(enabled = false))))
        assertFalse(RoutinePhrases.stillLone(steps, lone(routine.copy(checks = listOf(RoutineCheck.Weekdays(setOf(1)))))))
        assertFalse(RoutinePhrases.stillLone(steps, lone(routine, lamp("r2", "movie", "Kitchen", 2))))
        assertFalse(RoutinePhrases.stillLone(steps, emptyList()))
        val several = SpeechUiState.Several("movie on and kitchen off", emptyList(), steps, 0, "home", "Home")
        val refused = SpeechReducer.reduce(several, SpeechEvent.SeveralRefused("Lamp", VoiceSplitProblem.CHANGED))
        assertEquals(SpeechUiState.NotAll("Lamp", VoiceSplitProblem.CHANGED), refused)
    }

    @Test
    fun unreadableRoutinesAreToldAndVoiceStillOpens() {
        val unreadable = object : StartSources by Sources(null, emptyList()) {
            override fun routinesReadable() = false
        }
        val own = StartIndex(unreadable, true, normalize)
        assertTrue(own.routinesUnreadable())
        assertEquals(0, own.phraseCount())
        assertEquals(1, own.readyCount())
        val off = StartIndex(unreadable, false, normalize)
        assertFalse(off.routinesUnreadable())
        assertEquals(0, off.readyCount())
        assertFalse(index(null).routinesUnreadable())
    }

    @Test
    fun aSavedRoutineAppearsInTheHub() {
        assertTrue(save("movie time", "r1") is RoutineSave.Saved)
        val input = RoutineHubInput(store.list(), store::isClaimed, { null }, { false })
        val items = RoutineHubSection.build(null, input, emptyMap(), { true }, 1, 0L)
        assertEquals(1, items.count { it is HubItem.RoutineCard })
    }

    @Test
    fun aPhraseOrAliasOfARoutineIsNotSavedAgain() {
        store.saveEdited(spoken("r1", voice("movie", "cinema")), null, schema2 = true, shareStarters = true, normalize = normalize)
        assertEquals(RoutineSave.SourceUsed, save("movie", "r2"))
        assertEquals(RoutineSave.SourceUsed, save("cinema", "r3"))
        assertEquals(1, (store.list() as RoutineList.Ok).entries.size)
    }
}
