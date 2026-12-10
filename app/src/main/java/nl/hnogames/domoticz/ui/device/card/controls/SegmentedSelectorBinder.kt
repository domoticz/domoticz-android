package nl.hnogames.domoticz.ui.device.card.controls

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceUiModel

/**
 * A selector with few options as a joined button group: single selection and a selection is required, so the
 * checked button is always the current option, and none is checked when the device has no known option.
 * The argument sent is the index of the option; [nl.hnogames.domoticz.ui.device.card.DeviceCardActions] turns it into
 * the value for the fragment. The bound option is shown again after a send.
 */
object SegmentedSelectorBinder : ControlBinder<DeviceControl.Selector> {
    /** State of one group, kept in a view tag. The group's single listener is installed in [create]; [muted] detaches it. */
    private class Holder {
        var muted = false
        var send: ((DeviceControl, Int) -> Unit)? = null
        var control: DeviceControl.Selector? = null
        var labels: List<String>? = null
    }

    override fun create(parent: ViewGroup): View {
        val group = LayoutInflater.from(parent.context).inflate(R.layout.item_device_control_segmented, parent, false) as MaterialButtonToggleGroup
        val holder = Holder()
        group.setTag(R.id.dz_control_holder, holder)
        group.addOnButtonCheckedListener { g, checkedId, isChecked ->
            if (isChecked && !holder.muted) {
                val control = holder.control
                val index = g.indexOfChild(g.findViewById(checkedId))
                if (control != null && index >= 0) {
                    holder.send?.invoke(control, index)
                    // the bound state is applied again (posted: the group is still committing the change), so a
                    // cancelled password dialog does not leave the wrong option checked
                    g.post { applyChecked(g, holder) }
                }
            }
        }
        return group
    }

    override fun bind(view: View, control: DeviceControl.Selector, model: DeviceUiModel, send: (DeviceControl, Int) -> Unit) {
        val group = view as MaterialButtonToggleGroup
        val holder = group.getTag(R.id.dz_control_holder) as Holder
        holder.send = null
        holder.muted = true // the checked state below is applied with the listener detached
        val labels = control.options.map { it.label }
        if (!SelectorState.sameOptions(holder.labels, labels)) {
            group.removeAllViews()
            val inflater = LayoutInflater.from(group.context)
            for (label in labels) {
                val button = inflater.inflate(R.layout.item_device_control_segment, group, false) as MaterialButton
                button.id = View.generateViewId()
                button.text = label
                group.addView(button)
            }
            holder.labels = labels
        }
        holder.control = control
        holder.muted = false
        applyChecked(group, holder)
        holder.send = send
    }

    /** Checks the bound option with the listener muted. */
    private fun applyChecked(group: MaterialButtonToggleGroup, holder: Holder) {
        val control = holder.control ?: return
        val checked = SelectorState.checkedIndex(control)
        holder.muted = true
        if (checked == null) group.clearChecked() else group.check(group.getChildAt(checked).id)
        holder.muted = false
    }
}
