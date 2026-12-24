package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.speech.SpeechMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class VoiceHelpTest {
    @Test
    fun questionExamplesUseTheUsersOwnDevicesAndNeverALock() {
        fun device(idx: Int, name: String, refused: nl.hnogames.domoticz.speech.VoiceRefusal?) =
            nl.hnogames.domoticz.speech.VoiceCandidate(
                nl.hnogames.domoticz.speech.VoiceKey(nl.hnogames.domoticz.speech.VoiceTargetKind.DEVICE, idx), name,
                nl.hnogames.domoticz.ui.device.DeviceFamily.TOGGLE, refused, null,
            )
        val catalog = nl.hnogames.domoticz.speech.VoiceCatalog(
            "srv", listOf(device(1, "Back door", nl.hnogames.domoticz.speech.VoiceRefusal.LOCK), device(2, "Lamp", null)), 0L,
        )
        assertEquals(
            listOf("is Lamp on"),
            VoiceHelp.questionLine(catalog, "is {name} on", "how warm is {name}", "what is {name} set to", "how much power")!!.examples,
        )
    }

    private val en: (String?) -> String = SpeechMatcher("on", "off", Locale.ENGLISH)::normalize
    private val tr: (String?) -> String = SpeechMatcher("açık", "kapalı", Locale.forLanguageTag("tr"))::normalize

    private fun phrase(text: String) = VoiceHelpPhrase(text, listOf("Evening"))
    private fun line(text: String) = VoiceHelpLine.Phrase(text, listOf("Evening"))
    private fun entry(source: String, label: String = source, enabled: Boolean = true) =
        nl.hnogames.domoticz.containers.SpeechInfo().apply { id = source; name = label; isEnabled = enabled }
    private fun listed(vararg entries: nl.hnogames.domoticz.containers.SpeechInfo, normalize: (String?) -> String = en) =
        VoiceHelp.phrases(nl.hnogames.domoticz.triggers.routine.RoutineList.Missing, entries.toList(), normalize).map { it.phrase }

    private fun lines(phrases: List<VoiceHelpPhrase>, max: Int = VoiceHelp.MAX_PHRASES) = VoiceHelp.lines(phrases, "On", "Off", en, max)

    @Test fun noCommandsGivesTheEmptyStateOnly() {
        assertEquals(listOf(VoiceHelpLine.Empty), lines(emptyList()))
    }

    @Test fun disabledCommandsDoNotCount() {
        assertEquals(emptyList<String>(), listed(entry("a", enabled = false)))
    }

    @Test fun phrasesComeWithTheirRoutinesThenGrammarAndTip() {
        assertEquals(
            listOf(
                line("lights"), line("night"), VoiceHelpLine.RoutineNote,
                VoiceHelpLine.Grammar("on", "off"), VoiceHelpLine.Tip,
            ),
            lines(listOf(phrase("lights"), phrase("night"))),
        )
    }

    @Test fun theListIsCappedWithAMoreLine() {
        val l = lines((1..11).map { phrase("p$it") })
        assertEquals(VoiceHelp.MAX_PHRASES, l.count { it is VoiceHelpLine.Phrase })
        assertEquals(line("p8"), l[VoiceHelp.MAX_PHRASES - 1])
        assertEquals(VoiceHelpLine.RoutineNote, l[VoiceHelp.MAX_PHRASES])
        assertEquals(VoiceHelpLine.More(3), l[VoiceHelp.MAX_PHRASES + 1])
    }

    @Test fun aPhraseOfARoutineNamesTheRoutine() {
        val starter = nl.hnogames.domoticz.triggers.routine.RoutineTrigger(
            nl.hnogames.domoticz.triggers.TriggerKind.SPEECH, "a", nl.hnogames.domoticz.triggers.TriggerEvent.FIRE,
        )
        val routine = nl.hnogames.domoticz.triggers.routine.Routine(
            name = "Evening", serverId = null, serverName = "S", triggers = listOf(starter), checks = emptyList(),
            actions = emptyList(), enabled = true, id = "r1",
        )
        val list = nl.hnogames.domoticz.triggers.routine.RoutineList.Ok(
            listOf(nl.hnogames.domoticz.triggers.routine.RoutineEntry.Ready(routine)), false, com.google.gson.JsonObject(),
        )
        assertEquals(
            listOf(VoiceHelpPhrase("a", listOf("Evening")), VoiceHelpPhrase("b", emptyList())),
            VoiceHelp.phrases(list, listOf(entry("a"), entry("b")), en),
        )
    }

    @Test fun exactlyTheCapHasNoMoreLine() {
        val l = lines((1..VoiceHelp.MAX_PHRASES).map { phrase("p$it") })
        assertTrue(l.none { it is VoiceHelpLine.More })
        assertEquals(VoiceHelpLine.More(1), lines((1..3).map { phrase("p$it") }, max = 2).single { it is VoiceHelpLine.More })
    }

    @Test fun aPhraseIsMadeSafeToShow() {
        assertEquals(listOf("x⟨U+202E⟩y"), listed(entry("x\u202Ey")))
        // the name fallback is made safe too
        assertEquals(listOf("x⟨U+202E⟩y"), listed(entry("   ", "x\u202Ey")))
    }

    @Test fun aLongPhraseIsCutForDisplay() {
        val shown = listed(entry("a".repeat(150))).single()
        assertEquals(TriggerDisplayText.MAX, shown.length)
        assertTrue(shown.endsWith("…"))
    }

    @Test fun anIdWithNothingVisibleFallsBackToTheName() {
        assertEquals(listOf("Night"), listed(entry("   ", "Night")))
    }

    @Test fun aPhraseIsShownAsTheDisplayLanguageHearsIt() {
        assertEquals(listOf("ılık"), listed(entry("ILIK"), normalize = tr))
    }

    @Test fun grammarUsesTheDisplayLocaleWords() {
        val l = VoiceHelp.lines(listOf(phrase("a")), "AÇIK", "Kapalı", tr)
        assertEquals(VoiceHelpLine.Grammar("açık", "kapalı"), l.single { it is VoiceHelpLine.Grammar })
    }

    @Test fun grammarMatchesWhatTheMatcherSplits() {
        val m = SpeechMatcher("On", "Off", Locale.ENGLISH)
        val g = lines(listOf(phrase("lights"))).single { it is VoiceHelpLine.Grammar } as VoiceHelpLine.Grammar
        val on = entry("lights")
        assertEquals(nl.hnogames.domoticz.speech.SpeechAction.ON, (m.match(listOf("lights ${g.on}"), listOf(on)) as nl.hnogames.domoticz.speech.SpeechMatch.Matched).action)
        assertEquals(nl.hnogames.domoticz.speech.SpeechAction.OFF, (m.match(listOf("lights ${g.off}"), listOf(on)) as nl.hnogames.domoticz.speech.SpeechMatch.Matched).action)
    }

    private val builtin = "turn on ‹name›" to "turn off ‹name›"
    private val builtinLines = listOf(
        VoiceHelpLine.Builtin("turn on ‹name›", "turn off ‹name›"), VoiceHelpLine.SaveAs("on"),
        VoiceHelpLine.Several("turn off ‹name›", "turn on ‹name›"), VoiceHelpLine.Safety,
    )

    @Test fun builtinWithNoPhrasesLeavesOutEmpty() {
        assertEquals(builtinLines, VoiceHelp.lines(emptyList(), "On", "Off", en, builtin = builtin))
    }

    @Test fun builtinComesAfterThePhrasesAndEndsTheList() {
        val l = VoiceHelp.lines(listOf(phrase("lights")), "On", "Off", en, builtin = builtin)
        assertEquals(
            listOf(line("lights"), VoiceHelpLine.RoutineNote, VoiceHelpLine.Grammar("on", "off"), VoiceHelpLine.Tip) + builtinLines,
            l,
        )
    }

    @Test fun builtinTextIsMadeSafeToShow() {
        val l = VoiceHelp.lines(emptyList(), "On", "Off", en, builtin = "a\u202Eb" to "c")
        assertEquals(VoiceHelpLine.Builtin("a⟨U+202E⟩b", "c"), l[0])
    }

    @Test fun noBuiltinAddsNothing() {
        assertEquals(listOf(VoiceHelpLine.Empty), VoiceHelp.lines(emptyList(), "On", "Off", en, builtin = null))
        val phrases = listOf(phrase("lights"), phrase("night"))
        assertTrue(lines(phrases).none { it is VoiceHelpLine.Builtin || it is VoiceHelpLine.Safety })
    }

    @Test fun grammarIsLeftOutWhenTheWordsAreMissing() {
        val l = VoiceHelp.lines(listOf(phrase("a")), "", "", en)
        assertTrue(l.none { it is VoiceHelpLine.Grammar })
        assertEquals(VoiceHelpLine.Tip, l.last())
    }
}
