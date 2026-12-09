package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticz.ui.device.DeviceControl

/** Pure measuring decisions of the card, all in the same unit (px in the view, dp in tests). */
object CardLayoutMath {
    /** The name column keeps at least this much, in dp. */
    const val MIN_NAME_DP = 120

    /** A card narrower than this (dp) is a phone: wide controls then always go under the text. */
    const val PHONE_MAX_WIDTH_DP = 600

    /** Where the controls of a card go. */
    enum class Placement {
        /** Nothing is rendered: the text column runs to the overflow button. */
        NONE,

        /** Next to the text when [controlsInline] says they fit, else below it. */
        MEASURED,

        /** Below the text on a phone (a card narrower than [PHONE_MAX_WIDTH_DP]), [MEASURED] on a wider card. */
        BELOW_ON_PHONES
    }

    /**
     * The placement of [controls], which must be the controls that are rendered. Small controls (switch, push, colour
     * swatch, arm, evohome mode, activate, on/off and the dropdown selector) are measured; the blinds buttons and the
     * segmented selector are wide, so they go below on a phone. The thermostat controls are not rendered yet.
     */
    fun placement(controls: List<DeviceControl>): Placement {
        var result = Placement.NONE
        for (c in controls) {
            val p = when (c) {
                is DeviceControl.Blinds -> Placement.BELOW_ON_PHONES
                is DeviceControl.Selector ->
                    if (c.style == DeviceControl.Selector.Style.SEGMENTED) Placement.BELOW_ON_PHONES else Placement.MEASURED
                is DeviceControl.Switch, is DeviceControl.Push, is DeviceControl.ColorSwatch, is DeviceControl.SecurityArm,
                is DeviceControl.EvohomeMode, DeviceControl.Activate, DeviceControl.OnOff -> Placement.MEASURED
                is DeviceControl.Setpoint, is DeviceControl.ModeSelector -> Placement.NONE
            }
            if (p == Placement.BELOW_ON_PHONES) return p
            if (p == Placement.MEASURED) result = p
        }
        return result
    }

    /** Whether [placement] puts the controls next to the text; [cardWidthPx] is the whole card, in the unit of the rest. */
    fun wantsInline(
        placement: Placement,
        cardWidthPx: Int,
        phoneMaxWidthPx: Int,
        availablePx: Int,
        cellPlusGapPx: Int,
        controlsPx: Int,
        overflowPx: Int,
        minNamePx: Int
    ): Boolean = when (placement) {
        Placement.NONE -> false
        Placement.BELOW_ON_PHONES ->
            cardWidthPx >= phoneMaxWidthPx && controlsInline(availablePx, cellPlusGapPx, controlsPx, overflowPx, minNamePx)
        Placement.MEASURED -> controlsInline(availablePx, cellPlusGapPx, controlsPx, overflowPx, minNamePx)
    }

    /**
     * Whether the controls fit next to the text. [availablePx] is the width inside the card padding; the icon cell
     * and its gap, the controls and the overflow button are taken off it, and what is left must still fit
     * [minNamePx] for the name. When false the controls go under the text.
     */
    fun controlsInline(availablePx: Int, cellPlusGapPx: Int, controlsPx: Int, overflowPx: Int, minNamePx: Int): Boolean =
        availablePx - cellPlusGapPx - controlsPx - overflowPx >= minNamePx
}
