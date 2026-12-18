package nl.hnogames.domoticz.ui.device.range

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** A coloured part of the track, as fractions 0..1 along the drawing direction ([start] < [end]). */
data class RangeSegment(val start: Double, val end: Double, val argb: Int)

/** A gradient stop at [fraction] (0..1) with colour [argb]. */
data class RangeGradientStop(val fraction: Double, val argb: Int)

/**
 * Where everything of a [RangeBar] goes on a track of length 1, in drawing direction (left to right, the axis mirrored when
 * [descending]). [lit] is the (start, end) interval between the origin and the value, null without a value; everything else is
 * drawn faded. [stops] holds two stops per segment (its flat colour from first to last) plus the blend between touching
 * segments, so a view draws each segment with its own stops (clipped to the segment), which keeps the gaps uncoloured.
 */
data class RangeBarLayout(
    val min: Double,
    val max: Double,
    val descending: Boolean,
    val valueFraction: Double?,
    val originFraction: Double,
    val segments: List<RangeSegment>,
    val stops: List<RangeGradientStop>,
    val lit: Pair<Double, Double>?
)

/** Pure geometry of a range bar; no Android classes. */
object RangeBarMath {
    /** Width of the blend between two touching ranges, as a fraction of the track. */
    const val BLEND = 0.02
    private const val TOUCH = 1e-9

    /** The layout of [bar], or null when it has no ranges or its axis has no length. */
    @JvmStatic
    fun layout(bar: RangeBar): RangeBarLayout? {
        val ranges = bar.ranges.filter { it.from.isFinite() && it.to.isFinite() && it.from != it.to }
        if (ranges.isEmpty()) return null
        val lo = ranges.minOf { min(it.from, it.to) }
        val hi = ranges.maxOf { max(it.from, it.to) }
        val span = hi - lo
        if (!(span > 0.0) || !span.isFinite()) return null
        val descending = ranges.first().from > ranges.first().to

        fun pos(x: Double): Double {
            val f = ((x - lo) / span).coerceIn(0.0, 1.0)
            return if (descending) 1.0 - f else f
        }

        val value = bar.value?.takeIf { it.isFinite() }
        val valueFraction = value?.let { pos(it) }
        // zero when the axis crosses it, else the end nearest zero (the start of an ascending axis of positive numbers)
        val originFraction = pos(0.0.coerceIn(lo, hi))

        val segments = ranges.map { r ->
            val a = pos(min(r.from, r.to))
            val b = pos(max(r.from, r.to))
            RangeSegment(min(a, b), max(a, b), r.argb)
        }.sortedBy { it.start }

        return RangeBarLayout(
            min = lo, max = hi, descending = descending,
            valueFraction = valueFraction, originFraction = originFraction,
            segments = segments, stops = stops(segments),
            lit = valueFraction?.let { min(originFraction, it) to max(originFraction, it) }
        )
    }

    /**
     * The gradient stops for drawing segment [index] of [layout], in ascending fraction order: its own two stops plus the nearest stop
     * of a touching neighbour on each side, so the blend zone (which lies half in each segment) is drawn in both and meets halfway.
     * A segment that does not touch a neighbour (a gap) gets its own two stops only, so the gap stays uncoloured. Empty for a bad index.
     */
    @JvmStatic
    fun stopsFor(layout: RangeBarLayout, index: Int): List<RangeGradientStop> {
        val segments = layout.segments
        if (index !in segments.indices || layout.stops.size != segments.size * 2) return emptyList()
        val s = segments[index]
        val out = ArrayList<RangeGradientStop>(4)
        val prev = segments.getOrNull(index - 1)
        if (prev != null && abs(prev.end - s.start) < TOUCH) out.add(layout.stops[index * 2 - 1])
        out.add(layout.stops[index * 2])
        out.add(layout.stops[index * 2 + 1])
        val next = segments.getOrNull(index + 1)
        if (next != null && abs(s.end - next.start) < TOUCH) out.add(layout.stops[index * 2 + 2])
        return out.sortedBy { it.fraction }
    }

    /** The numbers at the left and right end of the track (the start and end side in LTR): min and max, swapped on a descending axis. */
    @JvmStatic
    fun endValues(layout: RangeBarLayout): Pair<Double, Double> =
        if (layout.descending) layout.max to layout.min else layout.min to layout.max

    private fun stops(segments: List<RangeSegment>): List<RangeGradientStop> {
        val out = ArrayList<RangeGradientStop>()
        for (i in segments.indices) {
            val s = segments[i]
            val prev = segments.getOrNull(i - 1)?.takeIf { abs(it.end - s.start) < TOUCH }
            val next = segments.getOrNull(i + 1)?.takeIf { abs(s.end - it.start) < TOUCH }
            val left = if (prev != null) blend(prev, s) / 2 else 0.0
            val right = if (next != null) blend(s, next) / 2 else 0.0
            out.add(RangeGradientStop(s.start + left, s.argb))
            out.add(RangeGradientStop(s.end - right, s.argb))
        }
        return out
    }

    /** 2% of the track, but never more than half of either neighbour. */
    private fun blend(a: RangeSegment, b: RangeSegment): Double =
        min(BLEND, min((a.end - a.start) / 2, (b.end - b.start) / 2))
}
