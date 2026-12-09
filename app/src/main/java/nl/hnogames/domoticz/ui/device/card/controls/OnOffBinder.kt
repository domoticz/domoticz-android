package nl.hnogames.domoticz.ui.device.card.controls

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.google.android.material.button.MaterialButtonToggleGroup
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.card.DeviceCardCallbacks
import nl.hnogames.domoticz.ui.device.card.DeviceCardState
import nl.hnogames.domoticz.ui.device.card.OnOffSelection

/** The group On and Off buttons: a toggle group of which the bound state decides what is checked; Mixed checks neither. */
object OnOffBinder : ControlBinder<DeviceControl.OnOff> {
    override fun create(parent: ViewGroup): View =
        LayoutInflater.from(parent.context).inflate(R.layout.item_device_control_onoff, parent, false)

    override fun bind(view: View, control: DeviceControl.OnOff, model: DeviceUiModel, send: (DeviceControl, Int) -> Unit) {
        val group = view as MaterialButtonToggleGroup
        val on = group.findViewById<View>(R.id.dz_btn_on)
        val off = group.findViewById<View>(R.id.dz_btn_off)
        on.setOnClickListener(null)
        off.setOnClickListener(null)
        // no checked listener is ever registered on the group, so applying the state cannot send anything
        apply(group, DeviceCardState.onOffSelection(model))
        // the buttons toggle themselves on a tap, so the bound state is applied again after the callback
        on.setOnClickListener { send(control, DeviceCardCallbacks.ARG_ON); apply(group, DeviceCardState.onOffSelection(model)) }
        off.setOnClickListener { send(control, DeviceCardCallbacks.ARG_OFF); apply(group, DeviceCardState.onOffSelection(model)) }
    }

    private fun apply(group: MaterialButtonToggleGroup, selection: OnOffSelection) {
        when (selection) {
            OnOffSelection.ON -> group.check(R.id.dz_btn_on)
            OnOffSelection.OFF -> group.check(R.id.dz_btn_off)
            OnOffSelection.NEITHER -> group.clearChecked()
        }
    }
}
