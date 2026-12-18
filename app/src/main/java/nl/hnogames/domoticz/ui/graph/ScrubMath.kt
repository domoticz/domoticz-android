package nl.hnogames.domoticz.ui.graph

/** The pure math of moving a scrub by key and of the virtual time segments of the screen reader. No Android types. */
object ScrubMath {
    /** What a touch that moved [classify] says: still within the slop, a horizontal drag (scrub), or a vertical one. */
    enum class Slop { PENDING, SCRUB, VERTICAL }

    /** Decides a touch that moved ([dx], [dy]) from its down point: PENDING within [slop], else SCRUB when it is at least as horizontal as vertical. */
    @JvmStatic
    fun classify(dx: Float, dy: Float, slop: Float): Slop = when {
        dx * dx + dy * dy <= slop * slop -> Slop.PENDING
        Math.abs(dx) >= Math.abs(dy) -> Slop.SCRUB
        else -> Slop.VERTICAL
    }

    /** The number of virtual time segments a chart offers to a screen reader. */
    const val SEGMENTS = 12

    /**
     * The index of the point of [t] (ascending) one step from the point at time [current] in direction [dir] (positive is later),
     * only inside [from]..[to]; -1 when there is none (the scrub is at the end of the window). A [current] that is not a
     * point steps to the next point on that side. A point whose value in [v] is not finite (a gap) is skipped.
     */
    @JvmStatic
    fun step(t: LongArray, v: DoubleArray, current: Long, dir: Int, from: Long, to: Long): Int {
        if (dir > 0) {
            var i = ChartHit.upperBound(t, current)
            while (i < t.size && t[i] <= to) {
                if (v[i].isFinite()) return i
                i++
            }
            return -1
        }
        var i = ChartHit.lowerBound(t, current) - 1
        while (i >= 0 && t[i] >= from) {
            if (v[i].isFinite()) return i
            i--
        }
        return -1
    }

    /** The top of the scrub card: [pad] below [plotTop], kept inside the view ([viewH] high) for a card [cardH] high; 0 when the card is taller than the view. */
    @JvmStatic
    fun cardTop(plotTop: Float, pad: Float, cardH: Float, viewH: Float): Float =
        (plotTop + pad).coerceIn(0f, (viewH - cardH).coerceAtLeast(0f))

    /**
     * The edges of [count] equal time segments of [from]..[to]: [count] + 1 ascending times, the first [from] and the last [to].
     * Fewer segments when the window has fewer milliseconds than that; at least one.
     */
    @JvmStatic
    fun segmentBounds(from: Long, to: Long, count: Int): LongArray {
        val span = (to - from).coerceAtLeast(0L)
        val n = minOf(count.toLong(), span).coerceAtLeast(1L).toInt()
        return LongArray(n + 1) { if (it == n) to else from + Math.round(span.toDouble() * it / n) }
    }
}
