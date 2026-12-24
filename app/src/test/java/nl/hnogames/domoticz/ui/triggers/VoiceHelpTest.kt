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

    private fun row(id: String, name: String = id, idx: Int = 5, device: String = "Lamp", enabled: Boolean = true) =
        TriggerRow(TriggerDraft(TriggerKey(id), name = name, deviceIdx = idx, deviceName = device, enabled = enabled), TriggerServerState.Active)

    private fun lines(rows: List<TriggerRow>, max: Int = VoiceHelp.MAX_PHRASES) = VoiceHelp.lines(rows, "On", "Off", en, max)

    @Test fun noCommandsGivesTheEmptyStateOnly() {
        assertEquals(listOf(VoiceHelpLine.Empty), lines(emptyList()))
    }

    @Test fun disabledCommandsDoNotCount() {
        assertEquals(listOf(VoiceHelpLine.Empty), lines(listOf(row("a", enabled = false))))
    }

    @Test fun phrasesComeWithTheirDeviceThenGrammarAndTip() {
        assertEquals(
            listOf(
                VoiceHelpLine.Phrase("lights", "Lamp", 5),
                VoiceHelpLine.Phrase("night", "Fan", 7),
                VoiceHelpLine.Grammar("on", "off"),
                VoiceHelpLine.Tip,
            ),
            lines(listOf(row("lights"), row("night", idx = 7, device = "Fan"), row("off", enabled = false))),
        )
    }

    @Test fun anUnnamedDeviceKeepsItsIdx() {
        assertEquals(VoiceHelpLine.Phrase("a", null, 9), lines(listOf(row("a", idx = 9, device = "")))[0])
    }

    @Test fun theListIsCappedWithAMoreLine() {
        val rows = (1..11).map { row("p$it") }
        val l = lines(rows)
        assertEquals(VoiceHelp.MAX_PHRASES, l.count { it is VoiceHelpLine.Phrase })
        assertEquals(VoiceHelpLine.More(3), l[VoiceHelp.MAX_PHRASES])
        assertEquals(VoiceHelpLine.Phrase("p8", "Lamp", 5), l[VoiceHelp.MAX_PHRASES - 1])
    }

    @Test fun aPhraseOfARoutineNamesTheRoutine() {
        val used = UsedBy.Routines(listOf("Evening"))
        val l = VoiceHelp.lines(listOf(row("a", idx = 0, device = ""), row("b")), "On", "Off", en, usedBy = { if (it.draft.key.id == "a") used else null })
        assertEquals(VoiceHelpLine.Claimed("a", used), l[0])
        assertEquals(VoiceHelpLine.Phrase("b", "Lamp", 5), l[1])
        assertEquals(VoiceHelpLine.RoutineNote, l[2])
    }

    @Test fun exactlyTheCapHasNoMoreLine() {
        val l = lines((1..VoiceHelp.MAX_PHRASES).map { row("p$it") })
        assertTrue(l.none { it is VoiceHelpLine.More })
        assertEquals(VoiceHelpLine.More(1), lines((1..3).map { row("p$it") }, max = 2).single { it is VoiceHelpLine.More })
    }

    @Test fun phraseAndDeviceAreMadeSafeToShow() {
        val l = lines(listOf(row("x\u202Ey", device = "La\u200Emp")))
        assertEquals(VoiceHelpLine.Phrase("x⟨U+202E⟩y", "La⟨U+200E⟩mp", 5), l[0])
        // the stored text is untouched
        assertEquals("x\u202Ey", row("x\u202Ey").draft.key.id)
    }

    @Test fun aLongPhraseIsCutForDisplay() {
        val shown = (lines(listOf(row("a".repeat(150))))[0] as VoiceHelpLine.Phrase).phrase
        assertEquals(TriggerDisplayText.MAX, shown.length)
        assertTrue(shown.endsWith("…"))
    }

    @Test fun anIdWithNothingVisibleFallsBackToTheName() {
        val r = TriggerRow(TriggerDraft(TriggerKey("   "), name = "Night", deviceIdx = 1, deviceName = "Lamp", enabled = true), TriggerServerState.Active)
        assertEquals("Night", (lines(listOf(r))[0] as VoiceHelpLine.Phrase).phrase)
    }

    @Test fun grammarUsesTheDisplayLocaleWords() {
        val l = VoiceHelp.lines(listOf(row("a")), "AÇIK", "Kapalı", tr)
        assertEquals(VoiceHelpLine.Grammar("açık", "kapalı"), l.single { it is VoiceHelpLine.Grammar })
    }

    @Test fun grammarMatchesWhatTheMatcherSplits() {
        val m = SpeechMatcher("On", "Off", Locale.ENGLISH)
        val g = lines(listOf(row("lights"))).single { it is VoiceHelpLine.Grammar } as VoiceHelpLine.Grammar
        val on = SpeechInfoRow.speech("lights")
        assertEquals(nl.hnogames.domoticz.speech.SpeechAction.ON, (m.match(listOf("lights ${g.on}"), listOf(on)) as nl.hnogames.domoticz.speech.SpeechMatch.Matched).action)
        assertEquals(nl.hnogames.domoticz.speech.SpeechAction.OFF, (m.match(listOf("lights ${g.off}"), listOf(on)) as nl.hnogames.domoticz.speech.SpeechMatch.Matched).action)
    }

    private val builtin = "turn on ‹name›" to "turn off ‹name›"
    private val builtinLines = listOf(
        VoiceHelpLine.Builtin("turn on ‹name›", "turn off ‹name›"), VoiceHelpLine.SaveAs("on"),
        VoiceHelpLine.Several("turn off ‹name›", "turn on ‹name›"), VoiceHelpLine.Safety,
    )

    @Test fun builtinWithNoRowsLeavesOutEmpty() {
        assertEquals(builtinLines, VoiceHelp.lines(emptyList(), "On", "Off", en, builtin = builtin))
        assertEquals(builtinLines, VoiceHelp.lines(listOf(row("a", enabled = false)), "On", "Off", en, builtin = builtin))
    }

    @Test fun builtinComesAfterTheRowsAndEndsTheList() {
        val l = VoiceHelp.lines(listOf(row("lights")), "On", "Off", en, builtin = builtin)
        assertEquals(
            listOf(VoiceHelpLine.Phrase("lights", "Lamp", 5), VoiceHelpLine.Grammar("on", "off"), VoiceHelpLine.Tip) + builtinLines,
            l,
        )
    }

    @Test fun builtinTextIsMadeSafeToShow() {
        val l = VoiceHelp.lines(emptyList(), "On", "Off", en, builtin = "a\u202Eb" to "c")
        assertEquals(VoiceHelpLine.Builtin("a⟨U+202E⟩b", "c"), l[0])
    }

    @Test fun noBuiltinKeepsTheOldOutput() {
        assertEquals(listOf(VoiceHelpLine.Empty), VoiceHelp.lines(emptyList(), "On", "Off", en, builtin = null))
        val rows = listOf(row("lights"), row("night", idx = 7, device = "Fan"))
        assertEquals(lines(rows), VoiceHelp.lines(rows, "On", "Off", en, builtin = null))
        assertTrue(lines(rows).none { it is VoiceHelpLine.Builtin || it is VoiceHelpLine.Safety })
    }

    @Test fun grammarIsLeftOutWhenTheWordsAreMissing() {
        val l = VoiceHelp.lines(listOf(row("a")), "", "", en)
        assertTrue(l.none { it is VoiceHelpLine.Grammar })
        assertEquals(VoiceHelpLine.Tip, l.last())
    }
}

private object SpeechInfoRow {
    fun speech(id: String) = nl.hnogames.domoticz.containers.SpeechInfo().apply { this.id = id; name = id; isEnabled = true }
}
