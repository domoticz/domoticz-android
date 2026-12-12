package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.SparkKey

/** The blocks of the device detail sheet, declared in the order the sheet shows them. */
enum class DetailSection {
    HEADER, CONTROLS, LEVEL_SLIDER, SETPOINT, MODE, FOLLOW_SCHEDULE, VALUES, GRAPH, CAMERA, LOG, TIMERS, NOTIFICATIONS, INFO
}

/**
 * What the sheet shows for one device. [sections] is in [DetailSection] order. [controls] are the controls drawn by
 * the card control binders (everything except the setpoint and the mode selector, which have their own section).
 */
data class DetailLayout(
    val sections: List<DetailSection>,
    val controls: List<DeviceControl>,
    val setpoint: DeviceControl.Setpoint?,
    /** False for a protected evohome zone: its setpoint is sent without a password, so the sheet only shows it. */
    val setpointEditable: Boolean,
    val modes: DeviceControl.ModeSelector?,
    /** The sensor of the graph section; null when there is none. */
    val graph: SparkKey?
) {
    operator fun contains(section: DetailSection): Boolean = section in sections
}

/** Decides which sections and controls the detail sheet shows for a model. Pure, so every family is tested on the JVM. */
object DetailSections {
    /** Families with a history graph; text and binary sensors have none even if a model carried a key. */
    private val GRAPH_FAMILIES = setOf(DeviceFamily.SENSOR, DeviceFamily.THERMOSTAT)

    @JvmStatic
    fun of(model: DeviceUiModel): DetailLayout {
        val setpoint = model.controls.filterIsInstance<DeviceControl.Setpoint>().firstOrNull()
        val modes = model.controls.filterIsInstance<DeviceControl.ModeSelector>().firstOrNull()?.takeIf { it.modes.isNotEmpty() }
        val controls = model.controls.filter { it !is DeviceControl.Setpoint && it !is DeviceControl.ModeSelector }
        val graph = model.spark?.takeIf { model.family in GRAPH_FAMILIES }
        // a protected plain thermostat asks for the password per send; a protected evohome zone is kept read-only like the row
        val editable = setpoint != null && !(model.isProtected && model.isEvohomeZone)
        val followSchedule = editable && model.isEvohomeZone &&
            !"Auto".equals(model.evohomeZoneState, ignoreCase = true)

        val sections = buildList {
            add(DetailSection.HEADER)
            if (controls.isNotEmpty()) add(DetailSection.CONTROLS)
            if (model.level != null) add(DetailSection.LEVEL_SLIDER)
            if (setpoint != null) add(DetailSection.SETPOINT)
            if (modes != null) add(DetailSection.MODE)
            if (followSchedule) add(DetailSection.FOLLOW_SCHEDULE)
            if (DetailValues.rows(model).isNotEmpty()) add(DetailSection.VALUES)
            if (graph != null) add(DetailSection.GRAPH)
            if (model.cameraIdx != null) add(DetailSection.CAMERA)
            add(DetailSection.LOG)
            if (model.hasTimers) add(DetailSection.TIMERS)
            if (model.hasNotifications) add(DetailSection.NOTIFICATIONS)
            add(DetailSection.INFO)
        }
        return DetailLayout(sections, controls, setpoint, editable, modes, graph)
    }
}
