package nl.hnogames.domoticz.ui.device.card.controls

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.google.android.material.button.MaterialButton
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticzapi.DomoticzValues.Device.Blind.Action

/**
 * Up, stop (only when the blind has one) and down. The argument sent is the `DomoticzValues.Device.Blind.Action`.
 * The up and down arrows do not mirror in right-to-left layouts.
 */
object BlindsBinder : ControlBinder<DeviceControl.Blinds> {
    override fun create(parent: ViewGroup): View =
        LayoutInflater.from(parent.context).inflate(R.layout.item_device_control_blinds, parent, false)

    override fun bind(view: View, control: DeviceControl.Blinds, model: DeviceUiModel, send: (DeviceControl, Int) -> Unit) {
        val up = view.findViewById<View>(R.id.dz_btn_up)
        val stop = view.findViewById<View>(R.id.dz_btn_stop)
        val down = view.findViewById<View>(R.id.dz_btn_down)
        up.setOnClickListener(null)
        stop.setOnClickListener(null)
        down.setOnClickListener(null)
        stop.visibility = if (control.hasStop) View.VISIBLE else View.GONE
        up.setOnClickListener { send(control, Action.OPEN) }
        stop.setOnClickListener { send(control, Action.STOP) }
        down.setOnClickListener { send(control, Action.CLOSE) }
        TakenButton.bind(stop as MaterialButton, model.key, nl.hnogames.domoticzapi.R.drawable.dz_stop)
    }
}
