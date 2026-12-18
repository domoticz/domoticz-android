package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.SparkKey
import nl.hnogames.domoticz.ui.device.history.TimerTogglePolicy

/** The blocks of the device detail sheet, declared in the order the sheet shows them. */
enum class DetailSection {
    HEADER, CONTROLS, LEVEL_SLIDER, COLOR, SETPOINT, MODE, FOLLOW_SCHEDULE, RANGE, VALUES, GRAPH, CAMERA, LOG, TIMERS, NOTIFICATIONS
}

/**
 * What the sheet shows for one device. [sections] is in [DetailSection] order. [controls] are the controls drawn by
 * the card control binders (everything except the setpoint, the mode selector and the colour swatch, which have their own section).
 */
data class DetailLayout(
    val sections: List<DetailSection>,
    val controls: List<DeviceControl>,
    val setpoint: DeviceControl.Setpoint?,
    /** False for a protected evohome zone: its setpoint is sent without a password, so the sheet only shows it. */
    val setpointEditable: Boolean,
    val modes: DeviceControl.ModeSelector?,
    /** The colour of a colour light; null when the device has none. */
    val color: DeviceControl.ColorSwatch?,
    /** The sensor of the graph section; null when there is none. */
    val graph: SparkKey?,
    /** True when the colour ranges may be changed from the sheet (a range format and rights that allow it). */
    val rangeEditable: Boolean = false
) {
    operator fun contains(section: DetailSection): Boolean = section in sections
}

/** Decides which sections and controls the detail sheet shows for a model. Pure, so every family is tested on the JVM. */
object DetailSections {
    /** Families with a history graph; text and binary sensors have none even if a model carried a key. */
    private val GRAPH_FAMILIES = setOf(DeviceFamily.SENSOR, DeviceFamily.THERMOSTAT)

    @JvmStatic
    fun of(model: DeviceUiModel, rights: Int? = null): DetailLayout {
        val setpoint = model.controls.filterIsInstance<DeviceControl.Setpoint>().firstOrNull()
        val modes = model.controls.filterIsInstance<DeviceControl.ModeSelector>().firstOrNull()?.takeIf { it.modes.isNotEmpty() }
        val color = model.controls.filterIsInstance<DeviceControl.ColorSwatch>().firstOrNull()
        val controls = model.controls.filter {
            it !is DeviceControl.Setpoint && it !is DeviceControl.ModeSelector && it !is DeviceControl.ColorSwatch
        }
        val graph = model.spark?.takeIf { model.family in GRAPH_FAMILIES }
        // a protected plain thermostat asks for the password per send; a protected evohome zone is kept read-only like the row
        val editable = setpoint != null && !(model.isProtected && model.isEvohomeZone)
        val followSchedule = editable && model.isEvohomeZone &&
            !"Auto".equals(model.evohomeZoneState, ignoreCase = true)

        // rights as TimerTogglePolicy reads them: admins and unknown rights edit; a known non-admin only sees the bar
        val rangeEditable = model.rangeFormat != null && model.family in GRAPH_FAMILIES && TimerTogglePolicy.allowed(rights)
        val sections = buildList {
            add(DetailSection.HEADER)
            if (controls.isNotEmpty()) add(DetailSection.CONTROLS)
            if (model.level != null) add(DetailSection.LEVEL_SLIDER)
            if (color != null) add(DetailSection.COLOR)
            if (setpoint != null) add(DetailSection.SETPOINT)
            if (modes != null) add(DetailSection.MODE)
            if (followSchedule) add(DetailSection.FOLLOW_SCHEDULE)
            if ((model.rangeBar != null || rangeEditable) && model.family in GRAPH_FAMILIES) add(DetailSection.RANGE)
            if (DetailValues.rows(model).isNotEmpty()) add(DetailSection.VALUES)
            if (graph != null) add(DetailSection.GRAPH)
            if (model.cameraIdx != null) add(DetailSection.CAMERA)
            // the graph section carries the history; without ranges it hides itself, so the log row stays
            if (graph == null || GraphRange.available(graph.sensor).isEmpty()) add(DetailSection.LOG)
            if (model.hasTimers) add(DetailSection.TIMERS)
            if (model.hasNotifications) add(DetailSection.NOTIFICATIONS)
        }
        return DetailLayout(sections, controls, setpoint, editable, modes, color, graph, rangeEditable)
    }
}
