package nl.hnogames.domoticz.ui.device.detail

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import com.google.android.material.button.MaterialButtonToggleGroup
import nl.hnogames.domoticz.GraphActivity
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.SparkKey

/**
 * The graph of a sensor or thermostat: a range toggle (only the ranges [GraphRange.available] offers), the chart and an
 * "Open full graph" row. What it shows comes from the [GraphStore] of the sheet, so a rebind of the section (a new
 * model of the device) and a range toggled back and forth fetch nothing again.
 */
internal object GraphSectionBinder : DetailSectionBinder {
    private class Holder(val store: GraphStore?) {
        var spark: SparkKey? = null
        var name: String = ""
        var unit: String = ""
        var key: GraphKey? = null
    }

    private val BUTTONS = listOf(
        GraphRange.DAY to R.id.detail_graph_day,
        GraphRange.WEEK to R.id.detail_graph_week,
        GraphRange.MONTH to R.id.detail_graph_month,
        GraphRange.YEAR to R.id.detail_graph_year,
    )

    override fun create(parent: ViewGroup): View {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_detail_graph, parent, false)
        val store = findStore(parent)
        val holder = Holder(store)
        view.tag = holder
        val open = view.findViewById<View>(R.id.detail_graph_open)
        open.findViewById<ImageView>(R.id.detail_row_icon).setImageResource(R.drawable.bar_chart_24px)
        open.findViewById<TextView>(R.id.detail_row_label).setText(R.string.detail_graph_open)
        // a row opens something: TalkBack announces it as a button
        ViewCompat.setAccessibilityDelegate(open, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = Button::class.java.name
            }
        })
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                // the sheet shows this view again (a rotation of the page keeps the store): hear the results again
                (v.tag as? Holder)?.let { listen(v, it) }
            }

            override fun onViewDetachedFromWindow(v: View) {
                (v.tag as? Holder)?.store?.clearListener(v)
            }
        })
        return view
    }

    override fun bind(view: View, layout: DetailLayout, model: DeviceUiModel, send: (DetailIntent) -> Unit) {
        val holder = view.tag as? Holder
        val spark = model.spark
        val ranges = GraphRange.available(spark?.sensor)
        val store = holder?.store
        val open = view.findViewById<View>(R.id.detail_graph_open)
        open.setOnClickListener(null)
        view.findViewById<View>(R.id.detail_graph_retry).setOnClickListener(null)
        val group = view.findViewById<MaterialButtonToggleGroup>(R.id.detail_graph_ranges)
        group.clearOnButtonCheckedListeners()
        if (holder == null || store == null || spark == null || ranges.isEmpty()) {
            holder?.store?.clearListener(view)
            view.visibility = View.GONE
            return
        }
        view.visibility = View.VISIBLE
        holder.spark = spark
        holder.name = model.name
        holder.unit = GraphMath.unit(spark.sensor, if (spark.sensor == "temp") temperatureSign(view.context) else null)
        val range = GraphRange.resolve(store.selectedRange, spark.sensor)
        for ((r, id) in BUTTONS) view.findViewById<View>(id).visibility = if (r in ranges) View.VISIBLE else View.GONE
        group.check(BUTTONS.first { it.first == range }.second)
        group.addOnButtonCheckedListener { _, id, checked ->
            val chosen = BUTTONS.firstOrNull { it.second == id }?.first
            if (checked && chosen != null) {
                store.selectedRange = chosen.param
                show(view, holder)
            }
        }
        open.setOnClickListener {
            val request = GraphRange.request(spark, GraphRange.resolve(store.selectedRange, spark.sensor)) ?: return@setOnClickListener
            openFullGraph(view.context, request, model.name)
        }
        listen(view, holder)
        show(view, holder)
    }

    private fun listen(view: View, holder: Holder) {
        holder.store?.setListener(view) { key, state -> if (key == holder.key) render(view, holder, key, state) }
    }

    /** Shows the graph of the chosen range: from the store at once, or loading until the store answers. */
    private fun show(view: View, holder: Holder) {
        val store = holder.store ?: return
        val spark = holder.spark ?: return
        val range = GraphRange.resolve(store.selectedRange, spark.sensor)
        val key = store.key(spark, range)
        holder.key = key
        render(view, holder, key, store.state(key))
    }

    private fun render(view: View, holder: Holder, key: GraphKey, state: GraphState) {
        val chart = view.findViewById<GraphChartView>(R.id.detail_graph_chart)
        val loading = view.findViewById<View>(R.id.detail_graph_loading)
        val box = view.findViewById<View>(R.id.detail_graph_message_box)
        val message = view.findViewById<TextView>(R.id.detail_graph_message)
        val retry = view.findViewById<View>(R.id.detail_graph_retry)
        val context = view.context
        loading.visibility = if (state == GraphState.Loading) View.VISIBLE else View.GONE
        box.visibility = if (state == GraphState.Empty || state == GraphState.Error) View.VISIBLE else View.GONE
        message.setText(if (state == GraphState.Error) R.string.detail_graph_error else R.string.no_data_for_range)
        retry.visibility = if (state == GraphState.Error) View.VISIBLE else View.GONE
        retry.setOnClickListener {
            val store = holder.store ?: return@setOnClickListener
            if (holder.key == key) render(view, holder, key, store.retry(key))
        }
        if (state is GraphState.Ready) {
            chart.setData(state.points, key.range, holder.unit)
            chart.contentDescription = context.getString(
                R.string.detail_graph_summary,
                rangeLabel(context, key.range),
                GraphMath.valueLabel(state.stats.min, holder.unit),
                GraphMath.valueLabel(state.stats.max, holder.unit),
                GraphMath.valueLabel(state.stats.last, holder.unit)
            )
            chart.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            chart.visibility = View.VISIBLE
        } else {
            chart.setData(null, key.range, holder.unit)
            chart.contentDescription = null
            chart.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            chart.visibility = View.INVISIBLE
        }
    }

    private fun rangeLabel(context: Context, range: GraphRange): String = context.getString(
        when (range) {
            GraphRange.DAY -> R.string.graph_range_day
            GraphRange.WEEK -> R.string.graph_range_week
            GraphRange.MONTH -> R.string.graph_range_month
            GraphRange.YEAR -> R.string.graph_range_year
        }
    )

    private fun openFullGraph(context: Context, request: GraphRequest, title: String) {
        val intent = Intent(context, GraphActivity::class.java)
        for ((k, v) in GraphMath.launchExtras(request, title)) {
            when (v) {
                is Int -> intent.putExtra(k, v)
                is String -> intent.putExtra(k, v)
            }
        }
        var c: Context? = context
        while (c is ContextWrapper && c !is Activity) c = c.baseContext
        if (c !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        (c ?: context).startActivity(intent)
    }

    private fun temperatureSign(context: Context): String? =
        runCatching { StaticHelper.getServerUtil(context).activeServer.getConfigInfo(context)?.tempSign }.getOrNull()

    /** The store the sheet put on its content view; null when the view is hosted without one (the graph then stays hidden). */
    private fun findStore(from: View): GraphStore? {
        var v: View? = from
        while (v != null) {
            (v.getTag(R.id.detail_graph_store) as? GraphStore)?.let { return it }
            v = v.parent as? View
        }
        return null
    }
}
