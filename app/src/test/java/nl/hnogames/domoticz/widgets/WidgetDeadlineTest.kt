package nl.hnogames.domoticz.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetDeadlineTest {
    private val d = WidgetDeadline.startingAt(0)

    @Test
    fun freshStartUsesTheFullTimeouts() {
        assertEquals(WidgetDeadline.TOTAL_MS, d.left(0))
        assertEquals(WidgetDeadline.FETCH_FIRST_MAX_MS, d.fetchFirstTimeout(0))
    }

    @Test
    fun sendTimeoutIsCappedByTheDeadline() {
        // 9000 - 2500 = 6500 < 7500
        assertEquals(6_500L, d.sendTimeout(0))
        assertEquals(6_000L, d.sendTimeout(500))
        // the send never ends later than the reserve before the deadline
        for (t in 0L..7_000L step 250) d.sendTimeout(t)?.let {
            assertTrue(t + it <= WidgetDeadline.TOTAL_MS - WidgetDeadline.SEND_RESERVE_MS)
        }
    }

    @Test
    fun noSendWhenTheBudgetIsTooSmall() {
        // 5 s spent waiting for the entitlement: 4 s left, still sends
        assertEquals(1_500L, d.sendTimeout(5_000))
        assertNull(d.sendTimeout(5_001))
        assertNull(d.sendTimeout(8_900))
        assertNull(d.sendTimeout(20_000))
    }

    @Test
    fun fetchFirstIsSkippedWithLittleTimeLeft() {
        assertNotNull(d.fetchFirstTimeout(0))
        // needs a send (1.5 s) and the reserve (2.5 s) after the fetch, and at least 1 s for the fetch itself
        assertEquals(1_000L, d.fetchFirstTimeout(4_000))
        assertNull(d.fetchFirstTimeout(4_001))
        assertEquals(3_500L, d.fetchFirstTimeout(1_000))
        assertNull(d.fetchFirstTimeout(8_000))
    }

    @Test
    fun fetchFirstLeavesRoomForTheSend() {
        for (t in 0L..4_500L step 100) {
            val f = d.fetchFirstTimeout(t) ?: continue
            assertNotNull("send after fetch-first at $t", d.sendTimeout(t + f))
        }
    }

    @Test
    fun confirmWindowEndsBeforeTheDeadline() {
        for (t in 0L..9_000L step 100) d.confirmTimeout(t)?.let {
            assertEquals(true, t + it <= WidgetDeadline.TOTAL_MS - WidgetDeadline.CONFIRM_END_MARGIN_MS)
        }
        assertEquals(3_000L, d.confirmTimeout(0))
        assertEquals(1_000L, d.confirmTimeout(6_500))
        assertEquals(500L, d.confirmTimeout(7_000))
        assertNull(d.confirmTimeout(7_001))
    }

    @Test
    fun confirmStillHasAWindowAfterTheLongestSend() {
        // a send that runs into its timeout from the start leaves the confirm window open
        val start = 1_000L
        val end = start + d.sendTimeout(start)!!
        assertNotNull(d.confirmTimeout(end))
    }

    @Test
    fun recoveryEndsBeforeTheDeadlineOrIsSkipped() {
        assertEquals(3_000L, d.recoveryTimeout(0))
        assertEquals(500L, d.recoveryTimeout(7_500))
        assertNull(d.recoveryTimeout(7_501))
        assertNull(d.recoveryTimeout(9_500))
    }
}
