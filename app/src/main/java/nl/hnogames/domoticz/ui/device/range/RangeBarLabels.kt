package nl.hnogames.domoticz.ui.device.range

import android.widget.TextView
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.spark.SparkMath

/** Draws a [RangeBar] in track mode with the numbers at both ends of its axis; shared by the detail sheet and the range editor. */
object RangeBarLabels {
    /**
     * Sets [bar] on [view] and the end numbers on [start] and [end] (where the track ends are on screen; the view mirrors both
     * in RTL). Returns the spoken description of the bar, or null when there is nothing to draw (the view and the labels are cleared).
     */
    fun show(bar: RangeBar?, view: RangeBarView, start: TextView, end: TextView): String? {
        val info = bar?.let { RangeBarMath.layout(it) }
        if (bar == null || info == null) {
            view.setBar(null)
            start.text = ""
            end.text = ""
            return null
        }
        view.setBar(bar)
        val (left, right) = RangeBarMath.endValues(info)
        start.text = SparkMath.format(left.toFloat())
        end.text = SparkMath.format(right.toFloat())
        val min = SparkMath.format(info.min.toFloat())
        val max = SparkMath.format(info.max.toFloat())
        val context = view.context
        return bar.value?.takeIf { it.isFinite() }?.let {
            context.getString(R.string.detail_range_description, SparkMath.format(it.toFloat()), min, max)
        } ?: context.getString(R.string.detail_range_description_no_value, min, max)
    }
}
