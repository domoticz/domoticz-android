package nl.hnogames.domoticz.ui.device.detail

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.range.RangeBarMath
import nl.hnogames.domoticz.ui.device.range.RangeBarView
import nl.hnogames.domoticz.ui.device.spark.SparkMath

/** The range bar of a sensor or thermostat with the numbers at both ends of its axis; read as one line. It sends nothing. */
internal object RangeBarSectionBinder : DetailSectionBinder {
    override fun create(parent: ViewGroup): View =
        LayoutInflater.from(parent.context).inflate(R.layout.item_detail_range, parent, false)

    override fun bind(view: View, layout: DetailLayout, model: DeviceUiModel, send: (DetailIntent) -> Unit) {
        val bar = model.rangeBar
        val info = bar?.let { RangeBarMath.layout(it) }
        if (bar == null || info == null) {
            view.visibility = View.GONE
            return
        }
        view.visibility = View.VISIBLE
        view.findViewById<RangeBarView>(R.id.detail_range_bar).setBar(bar)
        // the labels sit where the track ends are on screen; the view mirrors both in RTL
        val (left, right) = RangeBarMath.endValues(info)
        val start = SparkMath.format(left.toFloat())
        val end = SparkMath.format(right.toFloat())
        view.findViewById<TextView>(R.id.detail_range_start).text = start
        view.findViewById<TextView>(R.id.detail_range_end).text = end
        val min = SparkMath.format(info.min.toFloat())
        val max = SparkMath.format(info.max.toFloat())
        val context = view.context
        view.contentDescription = bar.value?.takeIf { it.isFinite() }?.let {
            context.getString(R.string.detail_range_description, SparkMath.format(it.toFloat()), min, max)
        } ?: context.getString(R.string.detail_range_description_no_value, min, max)
    }
}
