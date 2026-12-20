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
}
