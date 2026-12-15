package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.containers.SpeechInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class SpeechCaptureTest {
    private val matcher = SpeechMatcher("on", "off", Locale.ENGLISH)
    private val normalize: (String?) -> String = matcher::normalize

    private fun cmd(id: String, name: String = id) = SpeechInfo().apply { this.id = id; this.name = name }

    @Test fun phraseTakesTheFirstAlternative() = assertEquals("lamp", SpeechCapture.phrase(listOf("lamp", "lamb"), normalize))
    @Test fun phraseSkipsBlankAlternatives() = assertEquals("lamp", SpeechCapture.phrase(listOf("", "  ", "lamp"), normalize))
    @Test fun phraseNormalises() = assertEquals("living room lamp", SpeechCapture.phrase(listOf("  Living   Room LAMP. "), normalize))
    @Test fun phraseOfNullOrEmptyIsEmpty() {
        assertEquals("", SpeechCapture.phrase(null, normalize))
        assertEquals("", SpeechCapture.phrase(emptyList(), normalize))
        assertEquals("", SpeechCapture.phrase(listOf(" ", "."), normalize))
    }

    @Test fun existsOnId() = assertTrue(SpeechCapture.exists("lamp", listOf(cmd("lamp", "Light")), normalize))
    @Test fun existsOnName() = assertTrue(SpeechCapture.exists("light", listOf(cmd("x", "Light")), normalize))
    @Test fun existsIsCaseInsensitive() = assertTrue(SpeechCapture.exists("lamp", listOf(cmd("LAMP.")), normalize))
    @Test fun existsMiss() {
        assertFalse(SpeechCapture.exists("fan", listOf(cmd("lamp", "Light")), normalize))
        assertFalse(SpeechCapture.exists("fan", null, normalize))
        assertFalse(SpeechCapture.exists("", listOf(cmd("lamp")), normalize))
    }

    @Test fun existsWithEmptyPhrase() {
        assertFalse(SpeechCapture.exists("", listOf(cmd("lamp", "Light")), normalize))
        assertFalse(SpeechCapture.exists("", listOf(cmd("", "")), normalize))
    }
}
