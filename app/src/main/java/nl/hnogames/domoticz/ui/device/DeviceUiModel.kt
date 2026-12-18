package nl.hnogames.domoticz.ui.device

import nl.hnogames.domoticzapi.DomoticzIcons

/** Where an idx lives: the devices table or the scenes table (scenes and groups). */
enum class KeySource { DEVICE, SCENE }

/** Identity of a card. Scene idx and device idx overlap, so the source is part of the key. */
data class DeviceKey(val source: KeySource, val idx: Int)

/** State of the icon cell. [STATELESS] never shows an "on" fill (scenes). */
enum class CellState {
    ON, OFF, STATELESS;

    val isOn: Boolean get() = this == ON
}

/** Colour role of a card; [hue] is resolved against the theme by [DeviceColors]. */
enum class DeviceCategory(val hue: DeviceHue) {
    LIGHT(DeviceHue.LIGHT),
    HEAT(DeviceHue.HEAT),
    COOL(DeviceHue.COOL),
    WATER(DeviceHue.WATER),
    MEDIA(DeviceHue.NEUTRAL),
    ALERT(DeviceHue.ALERT),
    SWITCH(DeviceHue.NEUTRAL),
    NEUTRAL(DeviceHue.NEUTRAL)
}

enum class DeviceFamily {
    TOGGLE, PUSH, DIMMER, COLOR_LIGHT, BLINDS, BLINDS_PERCENT, SELECTOR, THERMOSTAT, THERMOSTAT_MODE,
    EVOHOME_CONTROLLER, SECURITY, BINARY_SENSOR, SENSOR, TEXT, SCENE, GROUP, UNKNOWN
}

/** What a tap on the card body does. */
enum class TapAction { NONE, TOGGLE, PRESS_ON, PRESS_OFF, OPEN_SHEET }

enum class Badge { PROTECTED, UNREACHABLE, LOW_BATTERY }

/**
 * Dimmer-like level. [raw] is on the device's own scale (0..[max]); [fraction] is 0..1 and is never inverted,
 * so a % blind at 100 is a fraction of 1.
 */
data class Level(val raw: Int, val max: Int, val fraction: Float)

/** Which sparkline to load: the device [idx] and the graph sensor string of its history call. */
data class SparkKey(val idx: Int, val sensor: String)

data class Meta(
    /** Last update as epoch millis; null when absent or unparseable. */
    val lastUpdateMillis: Long?,
    /** Battery percentage; null when the device has none (Domoticz reports 255). */
    val battery: Int?,
    /** Signal level; null when the device has none (Domoticz reports 12 or "-"). */
    val signal: Int?,
    val hardwareName: String
)

sealed interface DeviceControl {
    data class Switch(val checked: Boolean) : DeviceControl

    /** The push button; [on] is true for Push On, false for Push Off. */
    data class Push(val on: Boolean) : DeviceControl

    /** The scene button. */
    data object Activate : DeviceControl

    /** Group On and Off buttons. */
    data object OnOff : DeviceControl

    data class Blinds(val hasStop: Boolean) : DeviceControl

    /**
     * The lamp colour ([color] null for white or a colour temperature), what the lamp takes ([mode]) and the white of a
     * white or colour temperature lamp on the 0..100 kelvin scale ([kelvin], 0 cool; null when it has a colour or is unknown).
     */
    data class ColorSwatch(
        val color: Int?,
        val mode: nl.hnogames.domoticz.ui.device.color.ColorLightMode = nl.hnogames.domoticz.ui.device.color.ColorLightMode.RGB,
        val kelvin: Int? = null
    ) : DeviceControl {
        /** What the lamp shows now: its colour, else its white; null when unknown. */
        val current: nl.hnogames.domoticz.ui.device.color.ColorValue?
            get() = nl.hnogames.domoticz.ui.device.color.ColorValue.of(color, kelvin)
    }

    /** [Option.level] is the real Domoticz level (index in the full list times 10), also when Off is hidden. */
    data class Selector(val options: List<Option>, val selectedIndex: Int?, val style: Style) : DeviceControl {
        data class Option(val label: String, val level: Int)

        enum class Style { SEGMENTED, DROPDOWN }
    }

    /** [min], [max] and [unit] are null when the device did not report them. */
    data class Setpoint(val value: Double, val step: Double, val min: Double?, val max: Double?, val unit: String?) : DeviceControl

    data class ModeSelector(val modes: List<String>, val selectedIndex: Int?) : DeviceControl

    /** [raw] is the evohome status string ("Auto", "AutoWithEco", ...). */
    data class EvohomeMode(val raw: String) : DeviceControl

    data class SecurityArm(val armed: Boolean) : DeviceControl
}

/**
 * Everything a device card shows, with no reference to DevicesInfo so it can be compared for DiffUtil.
 * Built by [DeviceUiMapper].
 */
data class DeviceUiModel(
    val key: DeviceKey,
    val name: String,
    val status: UiText,
    val secondary: List<UiText>,
    val icon: DomoticzIcons.DeviceIcon,
    val cellState: CellState,
    val category: DeviceCategory,
    /** Colour of a colour lamp as ARGB; null for other devices or white and temperature modes. */
    val lampColor: Int?,
    val family: DeviceFamily,
    /** Only for [DeviceFamily.DIMMER], [DeviceFamily.COLOR_LIGHT] and [DeviceFamily.BLINDS_PERCENT]. */
    val level: Level?,
    val tap: TapAction,
    val controls: List<DeviceControl>,
    val spark: SparkKey?,
    val badges: Set<Badge>,
    val isFavorite: Boolean,
    val isProtected: Boolean,
    val meta: Meta,
    val hasTimers: Boolean,
    val hasNotifications: Boolean,
    /** Idx of the camera linked to the device; set only on a page that shows cameras (see MapperConfig.showCameras). It gives the card its snapshot area and the Camera menu item. */
    val cameraIdx: Int?,
    /** Raw evohome zone state ("Auto", "PermanentOverride", ...) for evohome heating zones. */
    val evohomeZoneState: String?,
    /** An evohome heating zone: its setpoint goes through the evohome dialog (a plain thermostat uses the thermostat one). */
    val isEvohomeZone: Boolean = false,
    /** A group that is neither fully on nor fully off (status "Mixed"); false for everything else. */
    val isMixed: Boolean = false,
    /** The user-defined ranges of a sensor, meter or thermostat (the Color field) and its value; null when it has none. */
    val rangeBar: nl.hnogames.domoticz.ui.device.range.RangeBar? = null,
    /** How the ranges of this device are edited (sensor or thermostat, no lamp); null when they cannot be. */
    val rangeFormat: nl.hnogames.domoticz.ui.device.range.RangeFormat? = null
) {
    val isOn: Boolean get() = cellState.isOn

    /** The same model with another favourite flag; used for an optimistic update. */
    fun withFavorite(fav: Boolean): DeviceUiModel = if (fav == isFavorite) this else copy(isFavorite = fav)

    /**
     * Part of the card to fill. Dimmers and colour lights fill with their level only when on; a % blind always fills
     * with its level, whatever its state, because "Closed" is also on (a closed blind at 100 is full). Families
     * without a level never fill.
     */
    val fillFraction: Float get() = when (family) {
        DeviceFamily.BLINDS_PERCENT -> level?.fraction ?: 0f
        // dimmers and colour lights (and every other family with a level) fill only when on
        else -> if (isOn) level?.fraction ?: 0f else 0f
    }

    /** Whether tapping a control must first ask for the device password. True for every protected device, scenes included. */
    val requiresPassword: Boolean get() = isProtected
}
