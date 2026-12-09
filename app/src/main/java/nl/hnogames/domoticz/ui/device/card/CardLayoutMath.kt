package nl.hnogames.domoticz.ui.device.card

/** Pure measuring decisions of the card, all in the same unit (px in the view, dp in tests). */
object CardLayoutMath {
    /** The name column keeps at least this much, in dp. */
    const val MIN_NAME_DP = 120

    /**
     * Whether the controls fit next to the text. [availablePx] is the width inside the card padding; the icon cell
     * and its gap, the controls and the overflow button are taken off it, and what is left must still fit
     * [minNamePx] for the name. When false the controls go under the text.
     */
    fun controlsInline(availablePx: Int, cellPlusGapPx: Int, controlsPx: Int, overflowPx: Int, minNamePx: Int): Boolean =
        availablePx - cellPlusGapPx - controlsPx - overflowPx >= minNamePx
}
