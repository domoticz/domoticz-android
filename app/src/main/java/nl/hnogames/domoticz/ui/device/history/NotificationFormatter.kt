package nl.hnogames.domoticz.ui.device.history

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.UiText
import nl.hnogames.domoticzapi.Containers.NotificationInfo

data class NotificationRow(val title: UiText, val priority: UiText, val systems: UiText)

object NotificationFormatter {
    /** The custom message, else the parameters with ";" as spaces; the priority as "Priority: High"; the systems or "All Systems". */
    fun format(info: NotificationInfo): NotificationRow {
        val title = info.customMessage?.takeIf { it.isNotBlank() } ?: info.params.orEmpty().replace(";", " ").trim()
        val level = when (info.priority) {
            0 -> UiText.Res(R.string.normal)
            1 -> UiText.Res(R.string.high)
            2 -> UiText.Res(R.string.emergency)
            -1 -> UiText.Res(R.string.low)
            -2 -> UiText.Res(R.string.verylow)
            else -> UiText.Raw(info.priority.toString())
        }
        val systems = info.activeSystems?.takeIf { it.isNotBlank() }
        return NotificationRow(
            title = UiText.Raw(title),
            priority = UiText.Labeled(UiText.Res(R.string.priority), level),
            systems = if (systems == null) UiText.Res(R.string.allsystems)
            else UiText.Labeled(UiText.Res(R.string.systems), UiText.Raw(systems.replace(";", ", ")))
        )
    }
}
