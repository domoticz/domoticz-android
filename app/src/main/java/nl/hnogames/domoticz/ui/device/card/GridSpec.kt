package nl.hnogames.domoticz.ui.device.card

/** Number of grid columns for a window width. */
object GridSpec {
    private const val MARGIN_DP = 16
    private const val COLUMN_DP = 176
    const val MIN_SPAN = 2
    const val MAX_SPAN = 6

    fun spanCount(windowWidthDp: Int): Int =
        Math.floorDiv(windowWidthDp - MARGIN_DP, COLUMN_DP).coerceIn(MIN_SPAN, MAX_SPAN)
}
