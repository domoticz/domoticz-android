package nl.hnogames.domoticz.ui.device.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidTimerWriterTest {
    @Test
    fun onlyStatusOkIsOk() {
        assertEquals(WriteOutcome.Ok, AndroidTimerWriter.outcomeOf("""{"status":"OK"}"""))
        assertEquals(WriteOutcome.Refused("bad"), AndroidTimerWriter.outcomeOf("""{"status":"ERR","message":"bad"}"""))
        assertEquals(WriteOutcome.Refused(""), AndroidTimerWriter.outcomeOf("""{"status":"ERR"}"""))
        assertEquals(WriteOutcome.Refused(""), AndroidTimerWriter.outcomeOf(null))
    }

    @Test
    fun otherErrorsAreNotForbidden() {
        val e = RuntimeException("x")
        assertEquals(WriteOutcome.Failed(e, false), AndroidTimerWriter.failedOf(e))
        assertEquals(WriteOutcome.Failed(null, false), AndroidTimerWriter.failedOf(null))
    }

    @Test
    fun http403IsForbidden() {
        val e = com.android.volley.VolleyError(com.android.volley.NetworkResponse(403, ByteArray(0), false, 0L, emptyList()))
        assertEquals(WriteOutcome.Failed(e, true), AndroidTimerWriter.failedOf(e))
        val e500 = com.android.volley.VolleyError(com.android.volley.NetworkResponse(500, ByteArray(0), false, 0L, emptyList()))
        assertEquals(WriteOutcome.Failed(e500, false), AndroidTimerWriter.failedOf(e500))
    }

    @Test
    fun aServerSwitchIsAFailure() {
        assertEquals(WriteOutcome.Ok, AndroidTimerWriter.sameServer("a", "a", WriteOutcome.Ok))
        assertTrue(AndroidTimerWriter.sameServer("a", "b", WriteOutcome.Ok) is WriteOutcome.Failed)
    }
}
