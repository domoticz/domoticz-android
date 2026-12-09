package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticz.ui.device.Badge
import nl.hnogames.domoticz.ui.device.CellState
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceHue
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.TapAction

/** Card layout. Only [ROW] is implemented; [TILE] is for the grid screens. */
enum class Density { ROW, TILE }

/** How the icon cell is coloured. */
enum class CellRole {
    /** Neutral surface, outline glyph. */
    OFF,

    /** Hue container, fill glyph in the on-container colour. */
    ON_HUE,

    /** Neutral surface, fill glyph in the primary colour (scenes). */
    STATELESS
}

/** Where the colour of the level fill comes from. */
sealed interface FillSource {
    data class Hue(val hue: DeviceHue) : FillSource

    /** A lamp with its own colour (ARGB). */
    data class Lamp(val argb: Int) : FillSource
}

enum class ClickLabel { NONE, ACTIVATE, DETAILS }

/** The state announced by TalkBack. */
sealed interface StateText {
    data class OnOff(val on: Boolean) : StateText
    data class Percent(val value: Int) : StateText
}

/** Which button of the On/Off group is checked. */
enum class OnOffSelection { ON, OFF, NEITHER }

/**
 * Every decision of a [DeviceCardView], computed from the model so it can be tested on the JVM; the view only applies it.
 */
data class DeviceCardState(
    val density: Density,
    val cellRole: CellRole,
    /** Whether the icon shows its fill (on) variant. */
    val iconFilled: Boolean,
    val showLock: Boolean,
    val showFavorite: Boolean,
    val showLowBattery: Boolean,
    /** Null when the device has no level; the fill view is then gone. */
    val fillSource: FillSource?,
    val fillFraction: Float,
    /** Every control of the model; a control type without a binder renders nothing. */
    val controls: List<DeviceControl>,
    val onOffSelection: OnOffSelection,
    val clickable: Boolean,
    val clickLabel: ClickLabel,
    /** False while dragging is on: the card then has no long-click listener so the drag keeps working. */
    val longPressEnabled: Boolean,
    val stateText: StateText?,
    val isProtected: Boolean,
    /** Last update in epoch millis; null hides the meta line. */
    val metaMillis: Long?
) {
    val hasFill: Boolean get() = fillSource != null
    val hasActivate: Boolean get() = DeviceControl.Activate in controls
    val hasOnOff: Boolean get() = DeviceControl.OnOff in controls

    companion object {
        fun from(model: DeviceUiModel, density: Density, dragEnabled: Boolean): DeviceCardState {
            val role = when (model.cellState) {
                CellState.ON -> CellRole.ON_HUE
                CellState.OFF -> CellRole.OFF
                CellState.STATELESS -> CellRole.STATELESS
            }
            val level = model.level
            val lamp = model.lampColor
            val mixed = isMixedGroup(model)
            return DeviceCardState(
                density = density,
                cellRole = role,
                iconFilled = role != CellRole.OFF,
                showLock = Badge.PROTECTED in model.badges,
                showFavorite = model.isFavorite,
                showLowBattery = Badge.LOW_BATTERY in model.badges,
                fillSource = when {
                    level == null -> null
                    lamp != null -> FillSource.Lamp(lamp)
                    else -> FillSource.Hue(model.category.hue)
                },
                fillFraction = if (level == null) 0f else LevelFillMath.clamp(displayFraction(model, level)),
                controls = model.controls,
                onOffSelection = onOffSelection(model),
                clickable = model.tap != TapAction.NONE,
                clickLabel = when (model.tap) {
                    TapAction.PRESS_ON -> ClickLabel.ACTIVATE
                    TapAction.OPEN_SHEET -> ClickLabel.DETAILS
                    else -> ClickLabel.NONE
                },
                longPressEnabled = !dragEnabled,
                stateText = when {
                    model.family == DeviceFamily.GROUP ->
                        if (mixed) null else StateText.OnOff(model.cellState == CellState.ON)
                    level != null -> StateText.Percent(LevelFillMath.percent(level.fraction))
                    else -> null
                },
                isProtected = model.isProtected,
                metaMillis = model.meta.lastUpdateMillis
            )
        }

        /**
         * What the fill shows: [DeviceUiModel.fillFraction], except that a dimmer or colour light that is on with a low
         * level shows the default level (see [LevelFillMath.displayRaw]).
         */
        fun displayFraction(model: DeviceUiModel, level: nl.hnogames.domoticz.ui.device.Level): Float =
            if (model.family == DeviceFamily.DIMMER || model.family == DeviceFamily.COLOR_LIGHT) {
                if (model.isOn && level.max > 0) LevelFillMath.displayRaw(true, level.raw, level.max).toFloat() / level.max else model.fillFraction
            } else model.fillFraction

        /** Which button of the On/Off group is checked: neither for a scene and for a Mixed group. */
        fun onOffSelection(model: DeviceUiModel): OnOffSelection = when {
            isMixedGroup(model) || model.cellState == CellState.STATELESS -> OnOffSelection.NEITHER
            model.cellState == CellState.ON -> OnOffSelection.ON
            else -> OnOffSelection.OFF
        }

        /** A group that is neither fully on nor fully off: Off in the cell, "Mixed" as status. */
        fun isMixedGroup(model: DeviceUiModel): Boolean =
            model.family == DeviceFamily.GROUP && model.isMixed && model.cellState != CellState.ON
    }
}
