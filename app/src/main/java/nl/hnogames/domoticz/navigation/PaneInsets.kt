package nl.hnogames.domoticz.navigation

/** Pure: who pads the left and right system bar and cutout insets when a pane stands next to the content. */
data class PaneInsets(val paneLeft: Int, val paneRight: Int, val contentLeft: Int, val contentRight: Int) {
    companion object {
        /** The pane is at the start side, so it takes that inset and the content the other one. */
        fun split(left: Int, right: Int, rtl: Boolean, hasPane: Boolean): PaneInsets = when {
            !hasPane -> PaneInsets(0, 0, left, right)
            rtl -> PaneInsets(0, right, left, 0)
            else -> PaneInsets(left, 0, 0, right)
        }
    }
}
