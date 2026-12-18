package nl.hnogames.domoticz.ui.graph

/**
 * The time window of a zoomed chart, inside the data [dataStart]..[dataEnd]. Immutable: every change returns a new
 * window. The span is never below [minSpan] (or the data span, when that is shorter) and never above the data span; the
 * window never leaves the data. Times are epoch millis. No Android types.
 */
class Viewport(
    val dataStart: Long,
    val dataEnd: Long,
    val minSpan: Long = DEFAULT_MIN_SPAN,
    start: Long = dataStart,
    end: Long = dataEnd
) {
    val dataSpan: Long get() = dataEnd - dataStart

    private val floorSpan: Long = minOf(minSpan.coerceAtLeast(1L), dataSpan.coerceAtLeast(1L))

    val start: Long
    val end: Long

    init {
        val span = (end - start).coerceIn(floorSpan, dataSpan.coerceAtLeast(floorSpan))
        var s = start
        if (s + span > dataEnd) s = dataEnd - span
        if (s < dataStart) s = dataStart
        this.start = s
        this.end = s + span
    }

    val span: Long get() = end - start

    /** True when the window is smaller than the data. */
    val isZoomed: Boolean get() = start > dataStart || end < dataEnd

    /**
     * A pinch by [scale] (above 1 zooms in) around the time [focusT]: the focus keeps its place in the window, so the point under
     * the fingers stays under them. The span is clamped to the minimum and the data span; against a data edge the
     * window slides back inside, so the focus moves only then.
     */
    fun pinch(focusT: Long, scale: Double): Viewport {
        if (!(scale > 0.0) || scale.isInfinite() || span <= 0L) return this
        val newSpan = Math.round(span / scale).coerceIn(floorSpan, dataSpan.coerceAtLeast(floorSpan))
        val fraction = (focusT - start).toDouble() / span
        val newStart = focusT - Math.round(fraction * newSpan)
        return Viewport(dataStart, dataEnd, minSpan, newStart, newStart + newSpan)
    }

    /** The window moved by [dtMs] (positive is later), stopped at the data edges, the span kept. */
    fun panBy(dtMs: Long): Viewport = Viewport(dataStart, dataEnd, minSpan, start + dtMs, end + dtMs)

    /** The window moved by [dx] pixels of a plot [widthPx] wide (a drag to the right shows earlier times, so positive [dx] moves back in time). */
    fun panByPixels(dx: Double, widthPx: Double): Viewport {
        if (!(widthPx > 0.0)) return this
        return panBy(-Math.round(dx / widthPx * span))
    }

    /** The whole data again. */
    fun reset(): Viewport = Viewport(dataStart, dataEnd, minSpan)

    /** The same window on other data (a new fetch): a zoomed window is kept when it still fits, else clamped; a window that is not zoomed follows the new data, so newer points show. */
    fun withData(newStart: Long, newEnd: Long): Viewport =
        if (!isZoomed) Viewport(newStart, newEnd, minSpan) else Viewport(newStart, newEnd, minSpan, start, end)

    companion object {
        const val DEFAULT_MIN_SPAN = 10 * 60_000L
    }
}
