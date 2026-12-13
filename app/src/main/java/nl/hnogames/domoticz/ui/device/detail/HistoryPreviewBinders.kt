package nl.hnogames.domoticz.ui.device.detail

import android.text.format.DateFormat
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.card.DeviceMenu
import nl.hnogames.domoticz.ui.device.card.DeviceMenuItem
import nl.hnogames.domoticz.ui.device.history.HistorySubject
import nl.hnogames.domoticz.ui.device.resolve
import nl.hnogames.domoticz.utils.UsefulBits
import java.time.Clock

/** The store the sheet put on its content view; null when the view is hosted without one (the previews then stay plain rows). */
private fun findHistoryStore(from: View): HistoryPreviewStore? {
    var v: View? = from
    while (v != null) {
        (v.getTag(R.id.detail_history_store) as? HistoryPreviewStore)?.let { return it }
        v = v.parent as? View
    }
    return null
}

/**
 * A tappable row that shows a preview of what it opens. One focusable node: its description is the label, the count and the
 * preview lines; while loading or after an error the node is a polite live region, so TalkBack announces the change.
 */
internal abstract class PreviewRowBinder(
    @StringRes private val label: Int,
    @DrawableRes private val icon: Int,
    private val intent: DetailIntent,
    private val kind: PreviewKind
) : DetailSectionBinder {
    private class Bound(val model: DeviceUiModel, val subject: HistorySubject, val key: PreviewKey)

    /** What to show for [state]: the count (or null), the lines (empty for none) and whether it is a status line (loading, error). */
    protected class Content(val count: CharSequence?, val lines: List<CharSequence>, val status: Boolean = false)

    protected abstract fun content(view: View, model: DeviceUiModel, subject: HistorySubject, state: PreviewState): Content

    override fun create(parent: ViewGroup): View =
        LayoutInflater.from(parent.context).inflate(R.layout.item_detail_preview, parent, false).also {
            it.findViewById<ImageView>(R.id.detail_row_icon).setImageResource(icon)
            it.findViewById<TextView>(R.id.detail_row_label).setText(label)
            ViewCompat.setAccessibilityDelegate(it, object : AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = Button::class.java.name
                }
            })
            it.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    // the sheet shows this view again (a rotation keeps the store): hear the results again and show the current state
                    val store = v.getTag(R.id.detail_history_store) as? HistoryPreviewStore ?: return
                    val b = v.tag as? Bound ?: return
                    store.setListener(v) { k, s -> if (k == b.key) render(v, b.model, b.subject, s) }
                    render(v, b.model, b.subject, store.state(b.key, b.subject))
                }

                override fun onViewDetachedFromWindow(v: View) {
                    // the row itself carries the store from its bind on: the view is out of the sheet already
                    (v.getTag(R.id.detail_history_store) as? HistoryPreviewStore)?.clearListener(v)
                }
            })
        }

    override fun bind(view: View, layout: DetailLayout, model: DeviceUiModel, send: (DetailIntent) -> Unit) {
        view.setOnClickListener(null)
        view.setOnClickListener { send(intent) }
        val subject = HistoryPreviewLines.subjectOf(model, view.context.getString(R.string.button_state_off))
        val store = findHistoryStore(view)
        view.setTag(R.id.detail_history_store, store)
        view.tag = null
        if (store == null || kind !in HistoryPreviewPlan.kinds(layout, model)) {
            // no source for a preview: a plain row
            store?.clearListener(view)
            show(view, Content(null, emptyList()))
            return
        }
        val key = store.key(model, kind)
        view.tag = Bound(model, subject, key)
        store.setListener(view) { k, s -> if (k == key) render(view, model, subject, s) }
        render(view, model, subject, store.state(key, subject))
    }

    private fun render(view: View, model: DeviceUiModel, subject: HistorySubject, state: PreviewState) =
        show(view, content(view, model, subject, state))

    private fun show(view: View, c: Content) {
        val count = view.findViewById<TextView>(R.id.detail_preview_count)
        val body = view.findViewById<TextView>(R.id.detail_preview_body)
        count.text = c.count
        count.visibility = if (c.count == null) View.GONE else View.VISIBLE
        body.text = c.lines.joinToString("\n")
        body.visibility = if (c.lines.isEmpty()) View.GONE else View.VISIBLE
        val parts = listOfNotNull(view.context.getString(label), c.count) + c.lines
        view.contentDescription = parts.joinToString(", ")
        ViewCompat.setAccessibilityLiveRegion(
            view, if (c.status) ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE else ViewCompat.ACCESSIBILITY_LIVE_REGION_NONE
        )
    }
}

/** The Log row with the last entries (title and how long ago); a tap opens the log. */
internal object LogPreviewBinder : PreviewRowBinder(
    R.string.button_status_log, DeviceMenu.iconRes(DeviceMenuItem.LOG, false), DetailIntent.Log, PreviewKind.LOG
) {
    override fun content(view: View, model: DeviceUiModel, subject: HistorySubject, state: PreviewState): Content {
        val c = view.context
        return when (state) {
            PreviewState.Loading -> Content(null, listOf(c.getString(R.string.history_loading)), status = true)
            PreviewState.Error -> Content(null, listOf(c.getString(R.string.history_error_log)), status = true)
            PreviewState.Empty -> Content(null, listOf(c.getString(R.string.history_empty_log)))
            is PreviewState.Log -> {
                val now = System.currentTimeMillis()
                Content(null, state.entries.map { e ->
                    val title = e.title.resolve(c)
                    // relative to now, in the system locale (not the app's display locale)
                    val at = e.epochMillis?.let { DateUtils.getRelativeTimeSpanString(it, now, DateUtils.MINUTE_IN_MILLIS) }
                    if (at == null) title else "$title · $at"
                })
            }
            is PreviewState.Timers -> Content(null, emptyList())
        }
    }
}

/** The Timers row with the count and the next timer to fire; a tap opens the timers. */
internal object TimerPreviewBinder : PreviewRowBinder(
    R.string.timers, DeviceMenu.iconRes(DeviceMenuItem.TIMERS, false), DetailIntent.Timers, PreviewKind.TIMERS
) {
    override fun content(view: View, model: DeviceUiModel, subject: HistorySubject, state: PreviewState): Content {
        val c = view.context
        return when (state) {
            PreviewState.Loading -> Content(null, listOf(c.getString(R.string.history_loading)), status = true)
            PreviewState.Error -> Content(null, listOf(c.getString(R.string.history_error_timers)), status = true)
            is PreviewState.Timers -> {
                val line = HistoryPreviewLines.timers(
                    state.specs, subject, Clock.systemDefaultZone(), UsefulBits.getDisplayLocale(c), DateFormat.is24HourFormat(c)
                )
                val next = line.next?.let { c.getString(R.string.history_next, it.resolve(c)) } ?: c.getString(R.string.history_no_active_timers)
                Content(c.resources.getQuantityString(R.plurals.timer_count, line.count, line.count), listOf(next))
            }
            else -> Content(null, emptyList())
        }
    }
}
