package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticz.widgets.data.WidgetEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class RefreshPolicyTest {
    private val now = 10_000_000_000L

    @Test fun neverAttemptedRefreshes() = assertTrue(RefreshPolicy.shouldRefresh(0L, now, false))

    @Test fun justAttemptedIsSkipped() = assertFalse(RefreshPolicy.shouldRefresh(now, now, false))

    @Test fun justUnderTheIntervalIsSkipped() =
        assertFalse(RefreshPolicy.shouldRefresh(now - 59_999L, now, false))

    @Test fun exactlyTheIntervalRefreshes() =
        assertTrue(RefreshPolicy.shouldRefresh(now - 60_000L, now, false))

    @Test fun forceBypasses() {
        assertTrue(RefreshPolicy.shouldRefresh(now, now, true))
        assertTrue(RefreshPolicy.shouldRefresh(now - 1L, now, true))
    }

    @Test fun clockGoingBackwardsDoesNotBlock() =
        assertTrue(RefreshPolicy.shouldRefresh(now + 5_000L, now, false))

    @Test fun deviceKindKeepsTheMinute() {
        assertEquals(60_000L, RefreshPolicy.minIntervalMs(WidgetKind.DEVICE))
        assertEquals(60_000L, RefreshPolicy.minIntervalMs(null))
        assertTrue(RefreshPolicy.shouldRefresh(now - 60_000L, now, false, WidgetKind.DEVICE))
    }

    @Test fun graphKindWaitsTwentyFiveMinutes() {
        assertEquals(1_500_000L, RefreshPolicy.minIntervalMs(WidgetKind.GRAPH))
        assertFalse(RefreshPolicy.shouldRefresh(now - 60_000L, now, false, WidgetKind.GRAPH))
        assertFalse(RefreshPolicy.shouldRefresh(now - 1_499_999L, now, false, WidgetKind.GRAPH))
        assertTrue(RefreshPolicy.shouldRefresh(now - 1_500_000L, now, false, WidgetKind.GRAPH))
    }

    @Test fun graphWithUnreadableCacheWaitsOnlyTheShortInterval() {
        assertEquals(60_000L, RefreshPolicy.minIntervalMs(WidgetKind.GRAPH, false))
        assertEquals(1_500_000L, RefreshPolicy.minIntervalMs(WidgetKind.GRAPH, true))
        assertFalse(RefreshPolicy.shouldRefresh(now - 59_999L, now, false, WidgetKind.GRAPH, false))
        assertTrue(RefreshPolicy.shouldRefresh(now - 60_000L, now, false, WidgetKind.GRAPH, false))
        // a readable cache keeps the long wait
        assertFalse(RefreshPolicy.shouldRefresh(now - 60_000L, now, false, WidgetKind.GRAPH, true))
    }

    private fun row(kind: String = WidgetKind.GRAPH, custom: String? = "{\"sensor\":\"temp\"}", idx: Int = 5, server: String? = "s1") =
        WidgetEntity().also {
            it.widgetId = 9; it.kind = kind; it.customValue = custom; it.entityIdx = idx; it.serverId = server; it.serverName = server
        }

    @Test fun fetchOfTheSamePickMayWrite() = assertTrue(RefreshPolicy.mayWrite(row(), row()))

    @Test fun fetchOfAnotherSensorMayNotWrite() {
        assertFalse(RefreshPolicy.mayWrite(row(), row(custom = "{\"sensor\":\"counter\"}")))
        assertFalse(RefreshPolicy.mayWrite(row(), row(idx = 6)))
        assertFalse(RefreshPolicy.mayWrite(row(), row(server = "s2")))
        assertFalse(RefreshPolicy.mayWrite(row(), row(kind = WidgetKind.DEVICE)))
    }

    @Test fun fetchOfARemovedWidgetMayNotWrite() = assertFalse(RefreshPolicy.mayWrite(row(), null))

    @Test fun legacyRowPinnedMeanwhileMayStillWrite() = assertTrue(RefreshPolicy.mayWrite(row(server = null), row(server = "s1")))

    @Test fun graphKindStillGivesWayToForceAndNeverAttempted() {
        assertTrue(RefreshPolicy.shouldRefresh(now, now, true, WidgetKind.GRAPH))
        assertTrue(RefreshPolicy.shouldRefresh(0L, now, false, WidgetKind.GRAPH))
        assertTrue(RefreshPolicy.shouldRefresh(now + 5_000L, now, false, WidgetKind.GRAPH))
    }

    @Test fun batchFinishesOnceWhenAllJobsAreDone() {
        val calls = AtomicInteger()
        val batch = RefreshBatch(Runnable { calls.incrementAndGet() })
        batch.expect(2)
        batch.oneDone()
        assertEquals(0, calls.get())
        batch.oneDone()
        assertEquals(1, calls.get())
        batch.finish() // the timeout arriving late
        assertEquals(1, calls.get())
    }

    @Test fun batchTimeoutFinishesOnceEvenWithJobsOpen() {
        val calls = AtomicInteger()
        val batch = RefreshBatch(Runnable { calls.incrementAndGet() })
        batch.expect(2)
        batch.oneDone()
        batch.finish()
        batch.oneDone() // the late job
        assertEquals(1, calls.get())
        assertTrue(batch.isFinished())
    }

    @Test fun batchWithNoJobsFinishesOnExpectZero() {
        val calls = AtomicInteger()
        RefreshBatch(Runnable { calls.incrementAndGet() }).expect(0)
        assertEquals(1, calls.get())
    }

    @Test fun jobFinishingBeforeExpectStillFinishesOnce() {
        val calls = AtomicInteger()
        val batch = RefreshBatch(Runnable { calls.incrementAndGet() })
        batch.oneDone()
        assertEquals(0, calls.get())
        batch.expect(1)
        assertEquals(1, calls.get())
    }

    @Test fun throwingCallbackDoesNotEscape() {
        val batch = RefreshBatch(Runnable { throw IllegalStateException("boom") })
        batch.finish()
        assertTrue(batch.isFinished())
    }

    @Test fun throwingCallbackIsReportedOnce() {
        val reported = ArrayList<Exception>()
        val batch = RefreshBatch(Runnable { throw IllegalStateException("boom") }) { reported.add(it) }
        batch.finish()
        batch.finish()
        assertEquals(1, reported.size)
        assertEquals("boom", reported[0].message)
    }

    @Test fun failingLoggerDoesNotEscape() {
        val batch = RefreshBatch(Runnable { throw IllegalStateException("boom") }) { throw IllegalStateException("log") }
        batch.finish()
        assertTrue(batch.isFinished())
    }
}
