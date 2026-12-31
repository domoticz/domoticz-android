package nl.hnogames.domoticz.ui.device.card.controls

import com.google.android.material.button.MaterialButton
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceKey
import nl.hnogames.domoticz.ui.device.card.TakenCheck

/** The check mark on a button of the detail sheet, which covers the card: it takes the place of the icon for a moment. */
object TakenButton {
    fun bind(button: MaterialButton, key: DeviceKey, icon: Int = 0) {
        val check = button.getTag(R.id.dz_taken) as? TakenCheck ?: TakenCheck(button) { taken ->
            val shown = if (taken) R.drawable.check_24px else icon
            if (shown == 0) button.icon = null else button.setIconResource(shown)
        }.also { button.setTag(R.id.dz_taken, it) }
        check.key = key
    }
}
