package nl.hnogames.domoticz.ui.energy

import nl.hnogames.domoticz.ui.device.detail.GraphMath
import nl.hnogames.domoticz.ui.device.detail.GraphRange
import nl.hnogames.domoticz.ui.device.spark.RawPoint
import nl.hnogames.domoticzapi.Containers.EnergyBalancePoint
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/**
 * One 5-minute interval, [t] its end as server wall time read as UTC (as in GraphMath.parseDate). The layers are
 * cumulative tops in watts: [g] grid, [bg] g + battery from grid, [bs] bg + battery from solar, [s] bs + solar.
 * [gapBefore] is true when the previous interval is missing.
 */
data class StackPoint(val t: Long, val g: Float, val bg: Float, val bs: Float, val s: Float, val gapBefore: Boolean)

data class EnergyStack(val points: List<StackPoint>, val maxY: Float)

/** A day of the week graph in kWh; null when the row had no such value. */
data class DayBar(val t: Long, val usageKwh: Float?, val returnKwh: Float?)

object EnergyChartMath {
    const val INTERVAL_MS = 5 * 60_000L

    /** Layers in order g, bg, bs, s, negatives clamped to 0; points with an unparsable time are skipped. */
    @JvmStatic
    fun stack(series: List<EnergyBalancePoint>): EnergyStack {
        val parsed = series.mapNotNull { p -> GraphMath.parseDate(p.d)?.let { it to p } }.sortedBy { it.first }
        val out = ArrayList<StackPoint>(parsed.size)
        var prevT: Long? = null
        for ((t, p) in parsed) {
            val g = maxOf(p.grid, 0).toFloat()
            val bg = g + maxOf(p.batteryFromGrid, 0)
            val bs = bg + maxOf(p.batteryFromSolar, 0)
            val s = bs + maxOf(p.solar, 0)
            out.add(StackPoint(t, g, bg, bs, s, prevT != null && t - prevT > INTERVAL_MS))
            prevT = t
        }
        return EnergyStack(out, niceMax(out.maxOfOrNull { it.s } ?: 0f))
    }

    /** The smallest 1, 2, 2.5, 5 or 10 times a power of ten that is >= [v]; 1000 for no data. */
    @JvmStatic
    fun niceMax(v: Float): Float {
        if (v.isNaN() || v <= 0f) return 1000f
        val exp = floor(log10(v.toDouble()))
        val base = 10.0.pow(exp)
        for (m in doubleArrayOf(1.0, 2.0, 2.5, 5.0, 10.0)) {
            val c = m * base
            if (c >= v - 1e-9 * base) return c.toFloat()
        }
        return (ceil(v / base) * base).toFloat()
    }

    /** Bars of a week counter graph (GraphMath.series, WEEK), oldest first: usage v or v1+v2, return r or r1+r2. */
    @JvmStatic
    fun weekBars(rows: List<RawPoint>): List<DayBar> {
        val usage = GraphMath.series(rows, "counter", GraphRange.WEEK).points.associate { it.t to it.v }
        return rows.mapNotNull { row ->
            val t = GraphMath.parseDate(row.date) ?: return@mapNotNull null
            val u = usage[t]
            val r = GraphMath.combined(row.fields, GraphRange.WEEK, "r", "r1", "r2")
            if (u == null && r == null) null else DayBar(t, u, r)
        }.sortedBy { it.t }
    }
}
