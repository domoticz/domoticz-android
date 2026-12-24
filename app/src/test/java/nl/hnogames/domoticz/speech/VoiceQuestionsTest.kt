package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.containers.SpeechInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

/** The shipped English patterns. */
object VoiceAskStrings {
    private val xml = File("src/main/res/values/strings.xml").readText()

    fun text(name: String): String = Regex("""<string name="$name"[^>]*>([^<]*)</string>""").find(xml)!!.groupValues[1]

    fun questions() = VoiceQuestions.of(
        VoiceSubject.values().associateWith { text("speech_ask_" + it.name.lowercase(Locale.ROOT)) },
        text("speech_ask_leads"), text("speech_tpl_fillers"), "On", "Off", Locale.ENGLISH,
    )
}

class VoiceQuestionsTest {
    private val questions = VoiceAskStrings.questions()

    private fun first(said: String) = questions.read(listOf(said))?.parses?.firstOrNull()

    @Test fun questionsAndCommandsAreTold_apart() {
        val asked = mapOf(
            "is the kitchen light on" to (VoiceSubject.STATE to "kitchen light"),
            "is the kitchen light on?" to (VoiceSubject.STATE to "kitchen light"),
            "Is the front door open" to (VoiceSubject.STATE to "front door"),
            "kitchen light on?" to (VoiceSubject.STATE to "kitchen light"),
            "how warm is the living room?" to (VoiceSubject.TEMPERATURE to "living room"),
            "how warm is it in the living room" to (VoiceSubject.TEMPERATURE to "living room"),
            "what is the temperature outside" to (VoiceSubject.TEMPERATURE to "outside"),
            "what's the living room temperature?" to (VoiceSubject.TEMPERATURE to "living room"),
            "how humid is the bathroom" to (VoiceSubject.HUMIDITY to "bathroom"),
            "what is the thermostat set to" to (VoiceSubject.SETPOINT to "thermostat"),
            "how much power are we using" to (VoiceSubject.POWER to ""),
            "how much power is the dryer using" to (VoiceSubject.POWER to "dryer"),
            "how much energy did we use today" to (VoiceSubject.ENERGY to ""),
            "how bright is the hall lamp" to (VoiceSubject.LEVEL to "hall lamp"),
            "what is the water meter" to (VoiceSubject.VALUE to "water meter"),
        )
        for ((said, want) in asked) {
            val q = first(said)
            assertEquals(said, want, q?.let { it.subject to it.names.first().joinToString(" ") })
        }
        val commands = listOf(
            "kitchen light on", "turn on the kitchen light", "turn the kitchen light off", "set living room to 21",
            "switch off everything in the kitchen", "kitchen", "movie time",
        )
        for (said in commands) assertNull(said, questions.read(listOf(said)))
    }

    @Test fun aQuestionWithoutAPatternStillSwitchesNothing() {
        for (said in listOf("is it cold", "does the kitchen light work", "which light is on", "turn on the lamp?", "on?")) {
            assertNotNull(said, questions.read(listOf(said)))
        }
    }

    @Test fun anyAlternativeThatIsAQuestionStopsTheCommand() {
        val asked = questions.read(listOf("his the kitchen light on", "is the kitchen light on"))!!
        assertEquals(listOf("kitchen", "light"), asked.parses.single().names.single())
        assertNotNull(questions.read(listOf("kitchen light on", "kitchen light on?")))
    }

    @Test fun onlyTheExactSavedWordsWinOverAQuestion() {
        val matcher = SpeechMatcher("On", "Off", Locale.ENGLISH)
        fun wins(said: String, saved: String): Boolean {
            val info = SpeechInfo().apply { id = saved; name = saved; switchIdx = 1; isEnabled = true }
            return questions.savedPhraseWins(matcher.match(listOf(said), arrayListOf(info)), listOf(said), matcher::normalize)
        }
        assertTrue(wins("how warm is the house", "how warm is the house"))
        assertFalse(wins("is the kitchen light on", "is the kitchen light"))
        assertFalse(wins("kitchen light on?", "kitchen light"))
    }
}
