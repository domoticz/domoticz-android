package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.Badge
import nl.hnogames.domoticz.ui.device.CellState
import nl.hnogames.domoticz.ui.device.DeviceCategory
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.UiText
import nl.hnogames.domoticz.ui.device.range.RangeBar

/** How a tile is coloured. */
enum class TileRole {
    /** Neutral surface, on-surface-variant glyph. */
    OFF,

    /** The whole card in the hue container. */
    ON_HUE,

    /** Neutral surface with a fill up to the level. */
    ON_LEVEL,

    /** Neutral surface, primary glyph: scenes and read-only values. */
    STATELESS,

    /** Unreachable: outline and a faded glyph. */
    OFFLINE
}

/**
 * What a tile shows besides its icon and name: an optional large [value] (sensors and thermostats) and a one-line
 * [status]. Pure, so it is tested on the JVM; the view resolves the [UiText]s.
 */
data class TileContent(
    val value: UiText?,
    val status: UiText,
    val statusMaxLines: Int,
    val role: TileRole,
    /** The ranges of a sensor or thermostat for the bar along the top outline of the tile; null when offline, without ranges or on a camera tile. */
    val rangeBar: RangeBar? = null
) {
    companion object {
        private const val SEPARATOR = " · "
        private val EMPTY = UiText.Raw("")

        /** [showRangeBar] false (the "Show range bars on cards" setting) leaves the tile without a bar. */
        fun of(model: DeviceUiModel, showRangeBar: Boolean = true): TileContent {
            val offline = Badge.UNREACHABLE in model.badges
            // a wide tile (long text, alert, a sensor with several values) has room for a second status line
            val maxLines = if (TileSpan.of(model) == 2) 2 else 1
            val role = roleOf(model, offline)
            if (offline) return TileContent(null, UiText.Res(R.string.tile_status_unreachable), 1, role)
            val (value, status) = when (model.family) {
                DeviceFamily.SENSOR -> sensor(model)
                DeviceFamily.THERMOSTAT -> thermostat(model)
                else -> null to statusLine(model)
            }
            val bar = model.rangeBar?.takeIf { showRangeBar && model.cameraIdx == null && (model.family == DeviceFamily.SENSOR || model.family == DeviceFamily.THERMOSTAT) }
            return TileContent(value, status, maxLines, role, bar)
        }

        private fun roleOf(model: DeviceUiModel, offline: Boolean): TileRole = when {
            offline -> TileRole.OFFLINE
            model.cellState == CellState.STATELESS -> TileRole.STATELESS
            // a value tile is not "on": only an alert lights up
            model.category != DeviceCategory.ALERT && model.family in VALUE_FAMILIES -> TileRole.STATELESS
            model.level != null && (model.isOn || model.family == DeviceFamily.BLINDS_PERCENT) -> TileRole.ON_LEVEL
            model.isOn -> TileRole.ON_HUE
            else -> TileRole.OFF
        }

        private val VALUE_FAMILIES = setOf(DeviceFamily.SENSOR, DeviceFamily.TEXT, DeviceFamily.THERMOSTAT, DeviceFamily.THERMOSTAT_MODE)

        private fun statusLine(model: DeviceUiModel): UiText = when (model.family) {
            DeviceFamily.DIMMER, DeviceFamily.COLOR_LIGHT ->
                if (model.isOn && model.level != null) UiText.Raw("${LevelFillMath.percent(model.level.fraction)}%")
                else UiText.Res(R.string.button_state_off)
            DeviceFamily.BLINDS_PERCENT -> when {
                !model.isOn -> UiText.Res(R.string.button_state_closed)
                isOpenText(model.status) || model.level == null -> UiText.Res(R.string.button_state_open)
                else -> UiText.Raw("${LevelFillMath.percent(model.level.fraction)}%")
            }
            DeviceFamily.GROUP -> when {
                model.isMixed -> UiText.Res(R.string.group_mixed)
                model.isOn -> UiText.Res(R.string.button_state_on)
                else -> UiText.Res(R.string.button_state_off)
            }
            DeviceFamily.SCENE -> UiText.Res(R.string.tile_status_scene)
            else -> model.status
        }

        private fun isOpenText(status: UiText) = (status as? UiText.Raw)?.text.equals("open", ignoreCase = true)

        /** Usage if present, else the first part of the status; the rest of the status is the status line. */
        private fun sensor(model: DeviceUiModel): Pair<UiText?, UiText> {
            val status = model.status
            // a narrow tile has one status line: the extras from secondary are for the wide tile
            val wide = TileSpan.of(model) == 2
            val usage = model.secondary.firstOrNull { it is UiText.Labeled && (it.label as? UiText.Res)?.id == R.string.usage } as? UiText.Labeled
            if (status is UiText.Raw && ';' in status.text) {
                // safety net: the mapper turns a ';' record into a headline, but a raw one must never reach the tile
                val tokens = status.text.split(';').map { it.trim() }.filter { it.isNotEmpty() }
                val value = usage?.value ?: tokens.firstOrNull()?.let { UiText.Raw(it) }
                val rest = (if (usage != null) tokens else tokens.drop(1)).filter { t -> t.any { it.isLetter() } }
                return value to (if (wide) joined(rest) else EMPTY)
            }
            if (status is UiText.Raw) {
                val parts = status.text.split(", ").filter { it.isNotBlank() }
                if (parts.size > 1) {
                    if (usage != null) return usage.value to joined(parts)
                    return UiText.Raw(parts.first()) to joined(parts.drop(1))
                }
                // Data has one part at most: the other values (today, rain, dew point, ...) are in secondary
                val shown = parts.toMutableSet().also { set -> (usage?.value as? UiText.Raw)?.let { set += it.text } }
                val extras = if (!wide) emptyList() else model.secondary.filter { it !== usage && !isShown(it, shown) }.map(::plain)
                if (usage != null) {
                    // the headline is the usage itself: do not repeat it at the start of the status
                    val own = (usage.value as? UiText.Raw)?.text
                    return usage.value to joinedText(parts.filter { it != own }.map { UiText.Raw(it) } + extras)
                }
                return when {
                    parts.isEmpty() -> null to joinedText(extras)
                    else -> UiText.Raw(parts.first()) to joinedText(extras)
                }
            }
            if (status is UiText.Labeled) {
                val rest = if (!wide) emptyList() else model.secondary.filter { it !== usage }
                return (usage?.value ?: status.value) to (if (rest.isEmpty()) EMPTY else UiText.Join(rest.map(::plain), SEPARATOR))
            }
            return (usage?.value) to status
        }

        /** The setpoint is the value; an evohome zone shows its temperature instead and the setpoint as status. */
        private fun thermostat(model: DeviceUiModel): Pair<UiText?, UiText> {
            val status = model.status
            if (model.isEvohomeZone) {
                val temp = (status as? UiText.Labeled)?.value
                val sp = model.secondary.firstOrNull() as? UiText.Labeled
                if (temp != null) return temp to (sp?.let { plain(it) } ?: EMPTY)
                return null to status
            }
            val setpoint = model.controls.filterIsInstance<DeviceControl.Setpoint>().firstOrNull()
            val value = setpoint?.takeIf { !it.value.isNaN() }?.let { UiText.Raw(formatSetpoint(it.value, it.unit)) }
            return value to status
        }

        /** "Set point 21.5 C": a labeled value without the colon. */
        private fun plain(text: UiText): UiText =
            if (text is UiText.Labeled) UiText.Join(listOf(text.label, text.value), " ") else text

        /**
         * A secondary value whose text already is in the Data parts or the headline. Exact match by default; only the
         * Speed value and the Direction compass word may appear as a whole word inside a joined wind headline.
         */
        private fun isShown(text: UiText, shown: Set<String>): Boolean {
            var loose = false
            val value = when {
                text is UiText.Labeled -> {
                    loose = (text.label as? UiText.Res)?.id == R.string.speed
                    text.value
                }
                // a "Direction 202.5 SSW" line: its compass word is what a joined wind headline carries
                text is UiText.Join && (text.parts.firstOrNull() as? UiText.Res)?.id == R.string.direction -> {
                    loose = true
                    (text.parts.lastOrNull() as? UiText.Raw)?.text?.substringAfterLast(' ')?.takeIf { w -> w.any { it.isLetter() } }?.let { UiText.Raw(it) }
                }
                else -> text
            }
            return value is UiText.Raw && value.text.isNotBlank() &&
                shown.any { it == value.text || (loose && " $it ".contains(" ${value.text} ")) }
        }

        private fun joinedText(parts: List<UiText>): UiText = when (parts.size) {
            0 -> EMPTY
            1 -> parts.first()
            else -> UiText.Join(parts, SEPARATOR)
        }

        private fun joined(parts: List<String>): UiText = if (parts.isEmpty()) EMPTY else UiText.Raw(parts.joinToString(SEPARATOR))

        private fun formatSetpoint(value: Double, unit: String?): String {
            val number = if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
            return if (unit.isNullOrBlank()) number else "$number $unit"
        }
    }
}
