package nl.hnogames.domoticz.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerErrorsTest {
    @Test
    fun errReplyWithMessage() {
        val e = Exception("Domoticz returned ERR: Invalid parameter")
        assertTrue(ServerErrors.isServerErr(e))
        assertEquals("Invalid parameter", ServerErrors.serverMessage(e))
    }

    @Test
    fun errReplyWithoutMessage() {
        assertEquals("", ServerErrors.serverMessage(Exception("Domoticz returned ERR")))
    }

    @Test
    fun otherFailuresAreNoServerErr() {
        assertFalse(ServerErrors.isServerErr(Exception("timeout")))
        assertFalse(ServerErrors.isServerErr(null))
        assertNull(ServerErrors.serverMessage(Exception()))
    }
}
