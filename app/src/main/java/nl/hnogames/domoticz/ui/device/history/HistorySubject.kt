package nl.hnogames.domoticz.ui.device.history

import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.KeySource
import nl.hnogames.domoticz.ui.device.SensorLogRoute

enum class HistoryTab { LOG, TIMERS, NOTIFICATIONS }

/** Which server log a subject has: the switch log (also for a selector or dimmer), the scene log or the text log. */
enum class LogSource { SWITCH, SCENE, TEXT }

/**
 * What the history screen shows for one device or scene: its tabs follow from what it has. [levelNames] is the full
 * selector level list (index = level / 10), when the subject is a selector.
 */
data class HistorySubject(
    val source: KeySource,
    val idx: Int,
    val name: String,
    val log: LogSource?,
    val timers: Boolean,
    val notifications: Boolean,
    val levelNames: List<String>?,
    /** A dimmer or colour light: a timer level above 0 is a "set level" action. */
    val dimmer: Boolean = false
) {
    val tabs: List<HistoryTab>
        get() = buildList {
            if (log != null) add(HistoryTab.LOG)
            if (timers) add(HistoryTab.TIMERS)
            if (notifications && source == KeySource.DEVICE) add(HistoryTab.NOTIFICATIONS)
        }

    /** [wanted] when the subject has that tab, else its first tab, else null. */
    fun initialTab(wanted: HistoryTab): HistoryTab? = tabs.let { if (wanted in it) wanted else it.firstOrNull() }

    /** The timers of a scene or group are scene timers, with their own server calls. */
    val timersAreScene: Boolean get() = source == KeySource.SCENE

    companion object {
        fun of(model: DeviceUiModel, log: LogSource? = defaultLog(model), levelNames: List<String>? = null) = HistorySubject(
            source = model.key.source,
            idx = model.key.idx,
            name = model.name,
            log = log,
            timers = model.hasTimers,
            notifications = model.hasNotifications,
            levelNames = levelNames,
            dimmer = model.family == DeviceFamily.DIMMER || model.family == DeviceFamily.COLOR_LIGHT ||
                model.family == DeviceFamily.BLINDS_PERCENT
        )

        /** Scenes have the scene log, text devices the text log, sensors and thermostats a graph instead (none); the rest the switch log. */
        fun defaultLog(model: DeviceUiModel): LogSource? = when {
            model.key.source == KeySource.SCENE -> LogSource.SCENE
            model.family == DeviceFamily.TEXT -> LogSource.TEXT
            model.family == DeviceFamily.SENSOR || model.family == DeviceFamily.THERMOSTAT ||
                model.family == DeviceFamily.THERMOSTAT_MODE -> null
            else -> LogSource.SWITCH
        }

        /** The log a sensor's [route] opens; a graph is not a log. */
        fun logSourceOf(route: SensorLogRoute): LogSource? = when (route) {
            SensorLogRoute.TextLog -> LogSource.TEXT
            SensorLogRoute.SwitchLog -> LogSource.SWITCH
            is SensorLogRoute.Graph -> null
        }
    }
}
