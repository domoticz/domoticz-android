package nl.hnogames.domoticz.sensors

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WatchAnswerTest {
    /** The phone module reads these same bytes in its test. */
    private val fixed = """{"v":1,"battery":80,"charging":true,"onWrist":false}"""
    private val answer = WatchAnswer(80, true, false)

    private fun decode(text: String) = WatchAnswer.decode(text.toByteArray())

    @Test
    fun theBytesAreTheAgreedOnes() {
        assertEquals(answer, decode(fixed))
        val written = JSONObject(String(answer.encode()))
        val agreed = JSONObject(fixed)
        assertEquals(agreed.length(), written.length())
        agreed.keys().forEach { assertEquals(it, agreed.get(it), written.opt(it)) }
    }

    @Test
    fun whatIsNotKnownStaysAbsent() {
        assertEquals(WatchAnswer(), decode("""{"v":1}"""))
        assertEquals(WatchAnswer(), WatchAnswer.decode(WatchAnswer().encode()))
        assertEquals(1, JSONObject(String(WatchAnswer().encode())).length())
        assertEquals(answer, decode("""{"v":1,"battery":80,"charging":true,"onWrist":false,"later":5}"""))
        assertEquals(WatchAnswer(), decode("""{"v":1,"battery":101,"charging":"true","onWrist":null}"""))
    }

    @Test
    fun anotherVersionAndDamagedBytesAreNoAnswer() {
        assertNull(decode("""{"v":2,"battery":80}"""))
        assertNull(decode("""{"battery":80}"""))
        assertNull(decode("""{"v":1,"batt"""))
        assertNull(decode(""))
        assertNull(WatchAnswer.decode(byteArrayOf(-1, 0, 1)))
    }

    @Test
    fun aLargeInputIsNotParsed() {
        assertNull(decode("""{"v":1,"x":"${"a".repeat(WatchAnswer.MAX_BYTES)}"}"""))
        assertNull(decode("""{"v":1,"x":${"[".repeat(100_000)}"""))
    }

    @Test
    fun theValuesAreNotPrinted() {
        assertFalse(answer.toString().contains("80"))
        assertFalse(answer.toString().contains("true"))
    }

    @Test
    fun thePhoneFindsAndReachesTheService() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("nl.hnogames.domoticz.sensors.WatchSensorService"))
        assertTrue(manifest.contains("com.google.android.gms.wearable.REQUEST_RECEIVED"))
        assertTrue(manifest.contains("android:path=\"${WatchAnswer.REQUEST_PATH}\""))
        assertTrue(File("src/main/res/values/wear.xml").readText().contains("<item>${WatchAnswer.CAPABILITY}</item>"))
    }
}
