package nl.hnogames.domoticz.preference

import nl.hnogames.domoticz.ui.dialog.NumberInput
import nl.hnogames.domoticz.ui.dialog.NumberInput.Reason
import nl.hnogames.domoticz.ui.dialog.NumberInput.Result
import org.junit.Assert.assertEquals
import org.junit.Test

class PrefBoundsTest {
    private fun autoRefresh(s: String) = NumberInput.validate(s, PrefBounds.AUTO_REFRESH)
    private fun alarm(s: String) = NumberInput.validate(s, PrefBounds.ALARM_TIMER, reserved = emptySet())
    private fun min(s: String, max: Int) = NumberInput.validate(s, PrefBounds.TEMP, mustBeBelow = max, reserved = PrefBounds.TEMP_RESERVED)
    private fun max(s: String, min: Int) = NumberInput.validate(s, PrefBounds.TEMP, mustBeAbove = min, reserved = PrefBounds.TEMP_RESERVED)

    @Test fun autoRefreshEdges() {
        assertEquals(Result.Error(Reason.TOO_LOW), autoRefresh("4"))
        assertEquals(Result.Ok(5), autoRefresh("5"))
        assertEquals(Result.Ok(3600), autoRefresh("3600"))
        assertEquals(Result.Error(Reason.TOO_HIGH), autoRefresh("3601"))
    }

    @Test fun alarmTimerEdges() {
        assertEquals(Result.Error(Reason.TOO_LOW), alarm("-1"))
        assertEquals(Result.Ok(0), alarm("0"))
        assertEquals(Result.Ok(60), alarm("60"))
        assertEquals(Result.Error(Reason.TOO_HIGH), alarm("61"))
    }

    @Test fun temperatureAcceptsNegatives() {
        assertEquals(Result.Ok(-5), min("-5", 20))
        assertEquals(Result.Ok(-50), min("-50", 20))
        assertEquals(Result.Error(Reason.TOO_LOW), min("-51", 20))
        assertEquals(Result.Ok(-4), max("-4", -5))
        assertEquals(Result.Ok(150), max("150", 10))
        assertEquals(Result.Error(Reason.TOO_HIGH), max("151", 10))
    }

    @Test fun temperatureMinusOneIsRefused() {
        assertEquals(Result.Error(Reason.RESERVED), min("-1", 20))
        assertEquals(Result.Error(Reason.RESERVED), max("-1", -5))
    }

    @Test fun minMustStayBelowMax() {
        assertEquals(Result.Error(Reason.NOT_BELOW), min("30", 30))
        assertEquals(Result.Error(Reason.NOT_BELOW), min("31", 30))
        assertEquals(Result.Ok(29), min("29", 30))
        assertEquals(Result.Error(Reason.NOT_ABOVE), max("10", 10))
        assertEquals(Result.Ok(11), max("11", 10))
    }

    @Test fun temperatureGarbage() {
        assertEquals(Result.Error(Reason.INVALID), min("", 30))
        assertEquals(Result.Error(Reason.INVALID), max("-", 10))
        assertEquals(Result.Error(Reason.INVALID), max("99999999999", 10))
    }

    @Test fun rangePerKey() {
        assertEquals(PrefBounds.AUTO_REFRESH, PrefBounds.rangeFor("autorefreshTimer"))
        assertEquals(PrefBounds.ALARM_TIMER, PrefBounds.rangeFor("alarmNotificationTimer"))
        assertEquals(PrefBounds.TEMP, PrefBounds.rangeFor("tempMinValue"))
        assertEquals(PrefBounds.TEMP, PrefBounds.rangeFor("tempMaxValue"))
        assertEquals(null, PrefBounds.rangeFor("startup_nav"))
        assertEquals(null, PrefBounds.rangeFor(null))
    }

    @Test fun onlyTemperaturesReserveMinusOne() {
        assertEquals(setOf(-1), PrefBounds.reservedFor("tempMinValue"))
        assertEquals(setOf(-1), PrefBounds.reservedFor("tempMaxValue"))
        assertEquals(emptySet<Int>(), PrefBounds.reservedFor("autorefreshTimer"))
        assertEquals(emptySet<Int>(), PrefBounds.reservedFor("alarmNotificationTimer"))
    }

    @Test fun autoRefreshReadsAtLeastTheFloor() {
        assertEquals(5, PrefBounds.clampAutoRefresh(1))
        assertEquals(5, PrefBounds.clampAutoRefresh(4))
        assertEquals(5, PrefBounds.clampAutoRefresh(5))
        assertEquals(30, PrefBounds.clampAutoRefresh(30))
        assertEquals(7200, PrefBounds.clampAutoRefresh(7200))
    }

    @Test fun autoRefreshStoredText() {
        assertEquals(5, PrefBounds.readAutoRefresh("1"))
        assertEquals(5, PrefBounds.readAutoRefresh("4"))
        assertEquals(5, PrefBounds.readAutoRefresh("5"))
        assertEquals(60, PrefBounds.readAutoRefresh("60"))
        assertEquals(3601, PrefBounds.readAutoRefresh("3601"))
        // zero, negative and unreadable texts are the caller's to reset to the default
        assertEquals(null, PrefBounds.readAutoRefresh("0"))
        assertEquals(null, PrefBounds.readAutoRefresh("-3"))
        assertEquals(null, PrefBounds.readAutoRefresh("abc"))
        assertEquals(null, PrefBounds.readAutoRefresh(""))
        assertEquals(null, PrefBounds.readAutoRefresh(null))
    }
}
