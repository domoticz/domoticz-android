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
        val holder = (toggle.getTag(R.id.dz_control_holder) as? Holder) ?: Holder().also { toggle.setTag(R.id.dz_control_holder, it) }
        // a checked listener, not a click listener: a thumb drag commits through setChecked() without a click.
        // The bound state is applied with the listener muted so that can never send anything.
        holder.checked = control.checked
        holder.send = null
        apply(toggle, holder)
        toggle.contentDescription = model.name
        holder.send = send
        toggle.setOnCheckedChangeListener { _, isChecked ->
            if (holder.muted) return@setOnCheckedChangeListener
            send(control, if (isChecked) DeviceCardCallbacks.ARG_ON else DeviceCardCallbacks.ARG_OFF)
            // the bound state is applied again, so a cancelled password dialog does not leave the switch wrong;
            // posted because the switch is still committing the change
            toggle.post { apply(toggle, holder) }
        }
    }

    /** State of one switch, kept in a view tag. */
    private class Holder {
        var muted = false
        var checked = false
        var send: ((DeviceControl, Int) -> Unit)? = null
    }

    private fun apply(toggle: MaterialSwitch, holder: Holder) {
        holder.muted = true
        toggle.isChecked = holder.checked
        holder.muted = false
    }
}
