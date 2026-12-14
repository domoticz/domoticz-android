package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceKey
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.UiText
import nl.hnogames.domoticz.ui.device.history.DayMonthPattern
import nl.hnogames.domoticz.ui.device.history.DeviceHistory
import nl.hnogames.domoticz.ui.device.history.HistoryErrors
import nl.hnogames.domoticz.ui.device.history.HistorySource
import nl.hnogames.domoticz.ui.device.history.HistorySubject
import nl.hnogames.domoticz.ui.device.history.LogEntry
import nl.hnogames.domoticz.ui.device.history.LogFormatter
import nl.hnogames.domoticz.ui.device.history.NextFire
import nl.hnogames.domoticz.ui.device.history.NextTimer
import nl.hnogames.domoticz.ui.device.history.Outcome
import nl.hnogames.domoticz.ui.device.history.TimerEdit
import nl.hnogames.domoticz.ui.device.history.TimerEdits
import nl.hnogames.domoticz.ui.device.history.TimerFormatter
import nl.hnogames.domoticz.ui.device.history.TimerSpec
import nl.hnogames.domoticzapi.Containers.SwitchLogInfo
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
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

    /**
     * The subject of [model] as the history sheet builds it, so the previews name selector levels the same way. The model
     * has the options only: level = index * 10 (Off hidden: the options start at index 1), so the list is rebuilt as the
     * full level list the formatters index by level / 10. Index 0 is never read (level 0 is Off), so a hidden Off gets [offLabel] (the localized Off).
     */
    fun subjectOf(model: DeviceUiModel, offLabel: String): HistorySubject {
        val options = model.controls.filterIsInstance<DeviceControl.Selector>().firstOrNull()?.options
        val names = options?.takeIf { it.isNotEmpty() }?.let { opts ->
            val byIndex = opts.associate { it.level / 10 to it.label }
            (0..byIndex.keys.max()).map { byIndex[it] ?: offLabel }
        }
        return DeviceHistory.subjectOf(model, null, names)
    }

    /** [count] timers in all; [next] is the text after "Next: ", null when no timer is active. */
    data class TimerLine(val count: Int, val next: UiText?)

    /** A timer further out than this many days shows its date, not its weekday (the weekday would be ambiguous). */
    private const val WEEKDAY_DAYS = 6

    fun timers(
        specs: List<TimerSpec>, subject: HistorySubject, clock: Clock, locale: Locale, is24Hour: Boolean = true,
        dayMonth: DayMonthPattern = DayMonthPattern.PLATFORM
    ): TimerLine {
        val summary = NextTimer.summary(specs, clock)
        val today = LocalDate.now(clock)
        fun day(date: LocalDate): UiText = when {
            date == today -> UiText.Res(R.string.today)
            ChronoUnit.DAYS.between(today, date) <= WEEKDAY_DAYS -> UiText.Raw(date.format(DateTimeFormatter.ofPattern("EEE", locale)))
            else -> UiText.Raw(TimerFormatter.dayMonth(date, locale, dayMonth))
        }
        val next: UiText? = when (val n = summary.next) {
            NextFire.None -> null
            is NextFire.At -> {
                val row = TimerFormatter.format(n.timer, locale, subject.dimmer, levelNames = subject.levelNames)
                val time = n.time.format(if (is24Hour) DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT) else DateTimeFormatter.ofPattern("h:mm a", locale))
                UiText.Join(listOf(UiText.Join(listOf(day(n.time.toLocalDate()), UiText.Raw(time)), " "), row.action), " · ")
            }
            is NextFire.SunRelative -> {
                // the sun time of the day is only approximate: today it is no more than the label, a later day keeps its day
                val row = TimerFormatter.format(n.timer, locale, subject.dimmer, levelNames = subject.levelNames)
                val at = if (n.date == today) row.title else UiText.Join(listOf(day(n.date), row.title), ", ")
                UiText.Join(listOf(at, row.action), " · ")
            }
        }
        return TimerLine(summary.count, next)
    }
}

/**
 * The previews of one detail sheet, by [PreviewKey]: a preview is requested once per (server, device, kind) and kept, so
 * a rebind, a rotation or a model change asks for nothing. A failure is kept too (no retry; the tap opens the history, which loads on its own).
 * Lives in a ViewModel of the sheet; [close] drops results still on their way. Main thread only.
 */
class HistoryPreviewStore(
    private val source: HistorySource,
    private val serverKey: () -> String,
    private val zone: ZoneId,
    edits: TimerEdits = TimerEdits.shared,
) {
    private val settled = HashMap<PreviewKey, PreviewState>()
    private val requested = HashSet<PreviewKey>()
    private val listeners = LinkedHashMap<Any, (PreviewKey, PreviewState) -> Unit>()
    private var starting = false
    private var closed = false
    private val unsubscribe: () -> Unit = edits.subscribe { onEdit(it) }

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
        unsubscribe()
        listeners.clear()
    }

    /**
     * A timer of a settled Timers preview was enabled or disabled elsewhere (the History sheet): patch it and tell the views.
     * No check of the active server: the key embeds the edit's server, so a revert for a previous server still lands on its own entry.
     */
    private fun onEdit(edit: TimerEdit) {
        if (closed) return
        val key = PreviewKey(edit.serverKey, DeviceKey(edit.source, edit.ownerIdx), PreviewKind.TIMERS)
        val state = settled[key] as? PreviewState.Timers ?: return
        if (state.specs.none { it.idx == edit.timerIdx && it.active != edit.active }) return
        val patched = PreviewState.Timers(state.specs.map { if (it.idx == edit.timerIdx) it.copy(active = edit.active) else it })
        settled[key] = patched
        listeners.values.toList().forEach { it(key, patched) }
    }

    private fun logState(rows: List<SwitchLogInfo>, subject: HistorySubject): PreviewState {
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
