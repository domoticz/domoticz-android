package nl.hnogames.domoticz.ui.device.detail

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.range.RangeBarLabels

/**
 * The range bar of a sensor or thermostat with the numbers at both ends of its axis; read as one line. Where the ranges can be
 * edited it has an edit button, and a device without ranges an "Add colour ranges" row; both send [DetailIntent.EditRanges].
 */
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
        val info = view.findViewById<View>(R.id.detail_range_info)
        val edit = view.findViewById<View>(R.id.detail_range_edit)
        val add = view.findViewById<View>(R.id.detail_range_add)
        // listeners are set before the state is shown and only send on a tap
        edit.setOnClickListener { send(DetailIntent.EditRanges) }
        add.setOnClickListener { send(DetailIntent.EditRanges) }
        val hasBar = description != null
        if (!hasBar && !layout.rangeEditable) {
            view.visibility = View.GONE
            return
        }
        view.visibility = View.VISIBLE
        info.visibility = if (hasBar) View.VISIBLE else View.GONE
        info.contentDescription = description
        edit.visibility = if (hasBar && layout.rangeEditable) View.VISIBLE else View.GONE
        add.visibility = if (!hasBar && layout.rangeEditable) View.VISIBLE else View.GONE
    }
}
