package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticz.ui.device.detail.GraphRange
import nl.hnogames.domoticz.ui.graph.AxisHint
import nl.hnogames.domoticz.ui.graph.ChartSeries
import nl.hnogames.domoticz.ui.graph.Downsample
import nl.hnogames.domoticz.ui.graph.SeriesStyle
import nl.hnogames.domoticz.ui.graph.TotalPolicy
import org.json.JSONArray
import org.json.JSONObject

/**
 * What a graph widget keeps in WidgetEntity.cacheJson: a compact, versioned JSON of the mapped series (at most [MAX_SERIES]
 * of about [MAX_POINTS] points) and the range they are of. Never the raw graph rows. [decode] trusts nothing: the text is read
 * from a database the widget does not fully control, and a bad value must give no chart rather than a crash.
 */
object GraphWidgetCache {
    const val VERSION = 1
    const val MAX_SERIES = 3
    const val MAX_POINTS = 240

    /** A little above [MAX_POINTS]: the band reduction may give a few more than asked. */
    private const val DECODE_MAX_POINTS = 360
    private const val MAX_CHARS = 262_144
    private const val MAX_TEXT = 64

    class Data(val range: GraphRange, val series: List<ChartSeries>)

    private const val K_VERSION = "v"
    private const val K_RANGE = "r"
    private const val K_SERIES = "s"
    private const val K_ID = "i"
    private const val K_UNIT = "u"
    private const val K_AXIS = "a"
    private const val K_STYLE = "y"
    private const val K_TOTAL = "p"
    private const val K_T = "t"
    private const val K_V = "d"
    private const val K_LO = "lo"
    private const val K_HI = "hi"

    /** The cache text of [series] in [range]; null when there is nothing to draw (no series with points, or too big). */
    @JvmStatic
    fun encode(range: GraphRange, series: List<ChartSeries>): String? {
        val out = JSONArray()
        for (s in series) {
            if (out.length() >= MAX_SERIES) break
            if (s.size == 0) continue
            val r = Downsample.series(s, MAX_POINTS)
            if (r.size == 0 || r.size > DECODE_MAX_POINTS || !finite(r)) continue
            out.put(encodeSeries(r))
        }
        if (out.length() == 0) return null
        val text = JSONObject().put(K_VERSION, VERSION).put(K_RANGE, range.param).put(K_SERIES, out).toString()
        return text.takeIf { it.length <= MAX_CHARS }
    }

    /** The cached series, or null for anything malformed, of another version or without a usable series. A bad series is dropped, the others kept. */
    @JvmStatic
    fun decode(json: String?): Data? {
        if (json.isNullOrEmpty() || json.length > MAX_CHARS) return null
        return try {
            val o = JSONObject(json)
            if (o.optInt(K_VERSION, -1) != VERSION) return null
            val range = GraphRange.entries.firstOrNull { it.param == o.optString(K_RANGE, "") } ?: return null
            val arr = o.optJSONArray(K_SERIES) ?: return null
            if (arr.length() > MAX_SERIES) return null
            val ids = HashSet<String>()
            val list = ArrayList<ChartSeries>(arr.length())
            for (i in 0 until arr.length()) {
                val s = decodeSeries(arr.optJSONObject(i)) ?: continue
                if (ids.add(s.id)) list.add(s)
            }
            if (list.isEmpty()) null else Data(range, list)
        } catch (e: Exception) {
            null
        }
    }

    private fun finite(s: ChartSeries): Boolean =
        s.v.all { it.isFinite() } && (s.lo?.all { it.isFinite() } ?: true) && (s.hi?.all { it.isFinite() } ?: true)

    private fun encodeSeries(s: ChartSeries): JSONObject {
        val o = JSONObject()
            .put(K_ID, s.id)
            .put(K_UNIT, s.unit)
            .put(K_AXIS, s.axisHint.ordinal)
            .put(K_STYLE, s.style.ordinal)
            .put(K_TOTAL, s.total.ordinal)
            .put(K_T, JSONArray().also { a -> s.t.forEach { a.put(it) } })
            .put(K_V, doubles(s.v))
        val lo = s.lo
        val hi = s.hi
        if (lo != null && hi != null) o.put(K_LO, doubles(lo)).put(K_HI, doubles(hi))
        return o
    }

    private fun doubles(v: DoubleArray) = JSONArray().also { a -> v.forEach { a.put(it) } }

    private fun decodeSeries(o: JSONObject?): ChartSeries? {
        if (o == null) return null
        val id = o.optString(K_ID, "")
        val unit = o.optString(K_UNIT, "")
        if (id.isEmpty() || id.length > MAX_TEXT || unit.length > MAX_TEXT) return null
        val axis = AxisHint.entries.getOrNull(o.optInt(K_AXIS, -1)) ?: return null
        val style = SeriesStyle.entries.getOrNull(o.optInt(K_STYLE, -1)) ?: return null
        val total = TotalPolicy.entries.getOrNull(o.optInt(K_TOTAL, -1)) ?: return null
        val t = longs(o.optJSONArray(K_T)) ?: return null
        val v = doubles(o.optJSONArray(K_V), t.size) ?: return null
        var lo: DoubleArray? = null
        var hi: DoubleArray? = null
        if (o.has(K_LO) || o.has(K_HI)) {
            lo = doubles(o.optJSONArray(K_LO), t.size) ?: return null
            hi = doubles(o.optJSONArray(K_HI), t.size) ?: return null
        }
        for (i in 1 until t.size) if (t[i] < t[i - 1]) return null
        return ChartSeries(id, unit, axis, style, t, v, lo, hi, total)
    }

    private fun longs(a: JSONArray?): LongArray? {
        if (a == null || a.length() == 0 || a.length() > DECODE_MAX_POINTS) return null
        return LongArray(a.length()) { i -> (a.opt(i) as? Number)?.toLong() ?: return null }
    }

    /** [size] values, all finite; null for a length mismatch, a non-number or a NaN or infinite value. */
    private fun doubles(a: JSONArray?, size: Int): DoubleArray? {
        if (a == null || a.length() != size) return null
        return DoubleArray(size) { i ->
            val d = (a.opt(i) as? Number)?.toDouble() ?: return null
            if (!d.isFinite()) return null
            d
        }
    }
}
