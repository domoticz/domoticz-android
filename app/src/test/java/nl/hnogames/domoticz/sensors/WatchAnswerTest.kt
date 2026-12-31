package nl.hnogames.domoticz.sensors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchAnswerTest {
    private fun decode(text: String) = WatchAnswer.decode(text.toByteArray())

    /** The same bytes as in the test of the wear module. */
    @Test
    fun theBytesOfTheWatchAreRead() {
        assertEquals(WatchAnswer(80, true, false), decode("""{"v":1,"battery":80,"charging":true,"onWrist":false}"""))
        assertEquals(WatchAnswer(), decode("""{"v":1}"""))
    }

    /** A large input is refused before the parser sees it, which would overflow its stack on deep nesting. */
    @Test
    fun aLargeInputIsNotParsed() {
        val large = """{"v":1,"battery":80,"x":"${"a".repeat(WatchAnswer.MAX_BYTES)}"}"""
        assertNull(decode(large))
        assertNull(decode("""{"v":1,"x":${"[".repeat(100_000)}"""))
        assertFalse(WatchAnswer.isNewer("""{"v":2,"x":"${"a".repeat(WatchAnswer.MAX_BYTES)}"}""".toByteArray()))
    }

    @Test
    fun aLaterVersionIsToldApart() {
        assertTrue(WatchAnswer.isNewer("""{"v":2}""".toByteArray()))
        for (text in listOf("""{"v":1}""", """{"v":0}""", "{}", "x")) assertFalse(text, WatchAnswer.isNewer(text.toByteArray()))
    }

    @Test
    fun whatIsNotAnAnswerIsNotRead() {
        for (text in listOf("", "x", "[]", "{}", """{"v":2,"battery":80}""")) assertNull(text, decode(text))
        assertEquals(WatchAnswer(), decode("""{"v":1,"battery":101,"charging":"yes","onWrist":1}"""))
    }
}
