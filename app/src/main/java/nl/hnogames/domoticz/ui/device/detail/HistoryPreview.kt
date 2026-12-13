package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceKey
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.UiText
import nl.hnogames.domoticz.ui.device.history.HistoryErrors
import nl.hnogames.domoticz.ui.device.history.HistorySource
import nl.hnogames.domoticz.ui.device.history.HistorySubject
import nl.hnogames.domoticz.ui.device.history.LogEntry
import nl.hnogames.domoticz.ui.device.history.LogFormatter
import nl.hnogames.domoticz.ui.device.history.NextFire
import nl.hnogames.domoticz.ui.device.history.NextTimer
import nl.hnogames.domoticz.ui.device.history.Outcome
import nl.hnogames.domoticz.ui.device.history.TimerFormatter
import nl.hnogames.domoticz.ui.device.history.TimerSpec
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What a preview of the detail sheet asks the server for. Notifications have no preview, so no request. */
enum class PreviewKind { LOG, TIMERS }

/** What a preview is of: one server, one device, one kind. */
data class PreviewKey(val serverKey: String, val device: DeviceKey, val kind: PreviewKind)

sealed interface PreviewState {
    data object Loading : PreviewState

    /** The server has no log entries. */
    data object Empty : PreviewState

    /** The call failed; it is not repeated for the lifetime of the sheet. */
    data object Error : PreviewState

    /** The last entries of the log, newest first (at most [HistoryPreviewLines.LOG_LINES]). */
    data class Log(val entries: List<LogEntry>) : PreviewState

    /** The timers of the device (none when it has none). */
    data class Timers(val specs: List<TimerSpec>) : PreviewState
}

object HistoryPreviewPlan {
    /**
     * The requests the sheet may make, at most two: the log when the LOG section is shown and the subject has a log
     * (a sensor with a graph has none), the timers when the device has them. Never the notifications.
     */
    fun kinds(layout: DetailLayout, model: DeviceUiModel): List<PreviewKind> = buildList {
        if (DetailSection.LOG in layout.sections && HistorySubject.of(model).log != null) add(PreviewKind.LOG)
        if (model.hasTimers && DetailSection.TIMERS in layout.sections) add(PreviewKind.TIMERS)
    }
}

/** What the previews show, as text that does not need a context. */
object HistoryPreviewLines {
    const val LOG_LINES = 3

    /** The newest [LOG_LINES] entries; entries without a time come last. */
    fun latest(entries: List<LogEntry>): List<LogEntry> =
        entries.sortedWith(compareByDescending<LogEntry> { it.epochMillis != null }.thenByDescending { it.epochMillis ?: 0L }).take(LOG_LINES)

    /** [count] timers in all; [next] is the text after "Next: ", null when no timer is active. */
    data class TimerLine(val count: Int, val next: UiText?)

    fun timers(specs: List<TimerSpec>, subject: HistorySubject, clock: Clock, locale: Locale): TimerLine {
        val summary = NextTimer.summary(specs, clock)
        val today = LocalDate.now(clock)
        val next: UiText? = when (val n = summary.next) {
            NextFire.None -> null
            is NextFire.At -> {
                val row = TimerFormatter.format(n.timer, locale, subject.dimmer, levelNames = subject.levelNames)
                val time = n.time.format(DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT))
                val day = if (n.time.toLocalDate() == today) UiText.Res(R.string.today) else UiText.Raw(weekday(n.time.toLocalDate(), locale))
                UiText.Join(listOf(UiText.Join(listOf(day, UiText.Raw(time)), " "), row.action), " · ")
            }
            is NextFire.SunRelative -> {
                val row = TimerFormatter.format(n.timer, locale, subject.dimmer, levelNames = subject.levelNames)
                val day = if (n.date == today) UiText.Res(R.string.today) else UiText.Raw(weekday(n.date, locale))
                UiText.Join(listOf(UiText.Join(listOf(day, row.title), ", "), row.action), " · ")
            }
        }
        return TimerLine(summary.count, next)
    }

    private fun weekday(date: LocalDate, locale: Locale) = date.format(DateTimeFormatter.ofPattern("EEE", locale))
}

/**
 * The previews of one detail sheet, by [PreviewKey]: a preview is requested once and kept, so a rebind, a rotation or a
 * model change asks for nothing. A failure is kept too (no retry; the tap opens the history, which loads on its own).
 * Lives in a ViewModel of the sheet; [close] drops results still on their way. Main thread only.
 */
class HistoryPreviewStore(
    private val source: HistorySource,
    private val serverKey: () -> String,
    private val zone: ZoneId,
) {
    private val settled = HashMap<PreviewKey, PreviewState>()
    private val requested = HashSet<PreviewKey>()
    private val listeners = LinkedHashMap<Any, (PreviewKey, PreviewState) -> Unit>()
    private var starting = false
    private var closed = false

    /** The number of requests made so far. */
    var requests = 0
        private set

    fun key(model: DeviceUiModel, kind: PreviewKind) = PreviewKey(serverKey(), model.key, kind)

    /** The state of [key]; the first call starts the one request of it ([subject] says what to ask). */
    fun state(key: PreviewKey, subject: HistorySubject): PreviewState {
        if (closed) return PreviewState.Loading
        settled[key]?.let { return it }
        if (!requested.add(key)) return PreviewState.Loading
        requests++
        starting = true
        try {
            when (key.kind) {
                PreviewKind.LOG -> source.log(subject) { finish(key, it) { rows -> logState(rows, subject) } }
                PreviewKind.TIMERS -> source.timers(subject) { finish(key, it) { rows -> PreviewState.Timers(rows.map(TimerSpec::from)) } }
            }
        } finally {
            starting = false
        }
        return settled[key] ?: PreviewState.Loading
    }

    /** [onState] hears every later result; one listener per [owner] (a section view), [clearListener] removes it. */
    fun setListener(owner: Any, onState: (PreviewKey, PreviewState) -> Unit) {
        listeners[owner] = onState
    }

    fun clearListener(owner: Any) {
        listeners.remove(owner)
    }

    fun close() {
        closed = true
        listeners.clear()
    }

    private fun logState(rows: List<nl.hnogames.domoticzapi.Containers.SwitchLogInfo>, subject: HistorySubject): PreviewState {
        val entries = HistoryPreviewLines.latest(rows.map { LogFormatter.format(it, zone, subject.levelNames) })
        return if (entries.isEmpty()) PreviewState.Empty else PreviewState.Log(entries)
    }

    private fun <T> finish(key: PreviewKey, outcome: Outcome<T>, build: (List<T>) -> PreviewState) {
        if (closed || key in settled) return
        val state = when (outcome) {
            is Outcome.Rows -> try {
                build(outcome.rows)
            } catch (e: Exception) {
                PreviewState.Error
            }
            Outcome.Empty -> empty(key)
            is Outcome.Failed -> if (HistoryErrors.isNoResult(outcome.error)) empty(key) else PreviewState.Error
        }
        settled[key] = state
        // an answer during the call itself is returned by [state]; the view is being bound then
        if (!starting) listeners.values.toList().forEach { it(key, state) }
    }

    private fun empty(key: PreviewKey): PreviewState = if (key.kind == PreviewKind.TIMERS) PreviewState.Timers(emptyList()) else PreviewState.Empty
}
