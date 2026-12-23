package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class VoiceInterpreterTest {
    private val en = Locale.ENGLISH
    private val grammar = VoiceGrammar(
        mapOf(
            VoiceIntent.ON to listOf("turn on {name}", "turn {name} on"),
            VoiceIntent.OFF to listOf("turn off {name}", "turn {name} off"),
        ),
        setOf("the", "please"), "on", "off", en,
    )

    private fun cand(
        idx: Int, name: String, family: DeviceFamily = DeviceFamily.TOGGLE,
        kind: VoiceTargetKind = VoiceTargetKind.DEVICE, refused: VoiceRefusal? = null,
    ) = VoiceCandidate(VoiceKey(kind, idx), name, family, refused, null)

    private fun plan(vararg heard: String, candidates: List<VoiceCandidate>) =
        VoiceInterpreter.interpret(heard.toList(), grammar, VoiceCatalog(null, candidates, 0L), en)

    private fun step(p: VoicePlan) = (p as VoicePlan.Run).steps.single()

    @Test fun onAndOffRun() {
        val c = listOf(cand(1, "Kitchen light"), cand(2, "Hall"))
        assertEquals(VoiceAction.On, step(plan("turn on the kitchen light", candidates = c)).action)
        assertEquals(1, step(plan("turn on the kitchen light", candidates = c)).key.idx)
        assertEquals(VoiceAction.Off, step(plan("kitchen light off", candidates = c)).action)
        assertEquals(VoiceAction.On, step(plan("turn kitchen light on", candidates = c)).action)
    }

    @Test fun sensorNotControllable() {
        val c = listOf(cand(1, "Temperature", DeviceFamily.SENSOR))
        assertTrue(plan("turn on temperature", candidates = c) is VoicePlan.None)
    }

    @Test fun sceneOffNotOffered() {
        val c = listOf(cand(1, "Movie", DeviceFamily.SCENE, VoiceTargetKind.SCENE))
        assertTrue(plan("turn off movie", candidates = c) is VoicePlan.None)
        assertEquals(VoiceKey(VoiceTargetKind.SCENE, 1), step(plan("turn on movie", candidates = c)).key)
    }

    @Test fun lockRefusedEvenIfSecondBestOk() {
        val c = listOf(cand(1, "Front door", refused = VoiceRefusal.LOCK), cand(2, "Front door light"))
        assertEquals(VoicePlan.Refused("Front door", VoiceRefusal.LOCK), plan("turn on front door", candidates = c))
    }

    @Test fun lockRefusedAlsoWhenItsFamilyIsNotControllable() {
        val c = listOf(cand(1, "Alarm", DeviceFamily.SECURITY, refused = VoiceRefusal.LOCK))
        assertEquals(VoicePlan.Refused("Alarm", VoiceRefusal.LOCK), plan("turn off alarm", candidates = c))
    }

    @Test fun protectedRefused() {
        val c = listOf(cand(1, "Garage", refused = VoiceRefusal.PROTECTED))
        assertEquals(VoicePlan.Refused("Garage", VoiceRefusal.PROTECTED), plan("turn on garage", candidates = c))
        val d = DeviceFixtures.device()
        assertEquals(
            VoiceRefusal.PROTECTED,
            VoicePolicy.refusal(d.switchTypeVal, d.switchType, d.type, d.subType, true)
        )
        assertNull(VoicePolicy.refusal(d.switchTypeVal, d.switchType, d.type, d.subType, false))
        val lock = DeviceFixtures.device(switchTypeVal = 19)
        assertEquals(
            VoiceRefusal.LOCK,
            VoicePolicy.refusal(lock.switchTypeVal, lock.switchType, lock.type, lock.subType, true)
        )
    }

    @Test fun bestAlternativeChosen() {
        val c = listOf(cand(1, "Kitchen light"), cand(2, "Hall"))
        // the first alternative is a poor hearing; the second is exact
        val p = plan("turn on kitchen lite", "turn on kitchen light", candidates = c)
        assertEquals(1, step(p).key.idx)
        assertTrue(plan("turn on hall", "turn on kitchen light", candidates = c).let { step(it).key.idx == 2 })
    }

    @Test fun tieKeepsTheEarlierAlternative() {
        val c = listOf(cand(1, "Kitchen"), cand(2, "Hall"))
        assertEquals(2, step(plan("turn on hall", "turn on kitchen", candidates = c)).key.idx)
    }

    @Test fun closeNamesAsk() {
        val c = listOf(cand(1, "Lamp left"), cand(2, "Lamp lift"), cand(3, "Hall"))
        val p = plan("turn on lamp lft", candidates = c)
        assertTrue(p is VoicePlan.Ask)
    }

    @Test fun lamp2NameNotSplitOddly() {
        val c = listOf(cand(1, "Lamp"), cand(2, "Lamp 2"))
        assertEquals(2, step(plan("turn on lamp 2", candidates = c)).key.idx)
        assertEquals(2, step(plan("lamp 2 off", candidates = c)).key.idx)
        assertEquals(1, step(plan("lamp off", candidates = c)).key.idx)
    }

    @Test fun nothingHeardIsNone() {
        assertEquals(VoicePlan.None("what time is it"), plan("what time is it", candidates = listOf(cand(1, "Lamp"))))
        assertEquals(VoicePlan.None(""), plan(candidates = emptyList()))
    }

    @Test fun anAlternativeOver120CharsIsSkippedAndAShorterOneStillRuns() {
        val c = listOf(cand(1, "Lamp"))
        val long = "turn on lamp " + "x".repeat(108)
        assertEquals(121, long.length)
        assertEquals(VoicePlan.None(long.take(120)), plan(long, candidates = c))
        assertEquals(1, step(plan(long, "turn on lamp", candidates = c)).key.idx)
    }

    @Test fun anAlternativeOf13WordsIsSkippedAndAShorterOneStillRuns() {
        val c = listOf(cand(1, "Lamp"))
        val words13 = "turn on lamp " + (1..10).joinToString(" ") { "w" }
        assertEquals(13, words13.split(' ').size)
        assertTrue(plan(words13, candidates = c) is VoicePlan.None)
        assertEquals(1, step(plan(words13, "turn on lamp", candidates = c)).key.idx)
    }

    @Test fun onlyTheFirstFiveAlternativesAreUsed() {
        val c = listOf(cand(1, "Lamp"))
        val junk = Array(5) { "nothing here $it" }
        assertTrue(plan(*junk, "turn on lamp", candidates = c) is VoicePlan.None)
        assertEquals(1, step(plan(*junk.copyOfRange(0, 4), "turn on lamp", candidates = c)).key.idx)
    }

    @Test fun anAskNeverOffersARefusedCandidate() {
        val c = listOf(
            cand(1, "Hall light"), cand(2, "Hall lights"), cand(3, "Hall lamp", refused = VoiceRefusal.PROTECTED),
        )
        var asks = 0
        for (heard in listOf("turn on hall light", "turn on hall lamps", "turn on hall")) {
            val p = plan(heard, candidates = c)
            if (p is VoicePlan.Ask) {
                asks++
                assertTrue(heard, p.choices.none { it.refused != null })
            }
        }
        assertTrue("at least one case must be an Ask", asks > 0)
    }

    @Test fun differentNumbersNeverRun() {
        val c = listOf(cand(1, "Lamp 1"))
        val p = plan("turn on lamp 2", candidates = c)
        assertTrue(p.toString(), p is VoicePlan.Ask)
        assertEquals(1, (p as VoicePlan.Ask).choices.single().key.idx)
    }

    // region value commands

    private val valued = VoiceGrammar(
        mapOf(
            VoiceIntent.ON to listOf("turn on {name}"),
            VoiceIntent.LEVEL to listOf("dim {name} to {value}"),
            VoiceIntent.SETPOINT to listOf("heat {name} to {value}"),
            VoiceIntent.SET to listOf("set {name} to {value}"),
        ),
        setOf("the", "please"), "on", "off", en, VoiceTestWords.words, VoiceTestWords.units,
    )

    private fun vplan(vararg heard: String, candidates: List<VoiceCandidate>) =
        VoiceInterpreter.interpret(heard.toList(), valued, VoiceCatalog(null, candidates, 0L), en)

    private fun num(s: String, unit: VoiceUnit = VoiceUnit.NONE) = VoiceValue(java.math.BigDecimal(s), unit)

    private val lamp = cand(1, "Lamp", DeviceFamily.DIMMER)
    private val heat = cand(2, "Heating", DeviceFamily.THERMOSTAT)

    @Test fun aLevelRunsOnADimmer() {
        val s = step(vplan("dim the lamp to forty percent", candidates = listOf(lamp, heat)))
        assertEquals(1, s.key.idx)
        assertEquals(VoiceAction.Value(VoiceIntent.LEVEL, num("40", VoiceUnit.PERCENT)), s.action)
    }

    private val freezer = cand(3, "Freezer", DeviceFamily.THERMOSTAT)

    @Test fun aNegativeSetpointRuns() {
        val s = step(vplan("heat freezer to -18", candidates = listOf(freezer)))
        assertEquals(VoiceAction.Value(VoiceIntent.SETPOINT, num("-18")), s.action)
        assertEquals(VoiceAction.Value(VoiceIntent.SETPOINT, num("-18")), step(vplan("set freezer to -18", candidates = listOf(freezer))).action)
    }

    @Test fun aNegativeSetpointWithAUnicodeMinusKeepsItsSign() {
        val s = step(vplan("set freezer to \u221218", candidates = listOf(freezer)))
        assertEquals(VoiceAction.Value(VoiceIntent.SETPOINT, num("-18")), s.action)
    }

    @Test fun aLostMinusNeverGivesAPositiveValue() {
        for (said in listOf("set freezer to - 18", "set freezer to-18", "heat freezer to \u2212 18")) {
            assertTrue(said, vplan(said, candidates = listOf(freezer)) is VoicePlan.None)
        }
    }

    @Test fun aLostMinusInAnyAlternativeBlocksTheValueInEveryAlternative() {
        for (heard in listOf(listOf("set freezer to - 18", "set freezer to 18"), listOf("set freezer to 18", "set freezer to - 18"))) {
            assertTrue(heard.toString(), VoiceInterpreter.interpret(heard, valued, VoiceCatalog(null, listOf(freezer), 0L), en) is VoicePlan.None)
        }
    }

    @Test fun aMinusWordInOneAlternativeAndAPositiveNumberInAnotherNeverRunsAValue() {
        for (heard in listOf(listOf("set freezer to 18", "set freezer to minus 18"), listOf("set freezer to minus 18", "set freezer to 18"),
            listOf("set freezer to 18", "set freezer to minus eighteen"), listOf("set freezer to minus eighteen", "set freezer to 18"))) {
            assertTrue(heard.toString(), VoiceInterpreter.interpret(heard, valued, VoiceCatalog(null, listOf(freezer), 0L), en) is VoicePlan.None)
        }
    }

    @Test fun aMinusWordStillLetsOnAndOffRunWhenTheSignIsInDoubt() {
        val p = vplan("set freezer to 18", "set freezer to minus eighteen", "turn on freezer", candidates = listOf(cand(3, "Freezer")))
        assertEquals(VoiceAction.On, step(p).action)
    }

    @Test fun aMinusWordThatAllAlternativesAgreeOnStillRuns() {
        assertEquals(VoiceAction.Value(VoiceIntent.SETPOINT, num("-18")), step(vplan("set freezer to minus eighteen", candidates = listOf(freezer))).action)
        assertEquals(VoiceAction.Value(VoiceIntent.SETPOINT, num("-18")), step(vplan("set freezer to minus eighteen", "set freezer to minus eighteen", candidates = listOf(freezer))).action)
    }

    @Test fun aMinusInASkippedAlternativeStillBlocksThePositiveValue() {
        val name = "old big chest freezer behind back garden shed door"
        val c = listOf(cand(3, name, DeviceFamily.THERMOSTAT))
        val said = "set $name to 18"
        val sibling = "set $name to minus 18"
        assertEquals(VoiceInterpreter.MAX_TOKENS, VoiceText.tokens(said).size)
        assertEquals(VoiceInterpreter.MAX_TOKENS + 1, VoiceText.tokens(sibling).size)
        assertEquals(VoiceAction.Value(VoiceIntent.SETPOINT, num("18")), step(vplan(said, candidates = c)).action)
        assertTrue(vplan(said, sibling, candidates = c) is VoicePlan.None)
        assertTrue(vplan(sibling, said, candidates = c) is VoicePlan.None)
    }

    @Test fun aNegativeNumberInAnOverLongAlternativeStillBlocksThePositiveValue() {
        val padding = " x".repeat(VoiceInterpreter.MAX_CHARS)
        for (sibling in listOf("set freezer to -18$padding", "set freezer to minus eighteen$padding")) {
            assertTrue(sibling, vplan("set freezer to 18", sibling, candidates = listOf(freezer)) is VoicePlan.None)
        }
    }

    @Test fun aMinusWordBeforeDigitsRunsTheNegativeValue() {
        for (said in listOf("set freezer to minus 18", "set freezer to minus 18 degrees")) {
            val unit = if (said.endsWith("degrees")) VoiceUnit.DEGREES else VoiceUnit.NONE
            assertEquals(said, VoiceAction.Value(VoiceIntent.SETPOINT, num("-18", unit)), step(vplan(said, candidates = listOf(freezer))).action)
        }
    }

    @Test fun positiveOnlyAlternativesStillRun() {
        assertEquals(VoiceAction.Value(VoiceIntent.SETPOINT, num("18")), step(vplan("set freezer to 18", "set freezer to eighteen", candidates = listOf(freezer))).action)
    }

    @Test fun aLostMinusStillLetsOnAndOffRun() {
        val p = vplan("set freezer to - 18", "turn on freezer", candidates = listOf(cand(3, "Freezer")))
        assertEquals(VoiceAction.On, step(p).action)
    }

    @Test fun aDashBeforeADecimalPointOrASpelledNumberNeverGivesAPositiveValue() {
        for (said in listOf("set freezer to -.5", "set freezer to -,5", "set freezer to -eighteen", "set freezer to \u2212 eighteen", "set freezer to - eighteen")) {
            assertTrue(said, vplan(said, "set freezer to 18", candidates = listOf(freezer)) is VoicePlan.None)
        }
    }

    @Test fun aNumberStartingWithItsDecimalMarkGivesNoValue() {
        for (said in listOf("set freezer to .5", "set freezer to ,5", "set freezer to minus .5", "set freezer to minus ,5", "set freezer to.5")) {
            assertTrue(said, vplan(said, candidates = listOf(freezer)) is VoicePlan.None)
            assertTrue(said, vplan(said, "set freezer to 5", candidates = listOf(freezer)) is VoicePlan.None)
            assertTrue(said, vplan("set freezer to 5", said, candidates = listOf(freezer)) is VoicePlan.None)
        }
        assertEquals(VoiceAction.On, step(vplan("set freezer to .5", "turn on freezer", candidates = listOf(cand(3, "Freezer")))).action)
        assertEquals(VoiceAction.On, step(vplan("turn on freezer", "set freezer to .5", candidates = listOf(cand(3, "Freezer")))).action)
    }

    @Test fun aMarkThatDoesNotStartANumberKeepsTheValue() {
        for ((said, value) in listOf("set freezer to 20.5" to "20.5", "set freezer to 20,5" to "20.5", "set freezer, to. 20" to "20")) {
            assertEquals(said, VoiceAction.Value(VoiceIntent.SETPOINT, num(value)), step(vplan(said, candidates = listOf(freezer))).action)
        }
        for (said in listOf("kitchen, 20", "lamp. 5", "20.5", "20,5", "5.")) assertFalse(said, VoiceText.leadingMark(said))
    }

    @Test fun doubtInALaterAlternativeBlocksTheValue() {
        val x = "set freezer to 18"
        for (late in listOf("set freezer to minus 18", "set freezer to -18", "set freezer to - 18", "set freezer to .5")) {
            assertTrue(late, vplan(x, x, x, x, x, late, candidates = listOf(freezer)) is VoicePlan.None)
        }
        assertEquals(VoiceAction.Value(VoiceIntent.SETPOINT, num("18")), step(vplan(x, x, x, x, x, x, candidates = listOf(freezer))).action)
    }

    @Test fun aLaterAlternativeIsNotParsed() {
        val x = "xyz"
        assertTrue(vplan(x, x, x, x, x, "turn on freezer", candidates = listOf(freezer)) is VoicePlan.None)
    }

    @Test fun tooMuchToSearchForDoubtBlocksTheValueButNotOn() {
        val long = "a".repeat(VoiceInterpreter.MAX_DOUBT_CHARS)
        val many = Array(VoiceInterpreter.MAX_DOUBT_CHARS) { "" }
        for (rest in listOf(arrayOf(long), many)) {
            assertTrue(vplan("set freezer to 18", *rest, candidates = listOf(freezer)) is VoicePlan.None)
            assertEquals(VoiceAction.On, step(vplan("turn on freezer", *rest, candidates = listOf(cand(3, "Freezer")))).action)
        }
    }

    @Test fun aCompoundNumberWordIsNotALostSign() {
        val s = step(vplan("set freezer to twenty-one", candidates = listOf(freezer)))
        assertEquals(VoiceAction.Value(VoiceIntent.SETPOINT, num("21")), s.action)
    }

    @Test fun aSignedNameIsNotTheUnsignedOne() {
        for ((heard, name) in listOf("turn on zone 1" to "Zone -1", "turn on zone -1" to "Zone 1", "turn on freezer 18" to "Freezer -18")) {
            val p = plan(*heard.split(" ").toTypedArray(), candidates = listOf(cand(1, name)))
            assertTrue(heard, p is VoicePlan.Ask || p is VoicePlan.None)
        }
    }

    @Test fun aSetpointRunsOnAThermostat() {
        val s = step(vplan("heat heating to 21.5", candidates = listOf(lamp, heat)))
        assertEquals(2, s.key.idx)
        assertEquals(VoiceAction.Value(VoiceIntent.SETPOINT, num("21.5")), s.action)
    }

    @Test fun setIsResolvedByTheFamily() {
        val level = step(vplan("set lamp to 40", candidates = listOf(lamp, heat)))
        assertEquals(VoiceAction.Value(VoiceIntent.LEVEL, num("40")), level.action)
        val setpoint = step(vplan("set heating to 21", candidates = listOf(lamp, heat)))
        assertEquals(VoiceAction.Value(VoiceIntent.SETPOINT, num("21")), setpoint.action)
        assertEquals(VoiceAction.Value(VoiceIntent.SETPOINT, num("21", VoiceUnit.DEGREES)), step(vplan("set heating to 21 degrees", candidates = listOf(lamp, heat))).action)
        assertEquals(VoiceAction.Value(VoiceIntent.LEVEL, num("40", VoiceUnit.PERCENT)), step(vplan("set lamp to 40 %", candidates = listOf(lamp, heat))).action)
    }

    @Test fun aLevelIsNotForAThermostatAndASetpointIsNotForADimmer() {
        assertTrue(vplan("dim heating to 40", candidates = listOf(lamp, heat)) is VoicePlan.None)
        assertTrue(vplan("heat lamp to 21", candidates = listOf(lamp, heat)) is VoicePlan.None)
        assertTrue(vplan("set heating to 40 percent", candidates = listOf(lamp, heat)) is VoicePlan.None)
        assertTrue(vplan("set lamp to 21 degrees", candidates = listOf(lamp, heat)) is VoicePlan.None)
    }

    @Test fun otherFamiliesTakeNoValue() {
        for (f in listOf(DeviceFamily.SELECTOR, DeviceFamily.BLINDS, DeviceFamily.TOGGLE, DeviceFamily.PUSH, DeviceFamily.GROUP, DeviceFamily.THERMOSTAT_MODE)) {
            assertTrue(f.name, vplan("set lamp to 40", candidates = listOf(cand(1, "Lamp", f))) is VoicePlan.None)
        }
        val scene = cand(1, "Lamp", DeviceFamily.SCENE, VoiceTargetKind.SCENE)
        assertTrue(vplan("set lamp to 40", candidates = listOf(scene)) is VoicePlan.None)
    }

    @Test fun aFractionOfALevelIsRejectedAndTheSecondCandidateIsNotTried() {
        val other = cand(3, "Lamp heat", DeviceFamily.THERMOSTAT)
        val p = vplan("set lamp to 40.5", candidates = listOf(lamp, other))
        assertEquals(VoicePlan.Rejected("Lamp", num("40.5"), VoiceValueProblem.LEVEL_WHOLE), p)
    }

    @Test fun aLevelOutOfRangeIsRejected() {
        assertEquals(
            VoicePlan.Rejected("Lamp", num("150", VoiceUnit.PERCENT), VoiceValueProblem.LEVEL_RANGE),
            vplan("dim lamp to 150 %", candidates = listOf(lamp)),
        )
        assertEquals(VoiceValueProblem.LEVEL_RANGE, (vplan("dim lamp to -5", candidates = listOf(lamp)) as VoicePlan.Rejected).problem)
    }

    @Test fun aSpokenMinusLevelIsRejected() {
        assertEquals(VoicePlan.Rejected("Lamp", num("-5"), VoiceValueProblem.LEVEL_RANGE), vplan("set lamp to minus 5", candidates = listOf(lamp)))
    }

    @Test fun aLevelBoundaryRuns() {
        assertEquals(VoiceAction.Value(VoiceIntent.LEVEL, num("100")), step(vplan("dim lamp to 100", candidates = listOf(lamp))).action)
        assertEquals(VoiceAction.Value(VoiceIntent.LEVEL, num("0")), step(vplan("dim lamp to 0", candidates = listOf(lamp))).action)
    }

    @Test fun anAskOffersOnlyWhatTakesTheValue() {
        val c = listOf(cand(1, "Lamp left", DeviceFamily.DIMMER), cand(2, "Lamp lift", DeviceFamily.THERMOSTAT), cand(3, "Hall", DeviceFamily.DIMMER))
        val whole = vplan("set lamp lft to 40", candidates = c) as VoicePlan.Ask
        assertEquals(setOf(1, 2), whole.choices.map { it.key.idx }.toSet())
        assertEquals(num("40"), whole.value)
        assertEquals(VoiceIntent.SET, whole.intent)
        // 40.5 is no level: the one that can take it is still asked
        val fraction = vplan("set lamp lft to 40.5", candidates = c) as VoicePlan.Ask
        assertEquals(listOf(2), fraction.choices.map { it.key.idx })
    }

    @Test fun anAskOfNothingThatTakesTheValueIsRejected() {
        val c = listOf(cand(1, "Lamp left", DeviceFamily.DIMMER), cand(2, "Lamp lift", DeviceFamily.COLOR_LIGHT))
        val p = vplan("dim lamp lft to 40.5", candidates = c)
        assertTrue(p.toString(), p is VoicePlan.Rejected)
        assertEquals(VoiceValueProblem.LEVEL_WHOLE, (p as VoicePlan.Rejected).problem)
    }

    @Test fun aRefusedThingIsRefusedWhateverTheValue() {
        val c = listOf(cand(1, "Lamp", DeviceFamily.DIMMER, refused = VoiceRefusal.PROTECTED))
        assertEquals(VoicePlan.Refused("Lamp", VoiceRefusal.PROTECTED), vplan("dim lamp to 40.5", candidates = c))
    }

    @Test fun onToAThermostatDoesNotRun() {
        assertTrue(vplan("turn on heating", candidates = listOf(heat)) is VoicePlan.None)
        assertTrue(plan("turn off heating", candidates = listOf(heat)) is VoicePlan.None)
    }

    @Test fun onAndOffStillRunWithTheValueGrammar() {
        assertEquals(VoiceAction.On, step(vplan("turn on lamp", candidates = listOf(lamp, heat))).action)
        assertEquals(VoiceAction.Off, step(vplan("lamp off", candidates = listOf(lamp, heat))).action)
    }
}
