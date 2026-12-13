package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.UiText
import nl.hnogames.domoticz.ui.device.history.HistorySource
import nl.hnogames.domoticz.ui.device.history.HistorySubject
import nl.hnogames.domoticz.ui.device.history.LogEntry
import nl.hnogames.domoticz.ui.device.history.Outcome
import nl.hnogames.domoticz.ui.device.history.TimerSpec
import nl.hnogames.domoticzapi.Containers.NotificationInfo
import nl.hnogames.domoticzapi.Containers.SwitchLogInfo
import nl.hnogames.domoticzapi.Containers.SwitchTimerInfo
import org.json.JSONObject
import org.junit.Assert.assertEquals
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

    private fun spec(type: Int = 2, time: String = "07:00", days: Int = 0x80, cmd: Int = 0, active: Boolean = true) =
        TimerSpec(type, time, days, 0, 0, 0, cmd, 0, null, false, null, active)

    private val subject = HistorySubject.of(DetailFixtures.toggle())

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
    fun nextTimerRelativeToTheSun() {
        val line = HistoryPreviewLines.timers(listOf(spec(type = 4, time = "00:00")), subject, clock, Locale.US)
        val day = UiText.Join(listOf(UiText.Res(R.string.today), UiText.Res(R.string.timer_after_sunset)), ", ")
        assertEquals(UiText.Join(listOf(day, UiText.Res(R.string.button_state_on)), " · "), line.next)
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

    // endregion
}
