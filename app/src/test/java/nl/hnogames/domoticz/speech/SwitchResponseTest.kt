package nl.hnogames.domoticz.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SwitchResponseTest {
    @Test fun statusOkIsSuccess() = assertTrue(SwitchResponse.isOk("""{"status":"OK","title":"SwitchLight"}"""))
    @Test fun statusErrIsFailure() = assertFalse(SwitchResponse.isOk("""{"status":"ERR"}"""))
    @Test fun statusIsCaseSensitive() = assertFalse(SwitchResponse.isOk("""{"status":"ok"}"""))
    @Test fun noStatusIsFailure() = assertFalse(SwitchResponse.isOk("""{"title":"SwitchLight"}"""))
    @Test fun notJsonIsFailure() = assertFalse(SwitchResponse.isOk("<html>login</html>"))
    @Test fun emptyAndNullAreFailures() {
        assertFalse(SwitchResponse.isOk(""))
        assertFalse(SwitchResponse.isOk(null))
    }
    @Test fun arrayIsFailure() = assertFalse(SwitchResponse.isOk("""[{"status":"OK"}]"""))

    @Test fun reasonPrefersTheMessage() = assertEquals("WRONG CODE", SwitchResponse.reason("""{"status":"ERR","message":"WRONG CODE"}"""))
    @Test fun reasonFallsBackToTheStatus() = assertEquals("ERR", SwitchResponse.reason("""{"status":"ERR"}"""))
    @Test fun reasonOfGarbageIsEmpty() = assertEquals("", SwitchResponse.reason("nope"))
}
