package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.routines.engine.OldPin
import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.routines.engine.LonePhrase
import nl.hnogames.domoticz.routines.engine.RoutineCommand
import nl.hnogames.domoticz.ui.device.DeviceFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class VoiceSplitTest {
    private val en = Locale.ENGLISH
    private val grammar = VoiceGrammar(
        mapOf(
            VoiceIntent.ON to listOf("turn on {name}", "turn {name} on"),
            VoiceIntent.OFF to listOf("turn off {name}", "turn {name} off"),
            VoiceIntent.SET to listOf("set {name} to {value}"),
        ),
        setOf("the", "a"), "on", "off", en,
        VoiceNumberWords(
            ones = listOf("one", "two", "three"), tens = listOf("twenty"), hundred = setOf("hundred"), point = setOf("point"),
            half = setOf("half"), and = setOf("and"), minus = setOf("minus"),
        ),
    )

    private fun cand(
        idx: Int, name: String, family: DeviceFamily = DeviceFamily.TOGGLE, refused: VoiceRefusal? = null,
    ) = VoiceCandidate(VoiceKey(VoiceTargetKind.DEVICE, idx), name, family, refused, null)

    private val candidates = listOf(
        cand(1, "Kitchen"), cand(2, "Hall"), cand(3, "Bedroom"), cand(4, "Black and white lamp"),
        cand(5, "Front door", refused = VoiceRefusal.LOCK), cand(6, "Garage", refused = VoiceRefusal.PROTECTED),
        cand(7, "Study", DeviceFamily.DIMMER), cand(8, "Porch"),
    )

    private fun plan(
        vararg heard: String, commands: List<SpeechInfo> = emptyList(), routinePhrases: Set<String>? = emptySet(),
        catalog: List<VoiceCandidate> = candidates, question: (String) -> Boolean = { it.startsWith("is ") },
    ): VoicePlan {
        val index = VoiceIndex(VoiceCatalog(null, catalog, 0L), en)
        val whole = VoiceInterpreter.interpret(heard.toList(), grammar, index)
        return VoiceSplit(grammar, index, "and", SpeechMatcher("on", "off", en), commands, routinePhrases, question)
            .plan(heard.toList(), whole)
    }

    private fun sends(p: VoicePlan) = (p as VoicePlan.Several).steps.map { it.step.key.idx to it.step.action }

    private fun problem(p: VoicePlan) = (p as VoicePlan.NotAll).problem

    @Test fun eachPartWithItsOwnWord() {
        assertEquals(listOf(1 to VoiceAction.Off, 3 to VoiceAction.On), sends(plan("kitchen off and bedroom on")))
    }

    @Test fun nameWithAndNotSplit() {
        val p = plan("turn on black and white lamp") as VoicePlan.Run
        assertEquals(4, p.steps.single().key.idx)
    }

    @Test fun verbInFrontIsShared() {
        assertEquals(
            listOf(1 to VoiceAction.On, 2 to VoiceAction.On, 3 to VoiceAction.On),
            sends(plan("turn on kitchen and hall and bedroom")),
        )
    }

    @Test fun wordBehindIsNotShared() {
        // "kitchen and hall off": what to do with the kitchen is not said
        assertTrue(plan("kitchen and hall off") !is VoicePlan.Several)
        assertEquals(VoiceSplitProblem.UNCLEAR, problem(plan("kitchen off and hall")))
    }

    @Test fun oneUnclearPartRunsNothing() {
        val p = plan("turn on kitchen and turn on the moon") as VoicePlan.NotAll
        assertEquals(VoiceSplitProblem.UNCLEAR, p.problem)
        assertEquals("turn on the moon", p.part)
    }

    @Test fun refusedPartsRefuseAll() {
        assertEquals(VoiceSplitProblem.LOCK, problem(plan("turn on kitchen and turn on front door")))
        assertEquals(VoiceSplitProblem.PROTECTED, problem(plan("turn on kitchen and garage")))
        assertEquals(VoiceSplitProblem.QUESTION, problem(plan("turn on kitchen and is hall on")))
    }

    @Test fun maxFourParts() {
        assertEquals(4, sends(plan("turn on kitchen and hall and bedroom and porch")).size)
        assertEquals(VoiceSplitProblem.TOO_MANY_PARTS, problem(plan("turn on kitchen and hall and bedroom and porch and study")))
    }

    @Test fun andInANumberDoesNotSplit() {
        val split = VoiceSplit(
            grammar, VoiceIndex(VoiceCatalog(null, candidates, 0L), en), "and", SpeechMatcher("on", "off", en), emptyList(),
            emptySet(), { false },
        )
        assertEquals(listOf("set study to twenty and a half"), split.split("set study to twenty and a half"))
        assertEquals(listOf("set study to 20", "hall off"), split.split("set study to 20 and hall off"))
    }

    @Test fun valueRunsOnlyWithoutDoubt() {
        assertEquals(2, sends(plan("set study to 20 and turn on hall")).size)
        assertEquals(VoiceSplitProblem.NUMBER, problem(plan("set study to 20 and turn on hall", "set study to - 20 and turn on hall")))
        assertEquals(VoiceSplitProblem.NUMBER, problem(plan("set study to 20 and turn on hall", "set study to minus 20 and turn on hall")))
    }

    @Test fun sameDeviceTwoWaysIsRefused() {
        assertEquals(VoiceSplitProblem.CONFLICT, problem(plan("kitchen on and kitchen off")))
        assertEquals(1, sends(plan("kitchen on and kitchen on")).size)
    }

    private fun lamps(room: Int, ids: IntRange) =
        ids.map { cand(it, "Lamp $it").copy(rooms = listOf(room), light = true) }

    @Test fun roomLightsAreAPartWithinTheLimit() {
        val rooms = listOf(VoiceRoom(1, "Attic"), VoiceRoom(2, "Cellar"))
        val all = candidates + lamps(1, 100..101) + lamps(2, 200..228)
        val index = VoiceIndex(VoiceCatalog(null, all, 0L, rooms = rooms), en)
        val withRooms = VoiceGrammar(
            mapOf(VoiceIntent.ON to listOf("turn on {name}")), setOf("the"), "on", "off", en,
            roomPatterns = mapOf(VoiceRoomScope.LIGHTS to listOf("{name} lights"), VoiceRoomScope.ALL to listOf("everything in {name}")),
        )
        fun read(heard: String) = VoiceSplit(
            withRooms, index, "and", SpeechMatcher("on", "off", en), emptyList(), emptySet(), { false },
        ).plan(listOf(heard), VoicePlan.None(heard))

        val p = read("turn on attic lights and hall") as VoicePlan.Several
        assertEquals(listOf(100, 101, 2), p.steps.map { it.step.key.idx })
        assertEquals(listOf(1, 1, null), p.steps.map { it.roomIdx })
        assertEquals(VoiceSplitProblem.TOO_MANY, problem(read("turn on cellar lights and attic lights")))
        assertEquals(VoiceSplitProblem.EVERYTHING, problem(read("turn on hall and everything in attic")))
    }

    private fun saved(phrase: String, idx: Int, value: String? = null) = SpeechInfo().apply {
        id = phrase
        name = phrase
        switchIdx = idx
        isEnabled = true
        this.value = value
    }

    @Test fun savedPhraseWithOnOrOffCanBeAPart() {
        val movie = listOf(saved("movie light", 2))
        assertEquals(
            listOf(2 to VoiceAction.On, 1 to VoiceAction.Off),
            sends(plan("movie light on and kitchen off", commands = movie)),
        )
        // the bare phrase toggles, and a routine's phrase runs its checks: both are said alone
        assertEquals(VoiceSplitProblem.PHRASE, problem(plan("movie light and kitchen off", commands = movie)))
        assertEquals(VoiceSplitProblem.PHRASE, problem(plan("movie light on and kitchen off", commands = movie, routinePhrases = setOf("movie light"))))
        assertEquals(VoiceSplitProblem.PHRASE, problem(plan("kitchen off and bed time", routinePhrases = setOf("bed time"))))
        assertEquals(VoiceSplitProblem.PHRASE, problem(plan("movie light on and kitchen off", commands = movie, routinePhrases = null)))
        assertEquals(
            VoiceSplitProblem.PHRASE,
            problem(plan("movie light on and kitchen off", commands = listOf(saved("movie light", 2, "50")))),
        )
    }

    @Test fun aRoutinePhraseWithAndIsNotTakenApart() {
        assertTrue(plan("kitchen off and hall off", routinePhrases = setOf("kitchen off and hall off")) !is VoicePlan.Several)
    }

    private val sets = candidates + listOf(
        cand(20, "Downstairs group").copy(key = VoiceKey(VoiceTargetKind.GROUP, 20)),
        cand(21, "Upstairs group").copy(key = VoiceKey(VoiceTargetKind.GROUP, 21)),
        cand(22, "Movie scene").copy(key = VoiceKey(VoiceTargetKind.SCENE, 22)),
    )

    @Test fun aSetThatMayHoldAnotherPartIsRefused() {
        for (heard in listOf(
            "turn on downstairs group and turn off hall",
            "turn off downstairs group and turn on upstairs group",
            "turn on downstairs group and set study to 20",
            "turn on movie scene and hall",
        )) assertEquals(heard, VoiceSplitProblem.SCENE_OR_GROUP, problem(plan(heard, catalog = sets)))
        assertEquals(2, sends(plan("turn on downstairs group and hall", catalog = sets)).size)
    }

    @Test fun savedPhrasesAreFoldedLikeTheParts() {
        for (phrase in listOf("mom's lamp", "caf\u00e9 light")) {
            val commands = listOf(saved(phrase, 2))
            val got = plan("$phrase on and kitchen off", commands = commands)
            assertTrue("$phrase $got", got is VoicePlan.Several)
            assertEquals(listOf(2 to VoiceAction.On, 1 to VoiceAction.Off), sends(got))
        }
        // a routine's phrase that is also a device name never falls through to the built-in match
        val named = candidates + cand(9, "Cafe light")
        assertEquals(
            VoiceSplitProblem.PHRASE,
            problem(plan("turn on hall and caf\u00e9 light", routinePhrases = setOf("caf\u00e9 light"), catalog = named)),
        )
    }

    @Test fun aLockInAnyAlternativeRefusesAll() {
        assertEquals(VoiceSplitProblem.LOCK, problem(plan("turn on kitchen and hall", "turn on kitchen and front door")))
        assertEquals(VoiceSplitProblem.LOCK, problem(plan("turn on kitchen and front door", "turn on porch")))
        assertEquals(VoiceSplitProblem.PROTECTED, problem(plan("turn on porch", "turn on kitchen and garage")))
        assertTrue(plan("turn on black and white lamp", "turn on kitchen and front door") is VoicePlan.Run)
    }

    @Test fun aPartWithItsOwnOnOrOffWordDoesNotBorrowTheVerb() {
        assertEquals(VoiceSplitProblem.UNCLEAR, problem(plan("turn on kitchen and off hall")))
        // with a long name, "turn on off ..." would still match it and switch it on
        val long = candidates + cand(9, "Kitchen ceiling spotlights")
        assertEquals(VoiceSplitProblem.UNCLEAR, problem(plan("turn on hall and off kitchen ceiling spotlights", catalog = long)))
    }

    @Test fun aRoutinePhraseClaimedUnderAnotherLanguageIsNotAPart() {
        val tr = Locale("tr")
        val commands = listOf(saved("ISI", 2))
        val index = VoiceIndex(VoiceCatalog(null, candidates, 0L), tr)
        // "\u0131" is the dotless i, what Turkish lower case makes of "I"
        val heard = "\u0131s\u0131 on and kitchen off"
        fun read(routinePhrases: Set<String>) = VoiceSplit(
            grammar, index, "and", SpeechMatcher("on", "off", tr), commands, routinePhrases, { false },
        ).plan(listOf(heard), VoicePlan.None(heard))

        assertEquals(VoiceSplitProblem.PHRASE, problem(read(setOf("isi"))))
        assertEquals(listOf(2 to VoiceAction.On, 1 to VoiceAction.Off), sends(read(emptySet())))
    }

    @Test fun aPhraseStoredWithASharedIdIsAPartOnTheServerWhichHadItUnderThatName_only() {
        val commands = listOf(saved("movie light", 2).apply { serverId = "x"; serverName = "admin" })
        val routine = lonePhrase("movie", 2, serverId = "x").copy(serverName = "admin")
        val index = VoiceIndex(VoiceCatalog("new-admin", candidates, 0L, "admin"), en)
        fun read(heard: String, old: OldPin?, phrases: List<LonePhrase> = emptyList(), held: Set<String> = emptySet()) =
            VoiceSplit(
                grammar, index, "and", SpeechMatcher("on", "off", en), commands, held, { false }, phrases, old,
            ).plan(listOf(heard), VoicePlan.None(heard))
        val saved = "movie light on and kitchen off"
        val lone = "movie on and kitchen off"

        assertTrue(read(saved, OldPin("x", "admin")) is VoicePlan.Several)
        assertTrue(read(lone, OldPin("x", "admin"), listOf(routine), setOf("movie")) is VoicePlan.Several)
        for (old in listOf(null, OldPin("x", "guest"))) {
            assertEquals(VoiceSplitProblem.PHRASE, problem(read(saved, old)))
            assertEquals(VoiceSplitProblem.PHRASE, problem(read(lone, old, listOf(routine), setOf("movie"))))
        }
    }

    private fun lonePhrase(
        name: String, idx: Int, command: RoutineCommand = RoutineCommand.FOLLOW_TRIGGER, serverId: String? = null,
    ) = LonePhrase(
        setOf(name), name, idx, false, command, candidates.firstOrNull { it.key.idx == idx }?.name.orEmpty(), false,
        serverId == null, serverId, null,
    )

    private fun withRoutine(
        heard: String, phrase: LonePhrase, commands: List<SpeechInfo> = emptyList(), name: String = phrase.source,
    ): VoicePlan {
        val index = VoiceIndex(VoiceCatalog(null, candidates, 0L), en)
        return VoiceSplit(
            grammar, index, "and", SpeechMatcher("on", "off", en), commands, setOf(name), { false }, listOf(phrase),
        ).plan(listOf(heard), VoicePlan.None(heard))
    }

    @Test fun aPlainRoutinePhraseIsAPart() {
        assertEquals(
            listOf(2 to VoiceAction.On, 1 to VoiceAction.Off),
            sends(withRoutine("movie on and kitchen off", lonePhrase("movie", 2))),
        )
        // the list entry it was made from is still there
        assertEquals(
            listOf(2 to VoiceAction.On, 1 to VoiceAction.Off),
            sends(withRoutine("movie on and kitchen off", lonePhrase("movie", 2), listOf(saved("movie", 3)))),
        )
        assertEquals(
            listOf(2 to VoiceAction.Off, 1 to VoiceAction.Off),
            sends(withRoutine("movie and kitchen off", lonePhrase("movie", 2, RoutineCommand.OFF))),
        )
        // a phrase that ends in an on word, said in full
        assertEquals(
            listOf(2 to VoiceAction.On, 1 to VoiceAction.Off),
            sends(withRoutine("night on and kitchen off", lonePhrase("night on", 2, RoutineCommand.ON))),
        )
    }

    @Test fun aRoutinePhrasePartHasLimits() {
        fun refused(heard: String, phrase: LonePhrase) = problem(withRoutine(heard, phrase))
        // toggles when said alone, against its fixed word, another server, an unknown device
        assertEquals(VoiceSplitProblem.PHRASE, refused("movie and kitchen off", lonePhrase("movie", 2)))
        assertEquals(VoiceSplitProblem.PHRASE, refused("movie on and kitchen off", lonePhrase("movie", 2, RoutineCommand.OFF)))
        assertEquals(VoiceSplitProblem.PHRASE, refused("movie on and kitchen off", lonePhrase("movie", 2, serverId = "other")))
        assertEquals(VoiceSplitProblem.PHRASE, refused("movie on and kitchen off", lonePhrase("movie", 99)))
        assertEquals(VoiceSplitProblem.LOCK, refused("movie on and kitchen off", lonePhrase("movie", 5)))
        assertEquals(VoiceSplitProblem.PROTECTED, refused("movie on and kitchen off", lonePhrase("movie", 6)))
        // held by a routine that is not a plain one
        assertEquals(VoiceSplitProblem.PHRASE, problem(plan("movie on and kitchen off", routinePhrases = setOf("movie"))))
    }

    @Test fun aLaterAlternativeWithoutAndNamingALockRefusesAll() {
        val sentence = "turn on kitchen and hall"
        assertEquals(VoiceSplitProblem.LOCK, problem(plan(sentence, "turn on front door")))
        assertEquals(VoiceSplitProblem.LOCK, problem(plan(sentence, "front door")))
        assertEquals(VoiceSplitProblem.PROTECTED, problem(plan(sentence, "turn on garage")))
        // also when another alternative would run on its own
        assertEquals(VoiceSplitProblem.LOCK, problem(plan(sentence, "turn on porch", "turn on front door")))
        assertEquals(2, sends(plan(sentence, "turn on the moon")).size)
        // a single command stays as it was
        assertTrue(plan("turn on porch", "turn on front door") is VoicePlan.Run)
    }
}
