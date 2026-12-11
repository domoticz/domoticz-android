package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticz.ui.device.DeviceCategory
import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.UiText

/** Wanted tile width in grid columns (1 or 2) of a device. Separate from [DeviceUiModel.tileSpan], which the current grid uses. */
object TileSpan {
    private const val LONG_TEXT = 24

    fun of(model: DeviceUiModel): Int {
        if (model.cameraIdx != null) return 2
        return when (model.family) {
            DeviceFamily.TEXT -> {
                val text = (model.status as? UiText.Raw)?.text.orEmpty()
                if (text.length > LONG_TEXT || text.contains('\n') || model.category == DeviceCategory.ALERT) 2 else 1
            }
            DeviceFamily.SENSOR -> if (model.secondary.size >= 2) 2 else 1
            else -> 1
        }
    }
}
