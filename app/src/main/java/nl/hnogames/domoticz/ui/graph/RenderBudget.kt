package nl.hnogames.domoticz.ui.graph

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The bitmap size for a chart drawn into a remote surface (an app widget): the size in dp at the screen density, kept within
 * [ChartRenderer.MAX_RENDER_SIDE] (a larger bitmap would be scaled by the renderer, and the picture would no longer be [width] by
 * [height]), within the longer side of the screen, and within [MAX_BYTES] of ARGB_8888 (the launcher refuses an oversized
 * bitmap in the RemoteViews transaction). The aspect ratio is kept when a limit applies. No Android types.
 */
object RenderBudget {
    const val MAX_BYTES = 1_048_576
    private const val BYTES_PER_PIXEL = 4

    class Size(val width: Int, val height: Int)

    /** The chart ImageView of res/layout/widget_graph.xml in dp, as estimated by [chartView]. */
    class View(val widthDp: Float, val heightDp: Float)

    /** Padding of the layout's container (8dp on each side) and the margin above the chart. */
    private const val PAD_DP = 8f
    private const val CHART_MARGIN_TOP_DP = 4f
    private const val TITLE_SP = 16f
    private const val FOOTER_SP = 11f

    /** The height of a line of text is about this much times its size. */
    private const val LINE_FACTOR = 1.17f

    /**
     * The size of the chart ImageView of a [widgetWidthDp] by [widgetHeightDp] widget. The layout is a column with 8dp padding: the
     * 16sp title line, the chart (weight 1, 4dp margin above), and, only when [footerVisible], the 11sp footer line. The text lines
     * grow with [fontScale]. Null when nothing is left for the chart or the input is not finite.
     */
    @JvmStatic
    fun chartView(widgetWidthDp: Float, widgetHeightDp: Float, fontScale: Float, footerVisible: Boolean): View? {
        if (!widgetWidthDp.isFinite() || !widgetHeightDp.isFinite() || !fontScale.isFinite()) return null
        val font = if (fontScale > 0f) fontScale else 1f
        val title = TITLE_SP * font * LINE_FACTOR
        val footer = if (footerVisible) FOOTER_SP * font * LINE_FACTOR else 0f
        val w = widgetWidthDp - 2 * PAD_DP
        val h = widgetHeightDp - 2 * PAD_DP - title - CHART_MARGIN_TOP_DP - footer
        if (!(w > 0f) || !(h > 0f)) return null
        return View(w, h)
    }

    /**
     * The factor for the text sizes of a chart bitmap that is [bitmapW] by [bitmapH] px and shown in a [viewW] by [viewH] px view
     * (fitCenter: the bitmap is stretched or shrunk by min(viewW/bitmapW, viewH/bitmapH), aspect kept). Text drawn at this factor
     * of its sp size is as large on screen as the sp text of a TextView. 1 for a bitmap drawn at the view's size, below 1 for a
     * smaller retry that the view scales up. Not positive or not finite input gives 1.
     */
    @JvmStatic
    fun textScale(bitmapW: Int, bitmapH: Int, viewW: Float, viewH: Float): Float {
        if (bitmapW <= 0 || bitmapH <= 0 || !(viewW > 0f) || !(viewH > 0f) || !viewW.isFinite() || !viewH.isFinite()) return 1f
        return 1f / min(viewW / bitmapW, viewH / bitmapH)
    }

    /**
     * The size of a [widthDp] by [heightDp] widget at [density]; null for a size that is not positive or not finite. [screenWidthPx] and
     * [screenHeightPx] bound each side by the longer screen side (0 for unknown). [scale] below 1 is a retry after the first
     * size was refused: the result is that much smaller again, still within every limit.
     */
    @JvmStatic
    @JvmOverloads
    fun size(widthDp: Float, heightDp: Float, density: Float, screenWidthPx: Int = 0, screenHeightPx: Int = 0, scale: Float = 1f): Size? {
        if (!(widthDp > 0f) || !(heightDp > 0f) || !(density > 0f) || !(scale > 0f)) return null
        if (!widthDp.isFinite() || !heightDp.isFinite() || !density.isFinite() || !scale.isFinite()) return null
        val factor = min(scale, 1f).toDouble()
        var w = widthDp.toDouble() * density * factor
        var h = heightDp.toDouble() * density * factor
        var cap = ChartRenderer.MAX_RENDER_SIDE.toDouble()
        val screen = max(screenWidthPx, screenHeightPx)
        if (screen > 0) cap = min(cap, screen.toDouble())
        val longer = max(w, h)
        if (longer > cap) {
            w *= cap / longer
            h *= cap / longer
        }
        val bytes = w * h * BYTES_PER_PIXEL
        if (bytes > MAX_BYTES) {
            val k = sqrt(MAX_BYTES / bytes)
            w *= k
            h *= k
        }
        // floor, not round: rounding up could cross a limit by a pixel
        var wi = max(1, floor(w + 1e-6).toInt())
        var hi = max(1, floor(h + 1e-6).toInt())
        while (wi.toLong() * hi * BYTES_PER_PIXEL > MAX_BYTES) {
            if (wi >= hi) wi-- else hi--
        }
        return Size(max(1, wi), max(1, hi))
    }
}
