package nl.hnogames.domoticz.ui.device.card

/**
 * Final span of every item of a grid, without reordering, so that no row has a gap. When the next item does not fit
 * in the rest of the row, the last item of that row is widened by the leftover and a new row starts; the last row is
 * filled the same way.
 *
 * The ad is a normal tile of span 1. The adapter only has the ad item in its list while an ad is shown (a hidden ad
 * would take a cell and leave a hole, or a full row and stretch its neighbour), so there is nothing special for a
 * hidden one. An [adIndex] outside the list means there is no ad.
 */
object TilePacking {
    /** [spans] has one entry per item, the ad's included (ignored: the ad always takes one cell). */
    fun pack(spans: IntArray, spanCount: Int, adIndex: Int): IntArray {
        require(spanCount > 0) { "spanCount must be positive: $spanCount" }
        val out = IntArray(spans.size)
        var left = spanCount
        var last = -1 // last item of the current row, the one that takes a leftover
        for (i in spans.indices) {
            val s = if (i == adIndex) 1 else spans[i].coerceIn(1, spanCount)
            if (s > left) {
                if (last >= 0) out[last] += left
                left = spanCount
            }
            out[i] = s
            last = i
            left -= s
            if (left == 0) {
                left = spanCount
                last = -1
            }
        }
        if (last >= 0) out[last] += left
        return out
    }
}
