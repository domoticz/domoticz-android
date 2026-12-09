package nl.hnogames.domoticz.ui.device.card.controls

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceUiModel

/** Arm or disarm: the button names what a tap offers; it opens the security panel dialog. */
object SecurityArmBinder : ControlBinder<DeviceControl.SecurityArm> {
    override fun create(parent: ViewGroup): View =
        LayoutInflater.from(parent.context).inflate(R.layout.item_device_control_button, parent, false)

    override fun bind(view: View, control: DeviceControl.SecurityArm, model: DeviceUiModel, send: (DeviceControl, Int) -> Unit) {
        view.setOnClickListener(null)
        (view as TextView).setText(if (control.armed) R.string.button_disarm else R.string.button_arm)
        view.setOnClickListener { send(control, 0) }
    }
}
