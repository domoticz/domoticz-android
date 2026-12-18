package nl.hnogames.domoticz.ui.graph

import nl.hnogames.domoticz.ui.device.detail.GraphMath
import nl.hnogames.domoticz.ui.device.detail.GraphRange
import nl.hnogames.domoticz.ui.device.spark.RawPoint
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale

/** The "same period last year" overlay: which window to ask the server for, when to offer it, and how to draw it on this year's axis. No Android types. */
object LastYear {
    private const val DAY_MS = 86_400_000L

    /** The shortest custom range that offers the overlay. */
    const val MIN_CUSTOM_SPAN_MS = 2 * DAY_MS

    /** The Domoticz custom range text "YYYY-MM-DDTYYYY-MM-DD" of one year before [firstT]..[lastT] (UTC dates; Feb 29 becomes Feb 28). */
    @JvmStatic
    fun window(firstT: Long, lastT: Long): String = "${dateBefore(firstT)}T${dateBefore(lastT)}"

    /** The window of the rows of this year's response ([window] of the first and last row date), null when no row has a date. */
    @JvmStatic
    fun window(rows: List<RawPoint>): String? {
        var first = Long.MAX_VALUE
        var last = Long.MIN_VALUE
        for (r in rows) {
            val t = GraphMath.parseDate(r.date) ?: continue
            if (t < first) first = t
            if (t > last) last = t
        }
        return if (first > last) null else window(first, last)
    }

    private fun dateBefore(t: Long): String {
        val d = LocalDateTime.ofInstant(Instant.ofEpochMilli(t), ZoneOffset.UTC).toLocalDate().minusYears(1)
        return pad(d)
    }

    private fun pad(d: LocalDate): String = String.format(Locale.ROOT, "%04d-%02d-%02d", d.year, d.monthValue, d.dayOfMonth)

    /**
     * Whether to offer the overlay: for a custom range ([customSpanMs] not null) when it is [MIN_CUSTOM_SPAN_MS] or longer,
     * else for the week, month and year ranges; never for the day range.
     */
    @JvmStatic
    @JvmOverloads
    fun offered(range: GraphRange?, customSpanMs: Long? = null): Boolean =
        if (customSpanMs != null) customSpanMs >= MIN_CUSTOM_SPAN_MS else range != null && range != GraphRange.DAY

    /** [t] one calendar year later (Feb 29 gives Feb 28), to draw last year's points on this year's axis. */
    @JvmStatic
    fun shift(t: Long): Long = TimeTicks.addMonths(t, 12)

    /**
     * [s] with every time shifted a year on. A leap day lands on the same time as Feb 28 of the shifted year: the later
     * of the two is dropped, so the times stay strictly ascending. The id is [id] (default the same id plus "_ly").
     */
    @JvmStatic
    @JvmOverloads
    fun shifted(s: ChartSeries, id: String = s.id + "_ly"): ChartSeries {
        val n = s.size
        val t = LongArray(n)
        val keep = IntArray(n)
        var k = 0
        for (i in 0 until n) {
            val x = shift(s.t[i])
            if (k > 0 && x <= t[k - 1]) continue
            t[k] = x
            keep[k] = i
            k++
        }
        val v = DoubleArray(k) { s.v[keep[it]] }
        val lo = s.lo?.let { a -> DoubleArray(k) { a[keep[it]] } }
        val hi = s.hi?.let { a -> DoubleArray(k) { a[keep[it]] } }
        return ChartSeries(id, s.unit, s.axisHint, s.style, t.copyOf(k), v, lo, hi, s.total, overlay = true)
    }
}
