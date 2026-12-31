package nl.hnogames.domoticz.sensors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchAnswerTest {
    private fun decode(text: String) = WatchAnswer.decode(text.toByteArray())

    /** The same bytes as in the test of the wear module. */
    @Test
    fun theBytesOfTheWatchAreRead() {
        assertEquals(WatchAnswer(80, true, false), decode("""{"v":1,"battery":80,"charging":true,"onWrist":false}"""))
        assertEquals(WatchAnswer(), decode("""{"v":1}"""))
    }

    @Test
    fun whatIsNotAnAnswerIsNotRead() {
        for (text in listOf("", "x", "[]", "{}", """{"v":2,"battery":80}""")) assertNull(text, decode(text))
        assertEquals(WatchAnswer(), decode("""{"v":1,"battery":101,"charging":"yes","onWrist":1}"""))
    }
}
