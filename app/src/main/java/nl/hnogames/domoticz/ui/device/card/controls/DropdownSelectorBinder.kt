package nl.hnogames.domoticz.ui.device.card.controls

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.google.android.material.button.MaterialButton
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.card.DeviceMenuPopup

/**
 * A selector with many options (or the dropdown style) as a button with the current option and a chevron; a tap
 * opens the options in the same popup as the overflow menu. The argument sent is the index of the option.
 * The label only changes with the next bind, so a cancelled password dialog leaves the old option shown.
 */
object DropdownSelectorBinder : ControlBinder<DeviceControl.Selector> {
    override fun create(parent: ViewGroup): View =
        LayoutInflater.from(parent.context).inflate(R.layout.item_device_control_dropdown, parent, false)

    override fun bind(view: View, control: DeviceControl.Selector, model: DeviceUiModel, send: (DeviceControl, Int) -> Unit) {
        val button = view as MaterialButton
        button.setOnClickListener(null)
        val labels = control.options.map { it.label }
        show(button, model, SelectorState.selectedLabel(control))
        button.setOnClickListener {
            DeviceMenuPopup.showOptions(button, labels, SelectorState.checkedIndex(control)) { index ->
                send(control, index)
            }
        }
    }

    private fun show(button: MaterialButton, model: DeviceUiModel, label: String?) {
        val text = label ?: button.context.getString(R.string.choose_status)
        button.text = text
        button.contentDescription = model.name + ", " + text
    }
}
