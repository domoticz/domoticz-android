package nl.hnogames.domoticz.ui.device.range

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The outline a range bar follows on a tile: the centre line of a [stroke] wide line that runs along the top edge of a
 * [width] x [height] card with corner radius [cornerRadius], round the two top corners and [side] further down each side.
 * All values are pixels, y points down. Pure (no android types) so it is tested on the JVM.
 */
data class EdgeGeometry(
    val width: Float,
    val height: Float,
    val cornerRadius: Float,
    val stroke: Float,
    val side: Float
)

object RangeEdgeMath {
    /** The centre line is inset by half the stroke so the stroke stays inside the card. */
    fun inset(g: EdgeGeometry): Float = g.stroke / 2f

    /** Radius of the centre line's corner arcs: the card radius less the inset, never negative, never more than fits. */
    fun centerRadius(g: EdgeGeometry): Float {
        val i = inset(g)
        val fit = max(0f, min(g.width, g.height) / 2f - i)
        return min(max(0f, g.cornerRadius - i), fit)
    }

    /** The y at which the line ends on each side: below the arc by [EdgeGeometry.side], never below the card. */
    fun sideEndY(g: EdgeGeometry): Float {
        val i = inset(g)
        return min(i + centerRadius(g) + g.side, max(i, g.height - i))
    }

    /** The y of the centre line at [x]: the arc in the corners, the straight line (y = inset) between, the arc end on the sides. */
    fun centerY(g: EdgeGeometry, x: Float): Float {
        val i = inset(g)
        val r = centerRadius(g)
        if (r <= 0f) return i
        val left = i + r
        val right = g.width - i - r
        val cx = when {
            x < left -> left
            x > right -> right
            else -> return i
        }
        val dx = min(abs(x - cx), r)
        return i + r - sqrt(r * r - dx * dx)
    }

    /**
     * The direction pointing from the line into the card (away from the outline), in radians with y down, as atan2(dy, dx):
     * PI/2 (straight down) on the straight part; in the left corner it tilts along the radius towards the arc centre
     * (PI/4 at its 45 degree point), in the right corner to 3*PI/4.
     */
    fun inwardNormal(g: EdgeGeometry, x: Float): Float {
        val i = inset(g)
        val r = centerRadius(g)
        if (r <= 0f) return (PI / 2).toFloat()
        val left = i + r
        val right = g.width - i - r
        val cx = when {
            x < left -> left
            x > right -> right
            else -> return (PI / 2).toFloat()
        }
        val dx = cx - x
        val dy = i + r - centerY(g, x)
        // the vector from the point to the arc centre is (dx, dy)
        return atan2(dy, dx)
    }

    /** The x of a fraction (0..1) of the axis. */
    fun xFor(fraction: Double, width: Float): Float = (fraction * width).toFloat()

    private fun abs(v: Float): Float = if (v < 0f) -v else v
}
