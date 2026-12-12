package nl.hnogames.domoticz.ui.device.security

import nl.hnogames.domoticzapi.DomoticzValues.Security.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityPanelLogicTest {
    private val md5 = { s: String -> "h:$s" }

    @Test
    fun pinMatchesOnlyTheStoredHash() {
        assertTrue(SecurityPanelLogic.pinMatches("abc", "abc"))
        assertFalse(SecurityPanelLogic.pinMatches("abc", "abd"))
        assertFalse(SecurityPanelLogic.pinMatches("abc", null))
    }

    @Test
    fun armingWaitsForTheOnDelay() {
        assertTrue(SecurityPanelLogic.needsCountdown(Status.ARMHOME, 5))
        assertTrue(SecurityPanelLogic.needsCountdown(Status.ARMAWAY, 1))
    }

    @Test
    fun disarmAndNoDelayGoOutAtOnce() {
        assertFalse(SecurityPanelLogic.needsCountdown(Status.DISARM, 30))
        assertFalse(SecurityPanelLogic.needsCountdown(Status.ARMAWAY, 0))
        assertFalse(SecurityPanelLogic.needsCountdown(Status.ARMHOME, -1))
    }

    @Test
    fun wrongPinSendsNothing() {
        assertEquals(SecurityPlan.WrongPin, SecurityPanelLogic.plan(Status.ARMAWAY, "1234", "h:9999", 10, md5))
        assertEquals(SecurityPlan.WrongPin, SecurityPanelLogic.plan(Status.DISARM, "1234", null, 10, md5))
    }

    @Test
    fun rightPinSendsTheHash() {
        assertEquals(SecurityPlan.Send(Status.ARMHOME, "h:1234", 10_000L), SecurityPanelLogic.plan(Status.ARMHOME, "1234", "h:1234", 10, md5))
        assertEquals(SecurityPlan.Send(Status.DISARM, "h:1234", 0L), SecurityPanelLogic.plan(Status.DISARM, "1234", "h:1234", 10, md5))
        assertEquals(SecurityPlan.Send(Status.ARMAWAY, "h:1234", 0L), SecurityPanelLogic.plan(Status.ARMAWAY, "1234", "h:1234", 0, md5))
    }

    @Test
    fun countdownShowsWholeSecondsRoundedDown() {
        assertEquals("10", SecurityPanelLogic.countdownText(10_000))
        assertEquals("9", SecurityPanelLogic.countdownText(9_999))
        assertEquals("0", SecurityPanelLogic.countdownText(400))
    }
}
