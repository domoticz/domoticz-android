package nl.hnogames.domoticz.ui.device.card

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import nl.hnogames.domoticz.R

/** Actions of the detail sheet that a device card event can route to; shared with the scene items. */
enum class DeviceMenuItem { INFO, LOG, TIMERS, NOTIFICATIONS, CAMERA, FAVORITE }

/** Labels and icons of the [DeviceMenuItem]s. */
object DeviceMenu {
    @JvmStatic
    @StringRes
    fun labelRes(item: DeviceMenuItem, isFavorite: Boolean): Int = when (item) {
        DeviceMenuItem.INFO -> R.string.details
        DeviceMenuItem.LOG -> R.string.button_status_log
        DeviceMenuItem.TIMERS -> R.string.timers
        DeviceMenuItem.NOTIFICATIONS -> R.string.button_status_notifications
        DeviceMenuItem.CAMERA -> R.string.cameraActivity_name
        DeviceMenuItem.FAVORITE -> if (isFavorite) R.string.remove_from_dashboard else R.string.add_to_dashboard
    }

    @JvmStatic
    @DrawableRes
    fun iconRes(item: DeviceMenuItem, isFavorite: Boolean): Int = when (item) {
        DeviceMenuItem.INFO -> nl.hnogames.domoticzapi.R.drawable.dz_info
        DeviceMenuItem.LOG -> nl.hnogames.domoticzapi.R.drawable.dz_history
        DeviceMenuItem.TIMERS -> nl.hnogames.domoticzapi.R.drawable.dz_schedule
        DeviceMenuItem.NOTIFICATIONS -> nl.hnogames.domoticzapi.R.drawable.dz_notifications_active
        DeviceMenuItem.CAMERA -> nl.hnogames.domoticzapi.R.drawable.dz_videocam
        DeviceMenuItem.FAVORITE -> if (isFavorite) nl.hnogames.domoticzapi.R.drawable.dz_star_fill else nl.hnogames.domoticzapi.R.drawable.dz_star
    }
}
