package nl.hnogames.domoticz.ui.device.card.controls

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.google.android.material.button.MaterialButton
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.card.DeviceCardCallbacks

/** The scene button. */
object ActivateBinder : ControlBinder<DeviceControl.Activate> {
    override fun create(parent: ViewGroup): View =
        LayoutInflater.from(parent.context).inflate(R.layout.item_device_control_activate, parent, false)

    override fun bind(view: View, control: DeviceControl.Activate, model: DeviceUiModel, send: (DeviceControl, Int) -> Unit) {
        view.setOnClickListener(null)
        view.setOnClickListener { send(control, DeviceCardCallbacks.ARG_ON) }
        TakenButton.bind(view as MaterialButton, model.key)
    }
}
