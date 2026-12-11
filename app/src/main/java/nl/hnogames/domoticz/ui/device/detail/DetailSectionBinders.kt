package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.card.DeviceMenu
import nl.hnogames.domoticz.ui.device.card.DeviceMenuItem

/** The binder of each detail section. A section without a binder renders nothing. */
object DetailSectionBinders {
    private val log = RowBinder(R.string.button_status_log, DeviceMenu.iconRes(DeviceMenuItem.LOG, false), DetailIntent.Log)
    private val timers = RowBinder(R.string.timers, DeviceMenu.iconRes(DeviceMenuItem.TIMERS, false), DetailIntent.Timers)
    private val notifications =
        RowBinder(R.string.button_status_notifications, DeviceMenu.iconRes(DeviceMenuItem.NOTIFICATIONS, false), DetailIntent.Notifications)

    /** Opens the legacy device info dialog, which keeps the Night and Full buttons. */
    private val info = RowBinder(R.string.detail_device_info, DeviceMenu.iconRes(DeviceMenuItem.INFO, false), DetailIntent.Info)

    /**
     * The binder for [section]. The level slider, setpoint, mode and follow-schedule sections (step C5) and the graph
     * (step C6) have none yet: register their binders here and they appear in the sheet, nothing else has to change.
     */
    @JvmStatic
    fun forSection(section: DetailSection): DetailSectionBinder? = when (section) {
        DetailSection.HEADER -> HeaderBinder
        DetailSection.CONTROLS -> ControlsSectionBinder
        DetailSection.CAMERA -> CameraSectionBinder
        DetailSection.LOG -> log
        DetailSection.TIMERS -> timers
        DetailSection.NOTIFICATIONS -> notifications
        DetailSection.INFO -> info
        DetailSection.LEVEL_SLIDER, DetailSection.SETPOINT, DetailSection.MODE, DetailSection.FOLLOW_SCHEDULE, DetailSection.GRAPH -> null
    }
}
