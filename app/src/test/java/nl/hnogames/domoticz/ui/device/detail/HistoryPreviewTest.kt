package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.UiText
import nl.hnogames.domoticz.ui.device.history.DayMonthPattern
import nl.hnogames.domoticz.ui.device.history.HistorySource
import nl.hnogames.domoticz.ui.device.history.HistorySubject
import nl.hnogames.domoticz.ui.device.history.LogEntry
import nl.hnogames.domoticz.ui.device.history.LogFormatter
import nl.hnogames.domoticz.ui.device.history.Outcome
import nl.hnogames.domoticz.ui.device.history.TimerEdit
import nl.hnogames.domoticz.ui.device.history.TimerEdits
import nl.hnogames.domoticz.ui.device.history.TimerSpec
import nl.hnogames.domoticzapi.Containers.NotificationInfo
import nl.hnogames.domoticzapi.Containers.SwitchLogInfo
import nl.hnogames.domoticzapi.Containers.SwitchTimerInfo
import org.json.JSONException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

class HistoryPreviewTest {
    private val zone = ZoneId.of("UTC")
    private val clock = Clock.fixed(Instant.parse("2024-03-05T12:00:00Z"), zone) // a Tuesday

    private fun kinds(model: nl.hnogames.domoticz.ui.device.DeviceUiModel) = HistoryPreviewPlan.kinds(DetailSections.of(model), model)

    private fun entry(epoch: Long?, title: String) = LogEntry(epoch, "", UiText.Raw(title), null, null)

    private fun spec(
        type: Int = 2, time: String = "07:00", days: Int = 0x80, cmd: Int = 0, active: Boolean = true, level: Int = 0, date: String? = null
    ) = TimerSpec(type, time, days, 0, 0, 0, cmd, level, null, false, date, active)

    private val subject = HistorySubject.of(DetailFixtures.toggle())
    private val noPattern = DayMonthPattern { null }

    // region plan

    @Test
    fun aSwitchAsksForItsLog() {
        assertEquals(listOf(PreviewKind.LOG), kinds(DetailFixtures.toggle()))
    }

    @Test
    fun timersOnlyWhenTheDeviceHasThem() {
        val toggle = DetailFixtures.toggle()
        assertEquals(listOf(PreviewKind.LOG, PreviewKind.TIMERS), kinds(toggle.copy(hasTimers = true)))
        assertTrue(PreviewKind.TIMERS !in kinds(toggle.copy(hasTimers = false)))
    }

    @Test
    fun aGraphDeviceHasNoLogRequest() {
        val sensor = DetailFixtures.sensor(spark = true)
        assertTrue(PreviewKind.LOG !in kinds(sensor))
        assertTrue(PreviewKind.LOG !in kinds(DetailFixtures.thermostat()))
        // without a log source there is nothing to ask, whether or not a LOG row is shown
        assertTrue(PreviewKind.LOG !in kinds(DetailFixtures.sensor(spark = false)))
    }

    @Test
    fun notificationsAreNeverRequestedAndAtMostTwoRequestsPerDevice() {
        for (model in DetailFixtures.all().map { it.copy(hasTimers = true, hasNotifications = true) }) {
            val k = kinds(model)
            assertTrue("${model.family}", k.size <= 2)
            assertEquals("${model.family}", k.distinct(), k)
        }
        assertEquals(listOf(PreviewKind.LOG), kinds(DetailFixtures.toggle().copy(hasNotifications = true)))
    }

    // endregion

    // region lines

    @Test
    fun theLatestThreeNewestFirstUndatedLast() {
        val entries = listOf(entry(10, "a"), entry(null, "none"), entry(40, "d"), entry(30, "c"), entry(20, "b"))
        assertEquals(listOf("d", "c", "b"), HistoryPreviewLines.latest(entries).map { (it.title as UiText.Raw).text })
        assertEquals(listOf("a", "none"), HistoryPreviewLines.latest(listOf(entry(null, "none"), entry(10, "a"))).map { (it.title as UiText.Raw).text })
        assertEquals(emptyList<LogEntry>(), HistoryPreviewLines.latest(emptyList()))
    }

    @Test
    fun nextTimerTomorrowWithItsAction() {
        val line = HistoryPreviewLines.timers(listOf(spec(time = "07:00")), subject, clock, Locale.US)
        assertEquals(1, line.count)
        val day = UiText.Join(listOf(UiText.Raw("Wed"), UiText.Raw("07:00")), " ")
        assertEquals(UiText.Join(listOf(day, UiText.Res(R.string.button_state_on)), " · "), line.next)
    }

    @Test
    fun nextTimerToday() {
        val line = HistoryPreviewLines.timers(listOf(spec(time = "18:30", cmd = 1)), subject, clock, Locale.US)
        val day = UiText.Join(listOf(UiText.Res(R.string.today), UiText.Raw("18:30")), " ")
        assertEquals(UiText.Join(listOf(day, UiText.Res(R.string.button_state_off)), " · "), line.next)
    }

    @Test
    fun nextTimerWithinAWeekShowsTheWeekday() {
        // 6 days out (Mon 11 March) is still a weekday
        val line = HistoryPreviewLines.timers(listOf(spec(time = "07:00", days = 0x01)), subject, clock, Locale.US, dayMonth = noPattern)
        val day = UiText.Join(listOf(UiText.Raw("Mon"), UiText.Raw("07:00")), " ")
        assertEquals(UiText.Join(listOf(day, UiText.Res(R.string.button_state_on)), " · "), line.next)
    }

    @Test
    fun nextTimerFurtherOutShowsTheDate() {
        // a timer on a fixed date, 10 days out
        val line = HistoryPreviewLines.timers(listOf(spec(type = 5, date = "2024-03-15")), subject, clock, Locale.US, dayMonth = noPattern)
        val day = UiText.Join(listOf(UiText.Raw("Mar 15"), UiText.Raw("07:00")), " ")
        assertEquals(UiText.Join(listOf(day, UiText.Res(R.string.button_state_on)), " · "), line.next)
        // the pattern of the platform is used when there is one
        val given = HistoryPreviewLines.timers(listOf(spec(type = 5, date = "2024-03-15")), subject, clock, Locale.US, dayMonth = { "d MMM" })
        assertEquals(UiText.Raw("15 Mar"), ((given.next as UiText.Join).parts[0] as UiText.Join).parts[0])
    }

    @Test
    fun nextTimerAtTheEdgeOfTheWeekdayWindow() {
        // 7 days out (Tue 12 March) has the same weekday as today: a date
        val line = HistoryPreviewLines.timers(listOf(spec(type = 5, date = "2024-03-12")), subject, clock, Locale.US, dayMonth = noPattern)
        assertEquals(UiText.Raw("Mar 12"), ((line.next as UiText.Join).parts[0] as UiText.Join).parts[0])
    }

    @Test
    fun theTimeFollowsTheDeviceClock() {
        val specs = listOf(spec(time = "18:30", cmd = 1))
        fun time(is24: Boolean) = (((HistoryPreviewLines.timers(specs, subject, clock, Locale.US, is24).next as UiText.Join).parts[0] as UiText.Join).parts[1])
        assertEquals(UiText.Raw("18:30"), time(true))
        assertEquals(UiText.Raw("6:30 PM"), time(false))
    }

    @Test
    fun aSunTimerTodayIsOnlyItsLabel() {
        val line = HistoryPreviewLines.timers(listOf(spec(type = 4, time = "00:00")), subject, clock, Locale.US)
        assertEquals(UiText.Join(listOf(UiText.Res(R.string.timer_after_sunset), UiText.Res(R.string.button_state_on)), " · "), line.next)
    }

    @Test
    fun aSunTimerOnALaterDayKeepsItsDay() {
        // only on Wednesdays (bit 2): the next is tomorrow
        val line = HistoryPreviewLines.timers(listOf(spec(type = 4, time = "00:00", days = 0x04)), subject, clock, Locale.US)
        val day = UiText.Join(listOf(UiText.Raw("Wed"), UiText.Res(R.string.timer_after_sunset)), ", ")
        assertEquals(UiText.Join(listOf(day, UiText.Res(R.string.button_state_on)), " · "), line.next)
    }

    // endregion

    // region selector

    private val selector = DetailFixtures.selector()
    private val hiddenSelector = DetailFixtures.selector(hidden = true)

    @Test
    fun aSelectorSubjectHasTheFullLevelNames() {
        assertEquals(listOf("Off", "A", "B"), HistoryPreviewLines.subjectOf(selector, "Off").levelNames)
        // Off hidden: the options start at level 10, the names still go by level / 10
        val hidden = HistoryPreviewLines.subjectOf(hiddenSelector, "Off").levelNames!!
        assertEquals(listOf("A", "B"), hidden.drop(1))
        assertNull(HistoryPreviewLines.subjectOf(DetailFixtures.toggle(), "Off").levelNames)
    }

    @Test
    fun aHiddenOffLevelZeroLogUsesThePassedLabel() {
        val s = HistoryPreviewLines.subjectOf(hiddenSelector, "Uit")
        val entry = LogFormatter.format(logRow(1, "2024-03-05 10:00:00", "Set Level: 0 %"), zone, s.levelNames)
        assertEquals(UiText.Raw("Uit"), entry.title)
    }

    @Test
    fun aSelectorPreviewNamesTheLevels() {
        for (m in listOf(selector, hiddenSelector)) {
            val s = HistoryPreviewLines.subjectOf(m, "Off")
            val entry = LogFormatter.format(logRow(1, "2024-03-05 10:00:00", "Set Level: 20 %"), zone, s.levelNames)
            assertEquals(UiText.Raw("B"), entry.title)
            val line = HistoryPreviewLines.timers(listOf(spec(level = 10)), s, clock, Locale.US)
            assertEquals(UiText.Raw("A"), (line.next as UiText.Join).parts[1])
        }
    }

    @Test
    fun aSelectorLogPreviewInTheStoreUsesTheNames() {
        val s = HistoryPreviewLines.subjectOf(hiddenSelector, "Off")
        val key = store.key(hiddenSelector, PreviewKind.LOG)
        store.state(key, s)
        source.logCb!!(Outcome.Rows(listOf(logRow(1, "2024-03-05 10:00:00", "Set Level: 10 %"))))
        assertEquals(UiText.Raw("A"), (store.state(key, s) as PreviewState.Log).entries.single().title)
    }

    @Test
    fun noActiveTimersHasNoNextButACount() {
        val line = HistoryPreviewLines.timers(listOf(spec(active = false), spec(active = false)), subject, clock, Locale.US)
        assertEquals(2, line.count)
        assertNull(line.next)
        assertEquals(0, HistoryPreviewLines.timers(emptyList(), subject, clock, Locale.US).count)
    }

    // endregion

    // region store

    private class FakeSource : HistorySource {
        var logCalls = 0
        var timerCalls = 0
        var notificationCalls = 0
        var logCb: ((Outcome<SwitchLogInfo>) -> Unit)? = null
        var timerCb: ((Outcome<SwitchTimerInfo>) -> Unit)? = null
        override fun log(subject: HistorySubject, cb: (Outcome<SwitchLogInfo>) -> Unit) { logCalls++; logCb = cb }
        override fun timers(subject: HistorySubject, cb: (Outcome<SwitchTimerInfo>) -> Unit) { timerCalls++; timerCb = cb }
        override fun notifications(subject: HistorySubject, cb: (Outcome<NotificationInfo>) -> Unit) { notificationCalls++ }
    }

    private fun logRow(idx: Int, date: String, status: String = "On") =
        SwitchLogInfo(JSONObject().put("idx", idx).put("Date", date).put("Status", status).put("User", "bob"))

    private val source = FakeSource()
    private val store = HistoryPreviewStore(source, { "srv" }, zone)
    private val model = DetailFixtures.toggle().copy(hasTimers = true)
    private val logKey = store.key(model, PreviewKind.LOG)
    private val timersKey = store.key(model, PreviewKind.TIMERS)

    @Test
    fun aRebindMakesNoNewRequest() {
        assertEquals(PreviewState.Loading, store.state(logKey, subject))
        assertEquals(PreviewState.Loading, store.state(logKey, subject))
        assertEquals(1, source.logCalls)
        val rows = listOf(logRow(1, "2024-03-05 10:00:00"), logRow(2, "2024-03-05 11:00:00", "Off"), logRow(3, "2024-03-05 09:00:00"), logRow(4, "2024-03-04 09:00:00"))
        source.logCb!!(Outcome.Rows(rows))
        val state = store.state(logKey, subject)
        assertEquals(3, (state as PreviewState.Log).entries.size)
        assertEquals(listOf(2, 1, 3), state.entries.map { it.idx })
        // a rebind, a rotation (a new view asking again), another model of the device
        repeat(3) { assertEquals(state, store.state(store.key(model.copy(name = "x"), PreviewKind.LOG), subject)) }
        assertEquals(1, source.logCalls)
        assertEquals(0, source.timerCalls + source.notificationCalls)
    }

    @Test
    fun aFailureIsKeptAndNeverRetried() {
        store.state(logKey, subject)
        source.logCb!!(Outcome.Failed(RuntimeException("offline")))
        repeat(3) { assertEquals(PreviewState.Error, store.state(logKey, subject)) }
        assertEquals(1, source.logCalls)
    }

    @Test
    fun timersKeepTheirSpecsAndNoRowsIsAnEmptyList() {
        store.state(timersKey, subject)
        source.timerCb!!(Outcome.Empty)
        assertEquals(PreviewState.Timers(emptyList()), store.state(timersKey, subject))
        assertEquals(1, source.timerCalls)
    }

    @Test
    fun anAnswerReachesTheListenerOfTheView() {
        val heard = ArrayList<Pair<PreviewKey, PreviewState>>()
        store.setListener("view") { k, s -> heard.add(k to s) }
        store.state(logKey, subject)
        source.logCb!!(Outcome.Empty)
        assertEquals(listOf(logKey to PreviewState.Empty), heard)
        store.clearListener("view")
        store.state(timersKey, subject)
        source.timerCb!!(Outcome.Empty)
        assertEquals(1, heard.size)
    }

    @Test
    fun aClosedStoreAsksForNothing() {
        store.close()
        assertEquals(PreviewState.Loading, store.state(logKey, subject))
        assertEquals(0, source.logCalls)
    }

    @Test
    fun closeDropsAnAnswerInFlight() {
        val heard = ArrayList<PreviewState>()
        store.setListener("view") { _, s -> heard.add(s) }
        store.state(logKey, subject)
        store.close()
        source.logCb!!(Outcome.Rows(listOf(logRow(1, "2024-03-05 10:00:00"))))
        assertTrue(heard.isEmpty())
        assertEquals(PreviewState.Loading, store.state(logKey, subject))
    }

    @Test
    fun aSynchronousAnswerDuringStateIsReturned() {
        val sync = object : HistorySource {
            override fun log(subject: HistorySubject, cb: (Outcome<SwitchLogInfo>) -> Unit) = cb(Outcome.Rows(listOf(logRow(1, "2024-03-05 10:00:00"))))
            override fun timers(subject: HistorySubject, cb: (Outcome<SwitchTimerInfo>) -> Unit) = cb(Outcome.Empty)
            override fun notifications(subject: HistorySubject, cb: (Outcome<NotificationInfo>) -> Unit) {}
        }
        val s = HistoryPreviewStore(sync, { "srv" }, zone)
        val heard = ArrayList<PreviewState>()
        s.setListener("view") { _, st -> heard.add(st) }
        val state = s.state(s.key(model, PreviewKind.LOG), subject)
        assertEquals(1, (state as PreviewState.Log).entries.size)
        assertTrue("the caller gets it as the return value", heard.isEmpty())
        assertEquals(PreviewState.Timers(emptyList()), s.state(s.key(model, PreviewKind.TIMERS), subject))
        assertEquals(2, s.requests)
    }

    @Test
    fun noResultFailureIsEmpty() {
        store.state(logKey, subject)
        source.logCb!!(Outcome.Failed(JSONException("No value for result")))
        assertEquals(PreviewState.Empty, store.state(logKey, subject))
        store.state(timersKey, subject)
        source.timerCb!!(Outcome.Failed(JSONException("No value for result")))
        assertEquals(PreviewState.Timers(emptyList()), store.state(timersKey, subject))
    }

    @Test
    fun aBuildExceptionIsAnError() {
        val broken = object : SwitchLogInfo(JSONObject().put("idx", 1).put("Date", "2024-03-05 10:00:00").put("Status", "On")) {
            override fun getStatus(): String = throw IllegalStateException("boom")
        }
        store.state(logKey, subject)
        source.logCb!!(Outcome.Rows(listOf(broken)))
        assertEquals(PreviewState.Error, store.state(logKey, subject))
    }

    @Test
    fun aDifferentServerMakesANewRequest() {
        var server = "a"
        val s = HistoryPreviewStore(source, { server }, zone)
        s.state(s.key(model, PreviewKind.LOG), subject)
        s.state(s.key(model, PreviewKind.LOG), subject)
        assertEquals(1, source.logCalls)
        server = "b"
        assertNotEquals(PreviewState.Error, s.state(s.key(model, PreviewKind.LOG), subject))
        assertEquals(2, source.logCalls)
    }

    // region timer edits

    private fun timerRow(idx: Int, time: String) =
        SwitchTimerInfo(JSONObject().put("idx", idx).put("Active", "true").put("Time", time).put("Type", 2).put("Days", 0x80).put("Cmd", 0))

    private val bus = TimerEdits()
    private val editStore = HistoryPreviewStore(source, { "srv" }, zone, bus)
    private fun edit(server: String = "srv", owner: Int = model.key.idx, source: nl.hnogames.domoticz.ui.device.KeySource = model.key.source, idx: Int = 3, active: Boolean = false) =
        TimerEdit(server, source, owner, idx, active)

    private fun settledTimers(): PreviewState.Timers {
        editStore.state(timersKey, subject)
        source.timerCb!!(Outcome.Rows(listOf(timerRow(3, "07:00"), timerRow(4, "09:00"))))
        return editStore.state(timersKey, subject) as PreviewState.Timers
    }

    @Test
    fun anEditPatchesTheSettledTimersAndChangesTheNextTimer() {
        val before = settledTimers()
        val heard = ArrayList<PreviewState>()
        editStore.setListener(this) { _, s -> heard.add(s) }
        val nextBefore = HistoryPreviewLines.timers(before.specs, subject, clock, Locale.US).next
        bus.publish(edit())
        val after = editStore.state(timersKey, subject) as PreviewState.Timers
        assertEquals(listOf(false, true), after.specs.map { it.active })
        assertEquals(listOf<PreviewState>(after), heard)
        assertNotEquals(nextBefore, HistoryPreviewLines.timers(after.specs, subject, clock, Locale.US).next)
        // the same value again changes nothing
        bus.publish(edit())
        assertEquals(1, heard.size)
    }

    @Test
    fun editsOfOtherServersDevicesOrUnsettledKeysAreIgnored() {
        // unsettled: nothing to patch, and no request is made by the edit
        bus.publish(edit())
        assertEquals(0, source.timerCalls)
        val before = settledTimers()
        val heard = ArrayList<PreviewState>()
        editStore.setListener(this) { _, s -> heard.add(s) }
        bus.publish(edit(server = "other"))
        bus.publish(edit(owner = model.key.idx + 1))
        bus.publish(edit(source = nl.hnogames.domoticz.ui.device.KeySource.SCENE))
        bus.publish(edit(idx = 99))
        assertEquals(before, editStore.state(timersKey, subject))
        assertTrue(heard.isEmpty())
    }

    @Test
    fun aRevertForTheServerBeforeASwitchStillPatchesItsEntry() {
        var server = "srv"
        val store = HistoryPreviewStore(source, { server }, zone, bus)
        store.state(timersKey, subject)
        source.timerCb!!(Outcome.Rows(listOf(timerRow(3, "07:00"), timerRow(4, "09:00"))))
        bus.publish(edit(active = false))
        server = "other"
        bus.publish(edit(active = true))
        val state = store.state(timersKey, subject) as PreviewState.Timers
        assertEquals(listOf(true, true), state.specs.map { it.active })
    }

    @Test
    fun closeUnsubscribes() {
        settledTimers()
        val heard = ArrayList<PreviewState>()
        editStore.setListener(this) { _, s -> heard.add(s) }
        editStore.close()
        bus.publish(edit())
        assertTrue(heard.isEmpty())
    }

    // endregion
    // endregion
}
