package nl.hnogames.domoticz.ui.graph

/** The plot rectangle, in view pixels. */
data class PlotRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

/** A value axis gutter: on the physical left ([physicalLeft]) its labels are right aligned at [anchorX], on the right they are left aligned there. */
data class AxisSlot(val physicalLeft: Boolean, val anchorX: Float, val gutterWidth: Float)

/**
 * Where everything goes in a chart of [width] x [height]: the [plot], the gutters of the [primary] (left, [AxisSide.LEFT]) and
 * [secondary] (right) value axes (null for an axis that is not there: no gutter is kept for it) and the time axis under the
 * plot ([timeTop] to [timeBottom]). In a right-to-left layout the value gutters swap sides; the time axis stays left to right.
 * [hasPlot] is false when the view is too small for a plot. No Android types.
 */
data class ChartLayout(
    val width: Float,
    val height: Float,
    val plot: PlotRect,
    val primary: AxisSlot?,
    val secondary: AxisSlot?,
    val timeTop: Float,
    val timeBottom: Float,
    val hasPlot: Boolean
) {
    companion object {
        /** The smallest plot side worth drawing. */
        const val MIN_PLOT = 8f

        /**
         * The layout for a view of [width] x [height] with the view padding [padLeft], [padTop], [padRight] and [padBottom].
         * [primaryLabelW] and [secondaryLabelW] are the widest value label of each axis (null: no such axis), [valueLabelH] the
         * height of a value label (half of it is kept above the plot, so the top label fits) and [timeLabelH] that of a time
         * label; [unitLabelH] is the height of the unit caption above the plot (0 when no axis has a unit; the gutters count numbers only); [gap] separates labels from the plot and the plot from the time labels.
         */
        @JvmStatic
        fun compute(
            width: Float, height: Float,
            padLeft: Float, padTop: Float, padRight: Float, padBottom: Float,
            gap: Float,
            primaryLabelW: Float?, secondaryLabelW: Float?,
            valueLabelH: Float, timeLabelH: Float,
            rtl: Boolean,
            unitLabelH: Float = 0f
        ): ChartLayout {
            val primaryW = primaryLabelW?.let { it + gap } ?: 0f
            val secondaryW = secondaryLabelW?.let { it + gap } ?: 0f
            // the start gutter is the physical left one, except in rtl
            val leftW = if (rtl) secondaryW else primaryW
            val rightW = if (rtl) primaryW else secondaryW
            val hasLeft = if (rtl) secondaryLabelW != null else primaryLabelW != null
            val left = padLeft + leftW + if (hasLeft) 0f else gap
            val hasRight = if (rtl) primaryLabelW != null else secondaryLabelW != null
            val right = width - padRight - rightW - if (hasRight) 0f else gap
            val top = padTop + maxOf(valueLabelH / 2f, if (unitLabelH > 0f) unitLabelH + gap else 0f)
            val bottom = height - padBottom - timeLabelH - gap
            val ok = right - left >= MIN_PLOT && bottom - top >= MIN_PLOT
            val plot = if (ok) PlotRect(left, top, right, bottom) else PlotRect(left, top, left, top)
            val prim = primaryLabelW?.let {
                if (rtl) AxisSlot(false, plot.right + gap, primaryW) else AxisSlot(true, plot.left - gap, primaryW)
            }
            val sec = secondaryLabelW?.let {
                if (rtl) AxisSlot(true, plot.left - gap, secondaryW) else AxisSlot(false, plot.right + gap, secondaryW)
            }
            return ChartLayout(width, height, plot, prim, sec, bottom + gap, bottom + gap + timeLabelH, ok)
        }
    }
}
