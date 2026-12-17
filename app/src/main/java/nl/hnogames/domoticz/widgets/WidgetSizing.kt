package nl.hnogames.domoticz.widgets

/**
 * Picks the widget layout for the size the launcher reports (dp). Pure, so the thresholds can be unit tested;
 * DomoticzWidget maps a [Layout] to its R.layout id.
 */
object WidgetSizing {
    enum class Layout {
        /** 1x1: icon, name and status centered, no toggle button. */
        TINY,

        /** 2x1 horizontal. */
        COMPACT,

        /** 2x2, nearly square and small. */
        MEDIUM,

        /** Clearly horizontal. */
        STANDARD,

        /** Vertical (1x2 and taller), or square and large. */
        DETAILED
    }

    /** Height over width; 1 when the height is unknown. */
    @JvmStatic
    fun aspectRatio(minWidth: Int, minHeight: Int): Float =
        if (minHeight > 0) minHeight.toFloat() / minWidth.toFloat() else 1.0f

    @JvmStatic
    fun layoutFor(minWidth: Int, minHeight: Int): Layout {
        val aspectRatio = aspectRatio(minWidth, minHeight)
        return when {
            minWidth < 110 && minHeight < 110 -> Layout.TINY
            (minWidth < 150 && minHeight < 220) || (minHeight < 150 && minWidth < 220) ->
                if (aspectRatio > 1.2f) Layout.DETAILED else Layout.COMPACT
            minWidth < 250 && minHeight < 250 && aspectRatio >= 0.8f && aspectRatio <= 1.2f -> Layout.MEDIUM
            aspectRatio > 1.2f -> Layout.DETAILED
            aspectRatio < 0.8f -> Layout.STANDARD
            else -> Layout.DETAILED
        }
    }
}
