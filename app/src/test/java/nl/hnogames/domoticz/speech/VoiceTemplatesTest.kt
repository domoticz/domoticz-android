package nl.hnogames.domoticz.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class VoiceTemplatesTest {
    private val en = Locale.ENGLISH
    private val on = "turn on {name}|switch on {name}|turn {name} on"
    private val off = "turn off {name}|turn {name} off"

    @Test fun splitsTrimsAndDropsBlanksAndPatternsWithoutAName() {
        val g = VoiceTemplates.grammar(" turn on {name} || | no name here |{name} please on ", off, " the | |please", "", "", en)
        assertEquals(setOf("the", "please"), g.fillers)
        assertEquals(VoiceIntent.ON, g.parse("turn on lamp").single().intent)
        assertTrue(g.parse("no name here lamp").isEmpty())
    }

    @Test fun grammarParsesBothIntents() {
        val g = VoiceTemplates.grammar(on, off, "the|please", "aan", "uit", en)
        assertEquals(VoiceIntent.OFF, g.parse("turn the lamp off").single().intent)
        assertEquals(listOf("lamp"), g.parse("switch on the lamp").single().nameTokens)
        assertEquals(VoiceIntent.ON, g.parse("lamp aan").single().intent)
    }

    @Test fun examplesTakeTheFirstOfEach() {
        assertEquals("turn on the lamp" to "turn off the lamp", VoiceTemplates.examples(on, off, "the lamp"))
        assertEquals("a on" to "a off", VoiceTemplates.examples("x|{name} on", "{name} off", "a"))
    }

    @Test fun examplesSkipAPatternWithoutAName() {
        assertEquals("go x" to "stop x", VoiceTemplates.examples("nothing|go {name}", " |stop {name}", "x"))
    }

    @Test fun examplesNullWithoutAPattern() {
        assertNull(VoiceTemplates.examples("nothing", off, "x"))
        assertNull(VoiceTemplates.examples(on, "", "x"))
    }
}
