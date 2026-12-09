package nl.hnogames.domoticz.ui.device.card.controls

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.UiText
import nl.hnogames.domoticz.ui.device.resolve

/** The current evohome mode as a button; a tap lets the user choose another one. */
object EvohomeModeBinder : ControlBinder<DeviceControl.EvohomeMode> {
    override fun create(parent: ViewGroup): View =
        LayoutInflater.from(parent.context).inflate(R.layout.item_device_control_button, parent, false)

    override fun bind(view: View, control: DeviceControl.EvohomeMode, model: DeviceUiModel, send: (DeviceControl, Int) -> Unit) {
        view.setOnClickListener(null)
        (view as TextView).text = UiText.ArrayMapped(R.array.evohome_states, R.array.evohome_state_names, control.raw).resolve(view.context)
        view.setOnClickListener { send(control, 0) }
    }
}
