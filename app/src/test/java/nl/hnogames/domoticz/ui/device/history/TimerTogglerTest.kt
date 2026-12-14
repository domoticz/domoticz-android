package nl.hnogames.domoticz.ui.device.history

import nl.hnogames.domoticz.ui.device.KeySource
import nl.hnogames.domoticzapi.Containers.NotificationInfo
import nl.hnogames.domoticzapi.Containers.SwitchLogInfo
import nl.hnogames.domoticzapi.Containers.SwitchTimerInfo
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

class TimerTogglerTest {
    private val zone = ZoneId.of("UTC")
    private val clock = Clock.fixed(Instant.parse("2024-03-05T12:00:00Z"), zone)
    private val subject = HistorySubject(KeySource.DEVICE, 7, "Lamp", LogSource.SWITCH, timers = true, notifications = false, levelNames = null)

    private class Source : HistorySource {
        override fun log(subject: HistorySubject, cb: (Outcome<SwitchLogInfo>) -> Unit) {}
        override fun timers(subject: HistorySubject, cb: (Outcome<SwitchTimerInfo>) -> Unit) {
            cb(Outcome.Rows(listOf(row(3, true), row(4, false))))
        }
        override fun notifications(subject: HistorySubject, cb: (Outcome<NotificationInfo>) -> Unit) {}

        private fun row(idx: Int, active: Boolean) =
            SwitchTimerInfo(JSONObject().put("idx", idx).put("Active", active.toString()).put("Time", "07:30").put("Type", 2).put("Days", 0x80).put("Cmd", 0))
    }

    private class Writer : TimerWriter {
        val calls = ArrayList<Triple<Int, Boolean, (WriteOutcome) -> Unit>>()
        override fun setActive(subject: HistorySubject, timerIdx: Int, active: Boolean, cb: (WriteOutcome) -> Unit) {
            calls.add(Triple(timerIdx, active, cb))
        }
    }

    private val loader = HistoryLoader(subject, Source(), clock, zone, Locale.US) { null }.also { it.load(HistoryTab.TIMERS) }
    private val writer = Writer()
    private val edits = TimerEdits()
    private val published = ArrayList<TimerEdit>()
    private val failures = ArrayList<TimerFailure>()
    private val pendingSeen = ArrayList<Set<Int>>()
    private var server = "srv"
    private val toggler = TimerToggler(loader, writer, edits, { server }, subject).also {
        edits.subscribe { e -> published.add(e) }
        it.onFailure = { f -> failures.add(f) }
        it.onPendingChanged = { p -> pendingSeen.add(p) }
    }

    private fun active(idx: Int): Boolean =
        ((loader.state(HistoryTab.TIMERS) as TabState.Ready).items.first { it.id == "timer:$idx" } as HistoryItem.Timer).spec.active

    private fun edit(idx: Int, on: Boolean) = TimerEdit("srv", KeySource.DEVICE, 7, idx, on)

    @Test
    fun flipsAtOnceAndIsPendingUntilTheAnswer() {
        toggler.toggle(3, false)
        assertFalse(active(3))
        assertEquals(setOf(3), toggler.pending)
        assertEquals(listOf(Triple(3, false, writer.calls[0].third)), writer.calls)
        assertEquals(listOf(edit(3, false)), published)
    }

    @Test
    fun theServerIsReadAtEachToggleAndUsedForItsRollback() {
        server = "a"
        toggler.toggle(3, false)
        server = "b"
        toggler.toggle(4, true)
        writer.calls[0].third(WriteOutcome.Refused("no"))
        assertEquals(
            listOf(TimerEdit("a", KeySource.DEVICE, 7, 3, false), TimerEdit("b", KeySource.DEVICE, 7, 4, true), TimerEdit("a", KeySource.DEVICE, 7, 3, true)),
            published
        )
    }

    @Test
    fun okKeepsTheValue() {
        toggler.toggle(3, false)
        writer.calls[0].third(WriteOutcome.Ok)
        assertFalse(active(3))
        assertTrue(toggler.pending.isEmpty())
        assertEquals(listOf(edit(3, false)), published)
        assertTrue(failures.isEmpty())
        assertEquals(listOf(setOf(3), emptySet<Int>()), pendingSeen)
    }

    @Test
    fun refusedRollsBackAndReports() {
        toggler.toggle(3, false)
        writer.calls[0].third(WriteOutcome.Refused("no"))
        assertTrue(active(3))
        assertTrue(toggler.pending.isEmpty())
        assertEquals(listOf(TimerFailure("no", null, false)), failures)
    }

    @Test
    fun failedRollsBackAndReports() {
        val e = RuntimeException("x")
        toggler.toggle(4, true)
        assertTrue(active(4))
        writer.calls[0].third(WriteOutcome.Failed(e, false))
        assertFalse(active(4))
        assertEquals(listOf(TimerFailure(null, e, false)), failures)
    }

    @Test
    fun forbiddenIsPassedOn() {
        toggler.toggle(3, false)
        writer.calls[0].third(WriteOutcome.Failed(null, true))
        assertTrue(active(3))
        assertEquals(listOf(TimerFailure(null, null, true)), failures)
    }

    @Test
    fun aTapOnAPendingTimerIsIgnoredButOthersWork() {
        toggler.toggle(3, false)
        toggler.toggle(3, true)
        assertEquals(1, writer.calls.size)
        assertFalse(active(3))
        toggler.toggle(4, true)
        assertEquals(2, writer.calls.size)
        assertEquals(setOf(3, 4), toggler.pending)
        writer.calls[0].third(WriteOutcome.Ok)
        toggler.toggle(3, true)
        assertEquals(3, writer.calls.size)
    }

    @Test
    fun unknownTimerDoesNothing() {
        toggler.toggle(99, true)
        assertTrue(writer.calls.isEmpty())
        assertTrue(toggler.pending.isEmpty())
        assertTrue(published.isEmpty())
    }

    @Test
    fun busOrderIsFlipThenRevert() {
        toggler.toggle(3, false)
        writer.calls[0].third(WriteOutcome.Refused(""))
        assertEquals(listOf(edit(3, false), edit(3, true)), published)
    }

    @Test
    fun afterCloseTheRollbackIsPublishedButNoUiEventRuns() {
        toggler.toggle(3, false)
        val seen = pendingSeen.size
        toggler.close()
        writer.calls[0].third(WriteOutcome.Failed(null, false))
        assertEquals(listOf(edit(3, false), edit(3, true)), published)
        assertTrue(failures.isEmpty())
        assertEquals(seen, pendingSeen.size)
        toggler.toggle(4, true)
        assertEquals(1, writer.calls.size)
    }

    @Test
    fun withBusyMarksThePendingTimers() {
        val items = (loader.state(HistoryTab.TIMERS) as TabState.Ready).items
        val busy = TimerToggler.withBusy(items, setOf(4)).map { (it as HistoryItem.Timer).busy }
        assertEquals(listOf(false, true), busy)
        assertEquals(items, TimerToggler.withBusy(items, emptySet()))
    }
}
