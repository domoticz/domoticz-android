package nl.hnogames.domoticz.ui.device.card

/** Number of grid columns for a width. There is no upper limit: a wider screen just gets more columns. */
object GridSpec {
    private const val MARGIN_DP = 16
    private const val COLUMN_DP = 176

    /** Below this content width a single column is allowed; from it on there are at least two. */
    private const val TWO_COLUMNS_DP = 288

    /** floor(contentDp / 176), at least 1 below 288dp and at least 2 from 288dp (also for negative input). */
    fun spanCountForContent(contentWidthDp: Int): Int =
        Math.floorDiv(contentWidthDp, COLUMN_DP).coerceAtLeast(if (contentWidthDp < TWO_COLUMNS_DP) 1 else 2)

    /** Columns for a window width: the content is the window minus 16dp of margins. */
    fun spanCount(windowWidthDp: Int): Int = spanCountForContent(windowWidthDp - MARGIN_DP)
}
