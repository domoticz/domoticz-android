package nl.hnogames.domoticz.ui.device.history

import nl.hnogames.domoticzapi.Containers.NotificationInfo
import nl.hnogames.domoticzapi.Containers.SwitchLogInfo
import nl.hnogames.domoticzapi.Containers.SwitchTimerInfo
import org.json.JSONException
import java.time.Clock
import java.time.ZoneId
import java.util.Locale

sealed interface TabState {
    data object Idle : TabState
    data object Loading : TabState
    data object Empty : TabState
    data object Error : TabState
    data class Ready(val items: List<HistoryItem>) : TabState
}

/** One row of a history tab. [id] is stable for a given position and content kind, for DiffUtil. */
sealed interface HistoryItem {
    val id: String

    data class DayHeader(val bucket: DayBucket) : HistoryItem {
        override val id: String get() = "day:$bucket"
    }

    data class Log(val entry: LogEntry, val position: Int) : HistoryItem {
        override val id: String get() = "log:$position"
    }

    data class Timer(val row: TimerRow, val spec: TimerSpec, val position: Int) : HistoryItem {
        override val id: String get() = "timer:$position"
    }

    data class Notification(val row: NotificationRow, val position: Int) : HistoryItem {
        override val id: String get() = "notification:$position"
    }
}

/** What a server call delivered. */
sealed interface Outcome<out T> {
    data class Rows<T>(val rows: List<T>) : Outcome<T>
    data object Empty : Outcome<Nothing>
    data class Failed(val error: Throwable? = null) : Outcome<Nothing>
}

/**
 * The server calls behind the tabs: the log of [HistorySubject.log] (getSwitchLogs, getSceneLogs or getTextLogs), the timers
 * (getSwitchTimers, a scene timer when [HistorySubject.timersAreScene]) and getNotifications. The callback may run on any
 * thread the source uses; [HistoryLoader] expects it on the thread it is used from (the main thread).
 */
interface HistorySource {
    fun log(subject: HistorySubject, cb: (Outcome<SwitchLogInfo>) -> Unit)
    fun timers(subject: HistorySubject, cb: (Outcome<SwitchTimerInfo>) -> Unit)
    fun notifications(subject: HistorySubject, cb: (Outcome<NotificationInfo>) -> Unit)
}

object HistoryErrors {
    /**
     * Domoticz leaves "result" out of the reply for an empty list; Domoticz.GetResultRequest then fails on
     * response.getString("result") and passes the JSONException to the receiver's onError. That is no error, just no rows.
     * The message is "No value for result" on Android and "JSONObject["result"] not found." in org.json.
     */
    fun isNoResult(e: Throwable?): Boolean = e is JSONException && e.message?.contains("result", ignoreCase = true) == true
}

/**
 * Loads the tabs of one [subject] lazily: nothing is requested until [load], and each tab loads once (again only after an error).
 * Not thread safe; use it from the main thread. After [close] results are dropped and the listener is not called.
 */
class HistoryLoader(
    private val subject: HistorySubject,
    private val source: HistorySource,
    private val clock: Clock,
    private val zone: ZoneId,
    private val locale: Locale,
    private val dayMonth: DayMonthPattern = DayMonthPattern.PLATFORM
) {
    private val states = HashMap<HistoryTab, TabState>()
    private var listener: ((HistoryTab, TabState) -> Unit)? = null
    private var closed = false

    fun state(tab: HistoryTab): TabState = states[tab] ?: TabState.Idle

    fun setListener(l: ((HistoryTab, TabState) -> Unit)?) {
        listener = l
    }

    /** Starts loading [tab] when it is Idle or Error and the subject has it. */
    fun load(tab: HistoryTab) {
        if (closed || tab !in subject.tabs) return
        val s = state(tab)
        if (s != TabState.Idle && s != TabState.Error) return
        set(tab, TabState.Loading)
        when (tab) {
            HistoryTab.LOG -> source.log(subject) { finish(tab, it, ::logItems) }
            HistoryTab.TIMERS -> source.timers(subject) { finish(tab, it, ::timerItems) }
            HistoryTab.NOTIFICATIONS -> source.notifications(subject) { finish(tab, it, ::notificationItems) }
        }
    }

    /** Loads [tab] again, but only after an error. */
    fun retry(tab: HistoryTab) {
        if (state(tab) == TabState.Error) load(tab)
    }

    fun close() {
        closed = true
        listener = null
    }

    private fun <T> finish(tab: HistoryTab, outcome: Outcome<T>, build: (List<T>) -> List<HistoryItem>) {
        if (closed || state(tab) != TabState.Loading) return
        val next = when (outcome) {
            is Outcome.Rows -> if (outcome.rows.isEmpty()) TabState.Empty else try {
                TabState.Ready(build(outcome.rows))
            } catch (e: Exception) {
                TabState.Error
            }
            Outcome.Empty -> TabState.Empty
            is Outcome.Failed -> if (HistoryErrors.isNoResult(outcome.error)) TabState.Empty else TabState.Error
        }
        set(tab, next)
    }

    private fun set(tab: HistoryTab, s: TabState) {
        states[tab] = s
        listener?.invoke(tab, s)
    }

    private fun logItems(rows: List<SwitchLogInfo>): List<HistoryItem> {
        val entries = rows.map { LogFormatter.format(it, zone, subject.levelNames) }
        val items = ArrayList<HistoryItem>()
        var position = 0
        for ((bucket, group) in LogGrouping.group(entries, clock.withZone(zone))) {
            items.add(HistoryItem.DayHeader(bucket))
            for (e in group) items.add(HistoryItem.Log(e, position++))
        }
        return items
    }

    private fun timerItems(rows: List<SwitchTimerInfo>): List<HistoryItem> = rows.mapIndexed { i, t ->
        val spec = TimerSpec.from(t)
        HistoryItem.Timer(TimerFormatter.format(spec, locale, subject.dimmer, dayMonth), spec, i)
    }

    private fun notificationItems(rows: List<NotificationInfo>): List<HistoryItem> =
        rows.mapIndexed { i, n -> HistoryItem.Notification(NotificationFormatter.format(n), i) }
}
