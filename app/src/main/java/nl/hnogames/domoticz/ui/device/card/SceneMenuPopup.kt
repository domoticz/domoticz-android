package nl.hnogames.domoticz.ui.device.card

import android.view.View
import nl.hnogames.domoticz.ui.device.DeviceUiModel

/** The overflow menu of a scene or group card; a thin mapping of [SceneMenuItem] onto the shared [DeviceMenuPopup]. */
object SceneMenuPopup {
    fun interface Listener {
        fun onItem(item: SceneMenuItem)
    }

    @JvmStatic
    fun show(anchor: View, model: DeviceUiModel, items: List<SceneMenuItem>, listener: Listener) {
        val rows = items.map { SceneCardActions.row(it, model) }
        DeviceMenuPopup.show(anchor, rows) { picked ->
            items.firstOrNull { it.device == picked }?.let(listener::onItem)
        }
    }
}
