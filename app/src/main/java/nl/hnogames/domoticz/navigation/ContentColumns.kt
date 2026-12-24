package nl.hnogames.domoticz.navigation

/** Pure: columns of the pages that do not measure their own width. */
object ContentColumns {
    /** The narrowest a column gets next to a pane. */
    private const val MIN_COLUMN_DP = 168

    /** The room a pane takes: its own width and the start side inset it pads. */
    fun paneWidthDp(paneWidthPx: Int, insetStartPx: Int, density: Float): Int =
        ((paneWidthPx + insetStartPx) / density).toInt()

    fun contentWidthDp(windowDp: Int, paneDp: Int): Int = (windowDp - paneDp).coerceAtLeast(0)

    /**
     * Columns of the camera and plan lists: by tablet and orientation, and next to a pane no more than fit in
     * [contentDp], though at least two.
     */
    @JvmStatic
    fun staggered(isTablet: Boolean, portrait: Boolean, contentDp: Int, hasPane: Boolean): Int {
        val columns = (if (isTablet) 3 else 2) + if (portrait) 0 else 1
        return if (hasPane) minOf(columns, maxOf(2, contentDp / MIN_COLUMN_DP)) else columns
    }
}
