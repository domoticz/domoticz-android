package nl.hnogames.domoticz.ui.device.card.controls

import android.view.View
import android.view.ViewGroup
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.card.DeviceCardCallbacks

/**
 * Creates and binds the widget of one [DeviceControl] type inside a [nl.hnogames.domoticz.ui.device.card.DeviceCardView].
 * A view made by [create] is reused for every later [bind] of a control of the same type (RecyclerView recycling), so
 * [bind] must null every listener before it applies state: applying state must never send anything.
 *
 * [send] reports a use of the control; the meaning of its int argument is per control, see [DeviceCardCallbacks.onControl].
 */
interface ControlBinder<T : DeviceControl> {
    fun create(parent: ViewGroup): View

    fun bind(view: View, control: T, model: DeviceUiModel, send: (DeviceControl, Int) -> Unit)
}
