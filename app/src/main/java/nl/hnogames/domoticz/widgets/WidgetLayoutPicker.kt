package nl.hnogames.domoticz.widgets

/** The five widget layouts, from the smallest to the largest. */
enum class WidgetLayout { TINY, COMPACT, MEDIUM, STANDARD, DETAILED }

/**
 * Picks the layout of a widget from the space its launcher reports (OPTION_APPWIDGET_MIN_WIDTH and MIN_HEIGHT, in dp).
 * The rules are the ones of the original widget; the aspect ratio is height / width.
 *
 * Options that carry no size at all (0 x 0, as before the launcher has measured the widget) give [WidgetLayout.MEDIUM],
 * the layout of the default 2x2 cell, instead of the tiny one the plain rules would pick.
 */
object WidgetLayoutPicker {
    @JvmStatic
    fun pick(minWidthDp: Int, minHeightDp: Int): WidgetLayout {
        if (minWidthDp <= 0 && minHeightDp <= 0) return WidgetLayout.MEDIUM
        val w = minWidthDp
        val h = minHeightDp
        val aspect = if (h > 0) h.toFloat() / w.toFloat() else 1f
        return when {
            w < 110 && h < 110 -> WidgetLayout.TINY
            (w < 150 && h < 220) || (h < 150 && w < 220) ->
                if (aspect > 1.2f) WidgetLayout.DETAILED else WidgetLayout.COMPACT
            w < 250 && h < 250 && aspect >= 0.8f && aspect <= 1.2f -> WidgetLayout.MEDIUM
            aspect > 1.2f -> WidgetLayout.DETAILED
            aspect < 0.8f -> WidgetLayout.STANDARD
            else -> WidgetLayout.DETAILED
        }
    }
}
