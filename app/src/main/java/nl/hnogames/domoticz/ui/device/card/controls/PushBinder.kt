package nl.hnogames.domoticz.ui.device.card.controls

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.google.android.material.button.MaterialButton
import android.widget.TextView
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.card.DeviceCardCallbacks

/** The Push On and Push Off button. */
object PushBinder : ControlBinder<DeviceControl.Push> {
    override fun create(parent: ViewGroup): View =
        LayoutInflater.from(parent.context).inflate(R.layout.item_device_control_push, parent, false)

    override fun bind(view: View, control: DeviceControl.Push, model: DeviceUiModel, send: (DeviceControl, Int) -> Unit) {
        view.setOnClickListener(null)
        (view as TextView).setText(if (control.on) R.string.button_state_on else R.string.button_state_off)
        view.setOnClickListener { send(control, DeviceCardCallbacks.ARG_ON) }
        TakenButton.bind(view as MaterialButton, model.key)
    }
}
