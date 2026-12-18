package nl.hnogames.domoticz.ui.device.detail

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.widget.NestedScrollView
import nl.hnogames.domoticz.R

/**
 * The content of the device detail sheet: a loading indicator, or the sections of [DetailSections] drawn by the
 * [DetailSectionBinders]. Both containers (the bottom sheet and the side sheet) host [view]. Rebuilds the section views
 * only when the set of sections changes, so a state change of the device (a switch, a level) rebinds in place.
 * [send] reports what the user did. Main thread only.
 */
class DeviceDetailContent(
    context: Context,
    /** The rights of the current user (null: unknown), asked on every render; they decide whether the colour ranges can be edited. */
    private val rights: () -> Int? = { null },
    private val onIntent: (DetailIntent) -> Unit
) {
    val view: View = LayoutInflater.from(context).inflate(R.layout.sheet_device_detail, null, false)

    private val handle: View = view.findViewById(R.id.detail_handle)
    private val close: View = view.findViewById(R.id.detail_close)
    private val loading: View = view.findViewById(R.id.detail_loading)
    private val scroll: NestedScrollView = view.findViewById(R.id.detail_scroll)
    private val sections: ViewGroup = view.findViewById(R.id.detail_sections)

    private var shown: List<DetailSection> = emptyList()
    private var shownBinders: List<DetailSectionBinder> = emptyList()
    private var lastShow: DetailState.Show? = null

    /** Re-binds the last state once the hold after a send is over, so a send that did not go through shows the device value again. */
    private val rebind = Runnable { lastShow?.let { show(it) } }

    private val send: (DetailIntent) -> Unit = { intent ->
        onIntent(intent)
        if (intent is DetailIntent.Level || intent is DetailIntent.Setpoint) {
            view.removeCallbacks(rebind)
            view.postDelayed(rebind, LiveEdit.HOLD_MS + REBIND_SLACK_MS)
        }
    }

    /** The graph cache of the sheet, for the graph section; set before the first [render]. */
    fun setGraphStore(store: GraphStore?) {
        view.setTag(R.id.detail_graph_store, store)
    }

    /** The log and timer previews of the sheet, for their sections; set before the first [render]. */
    fun setHistoryStore(store: HistoryPreviewStore?) {
        view.setTag(R.id.detail_history_store, store)
    }

    /** The drag handle belongs to the bottom sheet only. */
    fun setDragHandleVisible(visible: Boolean) {
        handle.visibility = if (visible) View.VISIBLE else View.GONE
    }

    /** Shows a close button in the top corner that calls [onClose]; none for null (the bottom sheet has its drag handle). */
    fun setCloseHandler(onClose: (() -> Unit)?) {
        close.visibility = if (onClose == null) View.GONE else View.VISIBLE
        close.setOnClickListener(if (onClose == null) null else View.OnClickListener { onClose() })
    }

    /** The least height of the content, so a short sheet still fills its half-expanded position. */
    fun setMinimumHeight(px: Int) {
        view.minimumHeight = px
    }

    fun setMinimumWidth(px: Int) {
        view.minimumWidth = px
    }

    /** Sends every change the user made that waits for its pause (the sheet is closing, the host is still there). */
    fun flush() {
        shownBinders.forEachIndexed { i, binder -> sections.getChildAt(i)?.let { binder.flush(it) } }
    }

    /** The sheet is gone: no rebind comes later. */
    fun release() {
        view.removeCallbacks(rebind)
        lastShow = null
    }

    /** Shows [state]; [DetailState.Close] is the container's business; it only drops the state a scheduled rebind would show again. */
    fun render(state: DetailState) {
        when (state) {
            DetailState.Loading -> {
                lastShow = null
                view.removeCallbacks(rebind)
                loading.visibility = View.VISIBLE
                scroll.visibility = View.GONE
            }
            is DetailState.Show -> show(state)
            DetailState.Close -> {
                lastShow = null
                view.removeCallbacks(rebind)
            }
        }
    }

    private fun show(state: DetailState.Show) {
        lastShow = state
        val model = state.model
        val layout = DetailSections.of(model, rights())
        loading.visibility = View.GONE
        scroll.visibility = View.VISIBLE
        ViewCompat.setAccessibilityPaneTitle(view, model.name)

        val wanted = layout.sections.filter { DetailSectionBinders.forSection(it) != null }
        if (wanted != shown) {
            // same rule as a closing sheet: a level or setpoint waiting goes out, a protected one is dropped
            flush()
            sections.removeAllViews()
            shownBinders = wanted.map { DetailSectionBinders.forSection(it)!! }
            shownBinders.forEach { sections.addView(it.create(sections)) }
            shown = wanted
        }
        shownBinders.forEachIndexed { i, binder -> binder.bind(sections.getChildAt(i), layout, model, send) }
    }

    private companion object {
        /** After the hold, so the clock is past it when the rebind runs. */
        const val REBIND_SLACK_MS = 100L
    }
}
