package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.card.DeviceMenu
import nl.hnogames.domoticz.ui.device.card.DeviceMenuItem

/** The binder of each detail section. A section without a binder renders nothing. */
object DetailSectionBinders {
    private val notifications =
        RowBinder(R.string.button_status_notifications, DeviceMenu.iconRes(DeviceMenuItem.NOTIFICATIONS, false), DetailIntent.Notifications)

    /** The binder for [section]. */
    @JvmStatic
    fun forSection(section: DetailSection): DetailSectionBinder? = when (section) {
        DetailSection.HEADER -> HeaderBinder
        DetailSection.CONTROLS -> ControlsSectionBinder
        DetailSection.CAMERA -> CameraSectionBinder
        DetailSection.LOG -> LogPreviewBinder
        DetailSection.TIMERS -> TimerPreviewBinder
        DetailSection.NOTIFICATIONS -> notifications
        DetailSection.LEVEL_SLIDER -> LevelSliderBinder
        DetailSection.COLOR -> ColorSectionBinder
        DetailSection.SETPOINT -> SetpointBinder
        DetailSection.MODE -> ModeSelectorBinder
        DetailSection.FOLLOW_SCHEDULE -> FollowScheduleBinder
        DetailSection.RANGE -> RangeBarSectionBinder
        DetailSection.VALUES -> ValuesSectionBinder
        DetailSection.GRAPH -> GraphSectionBinder
    }
}
