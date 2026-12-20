package nl.hnogames.domoticz.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class VoiceGrammarTest {
    private val en = VoiceGrammar(
        mapOf(
            VoiceIntent.ON to listOf("turn on {name}", "turn {name} on", "switch on {name}"),
            VoiceIntent.OFF to listOf("turn off {name}", "turn {name} off"),
        ),
        setOf("the", "please"), "on", "off", Locale.ENGLISH,
    )

    private fun names(g: VoiceGrammar, text: String, intent: VoiceIntent) =
        g.parse(VoiceText.fold(text, Locale.ENGLISH)).filter { it.intent == intent }.map { it.nameTokens }

    @Test fun turnOnX() {
        assertTrue(listOf("kitchen", "light") in names(en, "Turn on kitchen light", VoiceIntent.ON))
        assertTrue(names(en, "turn on kitchen light", VoiceIntent.OFF).isEmpty())
    }

    @Test fun xOff() {
        assertEquals(listOf(listOf("kitchen", "light")), names(en, "kitchen light off", VoiceIntent.OFF))
    }

    @Test fun turnXOn() {
        assertTrue(listOf("kitchen") in names(en, "turn kitchen on", VoiceIntent.ON))
    }

    @Test fun fillersDropped() {
        assertTrue(listOf("kitchen") in names(en, "please turn on the kitchen please", VoiceIntent.ON))
    }

    @Test fun fallbackOnWordPattern_nl() {
        val nl = VoiceGrammar(emptyMap(), emptySet(), "aan", "uit", Locale("nl"))
        val on = nl.parse("keuken aan")
        assertEquals(listOf(VoiceParse(VoiceIntent.ON, listOf("keuken"), "{name} aan")), on)
        assertEquals(VoiceIntent.OFF, nl.parse("woonkamer lamp uit").single().intent)
    }

    @Test fun nameNeedsAWord() {
        assertTrue(en.parse("turn on").none { it.nameTokens.isEmpty() })
        assertTrue(en.parse("").isEmpty())
    }

    @Test fun noPatternNoParse() {
        assertTrue(en.parse("what time is it").isEmpty())
    }

    // region value commands

    private val valued = VoiceGrammar(
        mapOf(
            VoiceIntent.ON to listOf("turn on {name}"),
            VoiceIntent.LEVEL to listOf("set {name} to {value}", "dim {name} to {value}"),
            VoiceIntent.SET to listOf("set {name} on {value}", "{name} {value}", "set {value} for {name}", "{value} {name}"),
            VoiceIntent.SETPOINT to listOf("heat {name} to {value}"),
        ),
        setOf("the", "a", "please"), "on", "off", Locale.ENGLISH, VoiceTestWords.words, VoiceTestWords.units,
    )

    private fun parse(text: String, g: VoiceGrammar = valued) = g.parse(VoiceText.fold(text, Locale.ENGLISH))

    private fun num(s: String, unit: VoiceUnit = VoiceUnit.NONE) = VoiceValue(java.math.BigDecimal(s), unit)

    @Test fun aLevelParsesWithItsValue() {
        val p = parse("set the kitchen light to 40").single { it.intent == VoiceIntent.LEVEL && it.pattern == "set {name} to {value}" }
        assertEquals(listOf("kitchen", "light"), p.nameTokens)
        assertEquals(num("40"), p.value)
    }

    @Test fun aValueInWordsAndWithAUnit() {
        val p = parse("dim lamp to twenty one percent").single { it.pattern == "dim {name} to {value}" }
        assertEquals(num("21", VoiceUnit.PERCENT), p.value)
        assertEquals(num("50", VoiceUnit.PERCENT), parse("dim lamp to 50%").single { it.pattern == "dim {name} to {value}" }.value)
    }

    @Test fun aValueFirstPatternHasItsSlotsTheOtherWayRound() {
        val p = parse("set 40 for lamp").single { it.pattern == "set {value} for {name}" }
        assertEquals(VoiceIntent.SET, p.intent)
        assertEquals(listOf("lamp"), p.nameTokens)
        assertEquals(num("40"), p.value)
    }

    @Test fun everyPlaceOfTheMiddleWordIsTriedAndOnlyOneWithANumberParses() {
        val all = parse("set going to bed lamp to 40").filter { it.pattern == "set {name} to {value}" }
        assertEquals(1, all.size)
        assertEquals(listOf("going", "to", "bed", "lamp"), all.single().nameTokens)
        // "to" twice: the first place leaves "5 to 6" for the value, which is no number
        val two = parse("set lamp to 5 to 6").filter { it.pattern == "set {name} to {value}" }
        assertEquals(listOf(listOf("lamp", "to", "5")), two.map { it.nameTokens })
        assertEquals(num("6"), two.single().value)
    }

    @Test fun noNumberNoParse() {
        assertTrue(parse("set lamp to bright").none { it.intent == VoiceIntent.LEVEL })
        assertTrue(parse("set lamp to").isEmpty())
        assertTrue(parse("set to 40").none { it.pattern == "set {name} to {value}" })
    }

    @Test fun twoSlotsWithNothingBetweenAreDropped() {
        assertTrue(parse("kitchen 40").isEmpty())
        assertTrue(parse("40 kitchen").isEmpty())
        // only fillers between them is nothing between them
        val g = VoiceGrammar(
            mapOf(VoiceIntent.SET to listOf("{name} the {value}")), setOf("the"), locale = Locale.ENGLISH,
            words = VoiceTestWords.words, units = VoiceTestWords.units,
        )
        assertTrue(parse("kitchen the 40", g).isEmpty())
    }

    @Test fun aPatternNeedsOneNameAndAtMostOneValue() {
        val g = VoiceGrammar(
            mapOf(
                VoiceIntent.LEVEL to listOf("set {name} {name} to {value}", "set {name} to {value} and {value}", "set {name}", "set to {value}"),
                VoiceIntent.ON to listOf("turn on {name} {value}"),
                VoiceIntent.SET to listOf("turn off {name}"),
            ),
            emptySet(), locale = Locale.ENGLISH, words = VoiceTestWords.words, units = VoiceTestWords.units,
        )
        assertTrue(parse("set a b to 5 and 6", g).isEmpty())
        assertTrue(parse("set a b to 5", g).isEmpty())
        assertTrue(parse("turn on lamp 5", g).isEmpty())
        assertTrue(parse("turn off lamp", g).isEmpty())
    }

    @Test fun theUnitDecidesTheIntent() {
        // LEVEL: no unit or percent; degrees is dropped
        assertEquals(VoiceIntent.LEVEL, parse("set lamp to 40 percent").single { it.pattern == "set {name} to {value}" }.intent)
        assertTrue(parse("set lamp to 40 degrees").none { it.pattern == "set {name} to {value}" })
        assertTrue(parse("set lamp to 40 °").none { it.pattern == "set {name} to {value}" })
        // SET: percent is a level, degrees a setpoint, nothing stays SET
        assertEquals(VoiceIntent.LEVEL, parse("set lamp on 40 %").single { it.pattern == "set {name} on {value}" }.intent)
        assertEquals(VoiceIntent.SETPOINT, parse("set lamp on 21.5 °").single { it.pattern == "set {name} on {value}" }.intent)
        assertEquals(VoiceIntent.SET, parse("set lamp on 21").single { it.pattern == "set {name} on {value}" }.intent)
        // SETPOINT: percent is dropped
        assertTrue(parse("heat lamp to 40 %").isEmpty())
        assertEquals(VoiceIntent.SETPOINT, parse("heat lamp to 21").single().intent)
    }

    @Test fun readingsAreDeduped() {
        val g = VoiceGrammar(
            mapOf(VoiceIntent.LEVEL to listOf("set {name} to {value}", "set {name} to {value}", "please set {name} to {value}")),
            setOf("please"), locale = Locale.ENGLISH, words = VoiceTestWords.words, units = VoiceTestWords.units,
        )
        assertEquals(1, parse("set lamp to 40", g).size)
        // the same value spelled two ways is one reading
        assertEquals(1, parse("set lamp to 40.0", g).size)
    }

    @Test fun aGrammarWithoutNumberWordsStillTakesDigits() {
        val g = VoiceGrammar(mapOf(VoiceIntent.LEVEL to listOf("set {name} to {value}")), emptySet(), locale = Locale.ENGLISH)
        assertEquals(num("40"), parse("set lamp to 40", g).single().value)
        assertTrue(parse("set lamp to forty", g).isEmpty())
    }

    @Test fun onAndOffAreUnchangedByTheValueSlots() {
        val p = parse("turn on kitchen").single()
        assertEquals(VoiceParse(VoiceIntent.ON, listOf("kitchen"), "turn on {name}"), p)
    }
}
