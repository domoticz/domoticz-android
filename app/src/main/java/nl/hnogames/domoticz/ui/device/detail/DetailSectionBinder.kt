package nl.hnogames.domoticz.ui.device.detail

import android.view.View
import android.view.ViewGroup
import nl.hnogames.domoticz.ui.device.DeviceUiModel

/**
 * Creates and binds the view of one [DetailSection] in the detail sheet. A view made by [create] is bound again for every
 * later model of the same device, so [bind] must null every listener it sets before it applies state: applying state must
 * never send anything. [send] reports what the user did.
 */
interface DetailSectionBinder {
    fun create(parent: ViewGroup): View

    fun bind(view: View, layout: DetailLayout, model: DeviceUiModel, send: (DetailIntent) -> Unit)
}
