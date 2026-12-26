package nl.hnogames.domoticz.ui.sheet

/** How far a sheet opens. */
object SheetOpening {
    /** A window lower than this has no room for half a sheet. */
    const val LOW_WINDOW_DP = 480

    fun expanded(halfInPortrait: Boolean, widthDp: Int, heightDp: Int): Boolean =
        !halfInPortrait || widthDp > heightDp || heightDp < LOW_WINDOW_DP
}
