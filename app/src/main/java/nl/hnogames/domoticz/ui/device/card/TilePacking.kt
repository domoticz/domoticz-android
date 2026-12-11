package nl.hnogames.domoticz.ui.device.card

/**
 * Final span of every item of a grid, without reordering. When the next item does not fit in the rest of the
 * row, the previous non-ad item of that row is widened by the leftover and a new row starts. The ad always gets
 * the whole row and closes the row before it, shown or hidden (a hidden ad has no height, so it leaves no hole).
 * The last row is not widened.
 */
object TilePacking {
    /** [spans] has one entry per item, the ad's included (ignored). [adShown] does not change the result. */
    @Suppress("UNUSED_PARAMETER")
    fun pack(spans: IntArray, spanCount: Int, adIndex: Int, adShown: Boolean, sortMode: Boolean): IntArray {
        val out = IntArray(spans.size)
        if (sortMode) {
            for (i in spans.indices) out[i] = if (i == adIndex) spanCount else 1
            return out
        }
        var left = spanCount
        var last = -1 // previous non-ad item of the current row
        for (i in spans.indices) {
            if (i == adIndex) {
                if (last >= 0) out[last] += left
                out[i] = spanCount
                left = spanCount
                last = -1
                continue
            }
            val s = spans[i].coerceIn(1, spanCount)
            if (s > left) {
                if (last >= 0) out[last] += left
                left = spanCount
                last = -1
            }
            out[i] = s
            last = i
            left -= s
            if (left == 0) {
                left = spanCount
                last = -1
            }
        }
        return out
    }
}
