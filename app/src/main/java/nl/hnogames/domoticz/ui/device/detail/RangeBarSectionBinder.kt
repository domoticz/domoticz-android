package nl.hnogames.domoticz.ui.device.detail

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.range.RangeBarLabels

/** The range bar of a sensor or thermostat with the numbers at both ends of its axis; read as one line. It sends nothing. */
internal object RangeBarSectionBinder : DetailSectionBinder {
    override fun create(parent: ViewGroup): View =
        LayoutInflater.from(parent.context).inflate(R.layout.item_detail_range, parent, false)

    override fun bind(view: View, layout: DetailLayout, model: DeviceUiModel, send: (DetailIntent) -> Unit) {
        val description = RangeBarLabels.show(
            model.rangeBar,
            view.findViewById(R.id.detail_range_bar),
            view.findViewById(R.id.detail_range_start),
            view.findViewById(R.id.detail_range_end)
        )
        if (description == null) {
            view.visibility = View.GONE
            return
        }
        view.visibility = View.VISIBLE
        view.contentDescription = description
    }
}
