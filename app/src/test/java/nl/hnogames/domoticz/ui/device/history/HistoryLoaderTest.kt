package nl.hnogames.domoticz.ui.device.history

import nl.hnogames.domoticz.ui.device.KeySource
import nl.hnogames.domoticzapi.Containers.NotificationInfo
import nl.hnogames.domoticzapi.Containers.SwitchLogInfo
import nl.hnogames.domoticzapi.Containers.SwitchTimerInfo
import org.json.JSONException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

class HistoryLoaderTest {
    private val zone = ZoneId.of("UTC")
    private val clock = Clock.fixed(Instant.parse("2024-03-05T12:00:00Z"), zone)
    private val subject = HistorySubject(KeySource.DEVICE, 7, "Lamp", LogSource.SWITCH, timers = true, notifications = true, levelNames = null, dimmer = true)

    private class FakeSource : HistorySource {
        var logCalls = 0
        var timerCalls = 0
        var notificationCalls = 0
        var logCb: ((Outcome<SwitchLogInfo>) -> Unit)? = null
        var timerCb: ((Outcome<SwitchTimerInfo>) -> Unit)? = null
        var notificationCb: ((Outcome<NotificationInfo>) -> Unit)? = null
        override fun log(subject: HistorySubject, cb: (Outcome<SwitchLogInfo>) -> Unit) { logCalls++; logCb = cb }
        override fun timers(subject: HistorySubject, cb: (Outcome<SwitchTimerInfo>) -> Unit) { timerCalls++; timerCb = cb }
        override fun notifications(subject: HistorySubject, cb: (Outcome<NotificationInfo>) -> Unit) { notificationCalls++; notificationCb = cb }
    }

    private val source = FakeSource()
    private val loader = HistoryLoader(subject, source, clock, zone, Locale.US) { null }

    private fun logRow(idx: Int, date: String, status: String = "On") =
        SwitchLogInfo(JSONObject().put("idx", idx).put("Date", date).put("Status", status).put("User", "bob"))

    private fun noResult() = try {
        JSONObject().getString("result")
        null
    } catch (e: JSONException) {
        e
    }

    @Test
    fun nothingIsRequestedUntilLoad() {
        assertEquals(TabState.Idle, loader.state(HistoryTab.LOG))
        assertEquals(0, source.logCalls + source.timerCalls + source.notificationCalls)
        loader.load(HistoryTab.TIMERS)
        assertEquals(1, source.timerCalls)
        assertEquals(0, source.logCalls)
        assertEquals(TabState.Loading, loader.state(HistoryTab.TIMERS))
        assertEquals(TabState.Idle, loader.state(HistoryTab.LOG))
    }

    @Test
    fun noSecondRequestWhileLoadingOrReady() {
        loader.load(HistoryTab.LOG)
        loader.load(HistoryTab.LOG)
        assertEquals(1, source.logCalls)
        source.logCb!!(Outcome.Rows(listOf(logRow(1, "2024-03-05 10:00:00"))))
        assertTrue(loader.state(HistoryTab.LOG) is TabState.Ready)
        loader.load(HistoryTab.LOG)
        loader.retry(HistoryTab.LOG)
        assertEquals(1, source.logCalls)
    }

    @Test
    fun retryOnlyFromError() {
        loader.retry(HistoryTab.LOG)
        assertEquals(0, source.logCalls)
        loader.load(HistoryTab.LOG)
        loader.retry(HistoryTab.LOG)
        assertEquals(1, source.logCalls)
        source.logCb!!(Outcome.Failed(RuntimeException("boom")))
        assertEquals(TabState.Error(), loader.state(HistoryTab.LOG))
        loader.retry(HistoryTab.LOG)
        assertEquals(2, source.logCalls)
        assertEquals(TabState.Loading, loader.state(HistoryTab.LOG))
        source.logCb!!(Outcome.Empty)
        assertEquals(TabState.Empty, loader.state(HistoryTab.LOG))
        loader.retry(HistoryTab.LOG)
        assertEquals(2, source.logCalls)
    }

    @Test
    fun loadAgainAfterError() {
        loader.load(HistoryTab.NOTIFICATIONS)
        source.notificationCb!!(Outcome.Failed(null))
        loader.load(HistoryTab.NOTIFICATIONS)
        assertEquals(2, source.notificationCalls)
    }

    @Test
    fun closeDropsLateResults() {
        val seen = ArrayList<Pair<HistoryTab, TabState>>()
        loader.setListener { t, s -> seen.add(t to s) }
        loader.load(HistoryTab.LOG)
        loader.close()
        source.logCb!!(Outcome.Rows(listOf(logRow(1, "2024-03-05 10:00:00"))))
        assertEquals(TabState.Loading, loader.state(HistoryTab.LOG))
        assertEquals(listOf(HistoryTab.LOG to TabState.Loading), seen)
        loader.load(HistoryTab.TIMERS)
        assertEquals(0, source.timerCalls)
    }

    @Test
    fun emptyListIsEmpty() {
        loader.load(HistoryTab.LOG)
        source.logCb!!(Outcome.Rows(emptyList()))
        assertEquals(TabState.Empty, loader.state(HistoryTab.LOG))
        loader.load(HistoryTab.TIMERS)
        source.timerCb!!(Outcome.Empty)
        assertEquals(TabState.Empty, loader.state(HistoryTab.TIMERS))
    }

    @Test
    fun missingResultIsEmptyOtherErrorsAreErrors() {
        val e = noResult()
        assertTrue(HistoryErrors.isNoResult(e))
        loader.load(HistoryTab.LOG)
        source.logCb!!(Outcome.Failed(e))
        assertEquals(TabState.Empty, loader.state(HistoryTab.LOG))

        assertFalse(HistoryErrors.isNoResult(null))
        assertFalse(HistoryErrors.isNoResult(RuntimeException("No value for result")))
        assertFalse(HistoryErrors.isNoResult(JSONException("No value for Result in row")))
        assertFalse(HistoryErrors.isNoResult(JSONException("Value result of type String cannot be converted to JSONArray")))
        assertTrue(HistoryErrors.isNoResult(JSONException("No value for result")))
        assertTrue(HistoryErrors.isNoResult(JSONException("JSONObject[\"result\"] not found.")))
        assertFalse(HistoryErrors.isNoResult(JSONException("Value x of type String cannot be converted to JSONArray")))
        loader.load(HistoryTab.TIMERS)
        source.timerCb!!(Outcome.Failed(JSONException("Unterminated array")))
        assertEquals(TabState.Error(), loader.state(HistoryTab.TIMERS))
        loader.load(HistoryTab.NOTIFICATIONS)
        source.notificationCb!!(Outcome.Failed(java.io.IOException("timeout")))
        assertEquals(TabState.Error(), loader.state(HistoryTab.NOTIFICATIONS))
    }

    @Test
    fun logItemsAreGroupedWithHeaders() {
        loader.load(HistoryTab.LOG)
        source.logCb!!(
            Outcome.Rows(
                listOf(
                    logRow(1, "2024-03-05 08:00:00"),
                    logRow(2, "2024-03-05 11:00:00", "Off"),
                    logRow(3, "2024-03-04 23:00:00"),
                    logRow(4, "2024-03-01 09:00:00")
                )
            )
        )
        val items = (loader.state(HistoryTab.LOG) as TabState.Ready).items
        assertEquals(7, items.size)
        assertEquals(HistoryItem.DayHeader(DayBucket.Today), items[0])
        assertEquals(HistoryItem.DayHeader(DayBucket.Yesterday), items[3])
        assertTrue(items[6] is HistoryItem.Log)
        assertTrue((items[5] as HistoryItem.DayHeader).bucket is DayBucket.Date)
        // newest first inside a day
        assertEquals("2024-03-05 11:00:00", (items[1] as HistoryItem.Log).entry.rawDate)
        assertEquals(items.size, items.map { it.id }.toSet().size)
    }

    @Test
    fun timersAndNotificationsBecomeItems() {
        loader.load(HistoryTab.TIMERS)
        source.timerCb!!(
            Outcome.Rows(listOf(SwitchTimerInfo(JSONObject().put("idx", 3).put("Active", "true").put("Time", "07:30").put("Type", 2).put("Days", 0x80).put("Cmd", 0).put("Level", 40))))
        )
        val t = (loader.state(HistoryTab.TIMERS) as TabState.Ready).items.single() as HistoryItem.Timer
        assertEquals("07:30", (t.row.title as nl.hnogames.domoticz.ui.device.UiText.Raw).text)
        assertEquals(2, t.spec.type)

        loader.load(HistoryTab.NOTIFICATIONS)
        source.notificationCb!!(Outcome.Rows(listOf(NotificationInfo(JSONObject().put("idx", 1).put("Params", "a;b").put("Priority", 0)))))
        val n = (loader.state(HistoryTab.NOTIFICATIONS) as TabState.Ready).items.single() as HistoryItem.Notification
        assertEquals(nl.hnogames.domoticz.ui.device.UiText.Raw("a b"), n.row.title)
    }

    @Test
    fun idsFollowTheServerIdx() {
        loader.load(HistoryTab.TIMERS)
        source.timerCb!!(Outcome.Rows(listOf(SwitchTimerInfo(JSONObject().put("idx", 3).put("Active", "true").put("Time", "07:30").put("Type", 2).put("Days", 0x80).put("Cmd", 0)))))
        assertEquals("timer:3", (loader.state(HistoryTab.TIMERS) as TabState.Ready).items.single().id)
        loader.load(HistoryTab.NOTIFICATIONS)
        source.notificationCb!!(Outcome.Rows(listOf(NotificationInfo(JSONObject().put("idx", 9).put("Params", "a").put("Priority", 0)))))
        assertEquals("notification:9", (loader.state(HistoryTab.NOTIFICATIONS) as TabState.Ready).items.single().id)
        loader.load(HistoryTab.LOG)
        source.logCb!!(Outcome.Rows(listOf(logRow(5, "2024-03-05 10:00:00"), logRow(5, "2024-03-05 09:00:00"))))
        val ids = (loader.state(HistoryTab.LOG) as TabState.Ready).items.map { it.id }
        assertTrue(ids[0].startsWith("day:"))
        assertEquals(listOf("log:5", "log:5#2"), ids.drop(1))
    }

    private fun timerRow(idx: Int, active: Boolean) =
        SwitchTimerInfo(JSONObject().put("idx", idx).put("Active", active.toString()).put("Time", "07:30").put("Type", 2).put("Days", 0x80).put("Cmd", 0))

    @Test
    fun setTimerActiveFlipsTheRowAndNotifies() {
        loader.load(HistoryTab.TIMERS)
        source.timerCb!!(Outcome.Rows(listOf(timerRow(3, true), timerRow(4, false))))
        val seen = ArrayList<TabState>()
        loader.setListener { tab, s -> if (tab == HistoryTab.TIMERS) seen.add(s) }
        assertEquals(true, loader.setTimerActive(3, false))
        assertEquals(1, seen.size)
        val items = (loader.state(HistoryTab.TIMERS) as TabState.Ready).items.map { it as HistoryItem.Timer }
        assertEquals(listOf("timer:3", "timer:4"), items.map { it.id })
        assertEquals(false, items[0].spec.active)
        assertEquals(false, items[0].row.active)
        assertEquals(false, items[0].busy)
        assertEquals(false, items[1].spec.active)
        assertEquals(false, loader.setTimerActive(4, true))
        val again = (loader.state(HistoryTab.TIMERS) as TabState.Ready).items.map { it as HistoryItem.Timer }
        assertEquals(true, again[1].spec.active)
        assertEquals(true, again[1].row.active)
        assertEquals(false, again[0].spec.active)
    }

    @Test
    fun setTimerActiveNeedsAReadyTabAndAKnownRow() {
        assertNull(loader.setTimerActive(3, false))
        loader.load(HistoryTab.TIMERS)
        assertNull(loader.setTimerActive(3, false))
        source.timerCb!!(Outcome.Rows(listOf(timerRow(3, true))))
        val before = loader.state(HistoryTab.TIMERS)
        var calls = 0
        loader.setListener { _, _ -> calls++ }
        assertNull(loader.setTimerActive(99, false))
        assertEquals(0, calls)
        assertEquals(before, loader.state(HistoryTab.TIMERS))
    }

    @Test
    fun setTimerActiveIsNullWhenClosed() {
        loader.load(HistoryTab.TIMERS)
        source.timerCb!!(Outcome.Rows(listOf(timerRow(3, true))))
        val before = loader.state(HistoryTab.TIMERS)
        loader.close()
        assertNull(loader.setTimerActive(3, false))
        assertEquals(before, loader.state(HistoryTab.TIMERS))
    }

    @Test
    fun setTimerActiveIsNullForEmptyAndErrorTabs() {
        loader.load(HistoryTab.TIMERS)
        source.timerCb!!(Outcome.Empty)
        assertNull(loader.setTimerActive(3, false))
        assertEquals(TabState.Empty, loader.state(HistoryTab.TIMERS))
        val failing = FakeSource()
        val l2 = HistoryLoader(subject, failing, clock, zone, Locale.US) { null }
        l2.load(HistoryTab.TIMERS)
        failing.timerCb!!(Outcome.Failed(java.io.IOException("x")))
        assertNull(l2.setTimerActive(3, false))
        assertEquals(TabState.Error(), l2.state(HistoryTab.TIMERS))
    }

    @Test
    fun staleResultAfterRetryIsIgnored() {
        loader.load(HistoryTab.LOG)
        val first = source.logCb!!
        first(Outcome.Failed(RuntimeException("boom")))
        loader.retry(HistoryTab.LOG)
        first(Outcome.Rows(listOf(logRow(1, "2024-03-05 10:00:00"))))
        assertEquals(TabState.Loading, loader.state(HistoryTab.LOG))
        source.logCb!!(Outcome.Empty)
        assertEquals(TabState.Empty, loader.state(HistoryTab.LOG))
    }

    @Test
    fun tabTheSubjectDoesNotHaveIsIgnored() {
        val scene = subject.copy(source = KeySource.SCENE)
        val l = HistoryLoader(scene, source, clock, zone, Locale.US) { null }
        l.load(HistoryTab.NOTIFICATIONS)
        assertEquals(0, source.notificationCalls)
        assertEquals(TabState.Idle, l.state(HistoryTab.NOTIFICATIONS))
    }
}
