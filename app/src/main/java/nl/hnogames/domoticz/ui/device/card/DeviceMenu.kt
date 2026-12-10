package nl.hnogames.domoticz.ui.device.card

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceUiModel

/** Items of the overflow menu of a device card, in menu order. */
enum class DeviceMenuItem { INFO, LOG, MODE, TIMERS, NOTIFICATIONS, CAMERA, FAVORITE }

/** One row of a [DeviceMenuPopup]: neutral, so the scene menu and the device menu share the popup. */
data class MenuRow(
    val item: DeviceMenuItem,
    @StringRes val label: Int,
    @DrawableRes val icon: Int,
    /** Tinted with the primary colour instead of on-surface-variant. */
    val highlighted: Boolean
)

/** Labels and icons shared by every overflow menu. */
object DeviceMenu {
    @JvmStatic
    @StringRes
    fun labelRes(item: DeviceMenuItem, isFavorite: Boolean): Int = when (item) {
        DeviceMenuItem.INFO -> R.string.details
        DeviceMenuItem.LOG -> R.string.button_status_log
        DeviceMenuItem.MODE -> R.string.set_mode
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
        DeviceMenuItem.MODE -> nl.hnogames.domoticzapi.R.drawable.dz_device_thermostat
        DeviceMenuItem.TIMERS -> nl.hnogames.domoticzapi.R.drawable.dz_schedule
        DeviceMenuItem.NOTIFICATIONS -> nl.hnogames.domoticzapi.R.drawable.dz_notifications_active
        DeviceMenuItem.CAMERA -> nl.hnogames.domoticzapi.R.drawable.dz_videocam
        DeviceMenuItem.FAVORITE -> if (isFavorite) nl.hnogames.domoticzapi.R.drawable.dz_star_fill else nl.hnogames.domoticzapi.R.drawable.dz_star
    }

    /** Only the remove-from-dashboard star is tinted primary. */
    @JvmStatic
    fun isHighlighted(item: DeviceMenuItem, isFavorite: Boolean): Boolean = item == DeviceMenuItem.FAVORITE && isFavorite

    @JvmStatic
    fun row(item: DeviceMenuItem, isFavorite: Boolean) =
        MenuRow(item, labelRes(item, isFavorite), iconRes(item, isFavorite), isHighlighted(item, isFavorite))
}
