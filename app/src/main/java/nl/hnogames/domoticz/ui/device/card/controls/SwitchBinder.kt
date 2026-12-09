package nl.hnogames.domoticz.ui.device.card.controls

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.google.android.material.materialswitch.MaterialSwitch
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.card.DeviceCardCallbacks

/** The on/off switch of a toggle, dimmer or colour light. */
object SwitchBinder : ControlBinder<DeviceControl.Switch> {
    override fun create(parent: ViewGroup): View =
        LayoutInflater.from(parent.context).inflate(R.layout.item_device_control_switch, parent, false)

    override fun bind(view: View, control: DeviceControl.Switch, model: DeviceUiModel, send: (DeviceControl, Int) -> Unit) {
        val toggle = view as MaterialSwitch
        // a click listener, not a checked listener: setting the bound state below can then never send anything
        toggle.setOnClickListener(null)
        toggle.isChecked = control.checked
        toggle.contentDescription = model.name
        toggle.setOnClickListener {
            send(control, if (toggle.isChecked) DeviceCardCallbacks.ARG_ON else DeviceCardCallbacks.ARG_OFF)
            // the switch flips itself on a tap; the bound state wins until the model changes
            toggle.isChecked = control.checked
        }
    }
}
