package nl.hnogames.domoticz.ui.device.history

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.utils.UsefulBits
import java.time.Clock
import java.time.ZoneId

/** What the sheet shows: the state of the selected [tab]. */
data class HistoryView(val tab: HistoryTab, val state: TabState)

/** A value to be handled once: [take] returns it the first time, then null (a rotation shows the same event again). */
class OneShot<T : Any>(private var value: T?) {
    fun take(): T? = value.also { value = null }
}

/**
 * Holds the [HistoryLoader] of one history sheet: it survives a rotation and is closed when the sheet is gone for good.
 * The selected tab is saved with the [SavedStateHandle]. Call [start] before anything else.
 */
class DeviceHistoryViewModel(app: Application, private val handle: SavedStateHandle) : AndroidViewModel(app) {
    private var loader: HistoryLoader? = null
    private var toggler: TimerToggler? = null
    private val shown = MutableLiveData<HistoryView>()
    private val failed = MutableLiveData<OneShot<TimerFailure>>()

    /** The state of the selected tab, again on every change of it. */
    val view: LiveData<HistoryView> get() = shown

    /** Failures of a timer change, each to be handled once ([OneShot.take]). */
    val failures: LiveData<OneShot<TimerFailure>> get() = failed

    /** Whether the Timers tab shows a switch: the subject has timers and the user may change them. */
    var canToggle = false
        private set

    /** The selected tab; null before [start], or when the subject has no tabs. */
    var selected: HistoryTab? = null
        private set

    /**
     * Starts the loader of [subject] once and selects the saved tab, else [requested] (or the first tab). [rights] are the
     * rights of the current user (null: unknown), see [TimerTogglePolicy].
     */
    fun start(subject: HistorySubject, requested: HistoryTab, rights: Int? = null) {
        if (loader != null) return
        val app = getApplication<Application>()
        val l = HistoryLoader(
            subject, AndroidHistorySource(app), Clock.systemDefaultZone(), ZoneId.systemDefault(), UsefulBits.getDisplayLocale(app)
        )
        l.setListener { tab, state -> if (tab == selected) shown.value = viewOf(tab, state) }
        loader = l
        canToggle = subject.timers && TimerTogglePolicy.allowed(rights)
        val serverKey = { runCatching { StaticHelper.getServerUtil(app).activeServer.serverUniqueId }.getOrNull().orEmpty() }
        val t = TimerToggler(l, AndroidTimerWriter(app), TimerEdits.shared, serverKey, subject)
        t.onPendingChanged = {
            val tab = selected
            if (tab == HistoryTab.TIMERS) shown.value = viewOf(tab, l.state(tab))
        }
        t.onFailure = {
            failed.value = OneShot(it)
            if (it.forbidden && canToggle) {
                // not an admin after all: drop the switch, the row falls back to the non-admin layout
                canToggle = false
                selected?.let { tab -> shown.value = viewOf(tab, l.state(tab)) }
            }
        }
        toggler = t
        val saved = handle.get<String>(KEY_TAB)?.let { name -> HistoryTab.values().firstOrNull { it.name == name } }
        val first = saved?.takeIf { it in subject.tabs } ?: subject.initialTab(requested) ?: return
        select(first)
    }

    fun select(tab: HistoryTab) {
        val l = loader ?: return
        selected = tab
        handle[KEY_TAB] = tab.name
        l.load(tab)
        shown.value = viewOf(tab, l.state(tab))
    }

    /** Sets the timer with server idx [timerIdx] to [active]; the row flips at once and flips back when the server fails. */
    fun toggleTimer(timerIdx: Int, active: Boolean) {
        if (canToggle) toggler?.toggle(timerIdx, active)
    }

    private fun viewOf(tab: HistoryTab, state: TabState): HistoryView {
        val pending = toggler?.pending.orEmpty()
        return HistoryView(tab, if (state is TabState.Ready) TabState.Ready(TimerToggler.withBusy(state.items, pending)) else state)
    }

    fun retry() {
        val tab = selected ?: return
        loader?.retry(tab)
    }

    override fun onCleared() {
        toggler?.close()
        toggler = null
        loader?.close()
        loader = null
    }

    private companion object {
        const val KEY_TAB = "history_tab"
    }
}
