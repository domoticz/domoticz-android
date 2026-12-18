package nl.hnogames.domoticz.widgets

/** A widget size in dp. */
data class WidgetDp(val width: Float, val height: Float)

/** Which size of the launcher's report a graph widget draws for. Pure. */
object GraphWidgetSizes {
    /** The size of a widget the launcher gave no size for: the target of 4 by 2 cells. */
    val DEFAULT = WidgetDp(250f, 110f)

    /**
     * From Android 12 the launcher reports every size the widget can have ([sizes], OPTION_APPWIDGET_SIZES): the one with the
     * largest area is drawn (the other orientation shows the same picture letterboxed rather than stretched). Before that, or
     * without sizes, the widget is [minWidth] by [maxHeight] in portrait and [maxWidth] by [minHeight] in landscape
     * (OPTION_APPWIDGET_MIN/MAX_WIDTH/HEIGHT). Unusable values give [DEFAULT].
     */
    @JvmStatic
    fun pick(
        sizes: List<WidgetDp>?, minWidth: Int, maxWidth: Int, minHeight: Int, maxHeight: Int, landscape: Boolean
    ): WidgetDp {
        val usable = sizes.orEmpty().filter { it.width > 0f && it.height > 0f && it.width.isFinite() && it.height.isFinite() }
        if (usable.isNotEmpty()) return usable.maxBy { it.width * it.height }
        val w = if (landscape) maxWidth else minWidth
        val h = if (landscape) minHeight else maxHeight
        return if (w > 0 && h > 0) WidgetDp(w.toFloat(), h.toFloat()) else DEFAULT
    }
}
