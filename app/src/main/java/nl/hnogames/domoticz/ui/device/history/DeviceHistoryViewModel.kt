package nl.hnogames.domoticz.ui.device.history

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import nl.hnogames.domoticz.utils.UsefulBits
import java.time.Clock
import java.time.ZoneId

/** What the sheet shows: the state of the selected [tab]. */
data class HistoryView(val tab: HistoryTab, val state: TabState)

/**
 * Holds the [HistoryLoader] of one history sheet: it survives a rotation and is closed when the sheet is gone for good.
 * The selected tab is saved with the [SavedStateHandle]. Call [start] before anything else.
 */
class DeviceHistoryViewModel(app: Application, private val handle: SavedStateHandle) : AndroidViewModel(app) {
    private var loader: HistoryLoader? = null
    private val shown = MutableLiveData<HistoryView>()

    /** The state of the selected tab, again on every change of it. */
    val view: LiveData<HistoryView> get() = shown

    /** The selected tab; null before [start], or when the subject has no tabs. */
    var selected: HistoryTab? = null
        private set

    /** Starts the loader of [subject] once and selects the saved tab, else [requested] (or the first tab). */
    fun start(subject: HistorySubject, requested: HistoryTab) {
        if (loader != null) return
        val app = getApplication<Application>()
        val l = HistoryLoader(
            subject, AndroidHistorySource(app), Clock.systemDefaultZone(), ZoneId.systemDefault(), UsefulBits.getDisplayLocale(app)
        )
        l.setListener { tab, state -> if (tab == selected) shown.value = HistoryView(tab, state) }
        loader = l
        val saved = handle.get<String>(KEY_TAB)?.let { name -> HistoryTab.values().firstOrNull { it.name == name } }
        val first = saved?.takeIf { it in subject.tabs } ?: subject.initialTab(requested) ?: return
        select(first)
    }

    fun select(tab: HistoryTab) {
        val l = loader ?: return
        selected = tab
        handle[KEY_TAB] = tab.name
        l.load(tab)
        shown.value = HistoryView(tab, l.state(tab))
    }

    fun retry() {
        val tab = selected ?: return
        loader?.retry(tab)
    }

    override fun onCleared() {
        loader?.close()
        loader = null
    }

    private companion object {
        const val KEY_TAB = "history_tab"
    }
}
