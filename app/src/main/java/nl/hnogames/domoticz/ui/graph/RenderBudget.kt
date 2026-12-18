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

    /**
     * The factor for the text sizes of a chart bitmap that is [bitmapPx] wide and shown [viewPx] wide (the bitmap is stretched or
     * shrunk to the view, aspect kept): text drawn at this factor of its sp size is as large on screen as the sp text of a
     * TextView. 1 for a bitmap drawn at the view's size, below 1 for a smaller retry that the view scales up. Not positive or
     * not finite input gives 1.
     */
    @JvmStatic
    fun textScale(bitmapPx: Int, viewPx: Float): Float {
        if (bitmapPx <= 0 || !(viewPx > 0f) || !viewPx.isFinite()) return 1f
        return bitmapPx / viewPx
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
