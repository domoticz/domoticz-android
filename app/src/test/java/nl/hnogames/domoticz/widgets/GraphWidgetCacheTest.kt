package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticz.ui.device.detail.GraphRange
import nl.hnogames.domoticz.ui.graph.AxisHint
import nl.hnogames.domoticz.ui.graph.ChartSeries
import nl.hnogames.domoticz.ui.graph.SeriesStyle
import nl.hnogames.domoticz.ui.graph.TotalPolicy
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GraphWidgetCacheTest {
    private fun series(id: String, n: Int, band: Boolean = false, unit: String = "°C") = ChartSeries(
        id, unit, AxisHint.LEFT, SeriesStyle.LINE,
        LongArray(n) { 1_700_000_000_000L + it * 300_000L },
        DoubleArray(n) { 10.0 + it % 7 + it / 100.0 },
        if (band) DoubleArray(n) { 9.0 + it % 7 } else null,
        if (band) DoubleArray(n) { 11.0 + it % 7 } else null,
        TotalPolicy.LONG_RANGES
    )

    private fun parsed(json: String) = JSONObject(json)

    @Test fun roundTrip() {
        val s = series("temp", 50, band = true)
        val back = GraphWidgetCache.decode(GraphWidgetCache.encode(GraphRange.MONTH, listOf(s)))!!
        assertEquals(GraphRange.MONTH, back.range)
        assertEquals(1, back.series.size)
        val b = back.series[0]
        assertEquals("temp", b.id)
        assertEquals("°C", b.unit)
        assertEquals(AxisHint.LEFT, b.axisHint)
        assertEquals(SeriesStyle.LINE, b.style)
        assertEquals(TotalPolicy.LONG_RANGES, b.total)
        assertArrayEquals(s.t, b.t)
        assertArrayEquals(s.v, b.v, 0.0)
        assertArrayEquals(s.lo, b.lo, 0.0)
        assertArrayEquals(s.hi, b.hi, 0.0)
    }

    @Test fun atMostThreeSeriesAndDownsampledPoints() {
        val many = (1..5).map { series("s$it", 1000) }
        val back = GraphWidgetCache.decode(GraphWidgetCache.encode(GraphRange.DAY, many))!!
        assertEquals(3, back.series.size)
        assertTrue(back.series.all { it.size <= GraphWidgetCache.MAX_POINTS })
        assertTrue(back.series.all { it.size > 100 })
    }

    @Test fun nothingToDrawGivesNull() {
        assertNull(GraphWidgetCache.encode(GraphRange.DAY, emptyList()))
        assertNull(GraphWidgetCache.encode(GraphRange.DAY, listOf(series("temp", 0))))
    }

    @Test fun nonFiniteSeriesIsDroppedOnEncode() {
        val bad = series("bad", 10)
        bad.v[3] = Double.NaN
        val ok = series("ok", 10)
        // a short series with a NaN is reduced by the downsampler, which drops the point
        val back = GraphWidgetCache.decode(GraphWidgetCache.encode(GraphRange.DAY, listOf(bad, ok)))!!
        assertTrue(back.series.all { s -> s.v.all { it.isFinite() } })
        assertTrue(back.series.any { it.id == "ok" })
    }

    @Test fun malformedGivesNull() {
        assertNull(GraphWidgetCache.decode(null))
        assertNull(GraphWidgetCache.decode(""))
        assertNull(GraphWidgetCache.decode("{"))
        assertNull(GraphWidgetCache.decode("[]"))
        assertNull(GraphWidgetCache.decode("""{"v":1}"""))
        assertNull(GraphWidgetCache.decode("""{"v":1,"r":"day","s":[]}"""))
        assertNull(GraphWidgetCache.decode("""{"v":1,"r":"day","s":"x"}"""))
    }

    @Test fun otherVersionOrRangeGivesNull() {
        val json = GraphWidgetCache.encode(GraphRange.DAY, listOf(series("temp", 5)))!!
        assertNull(GraphWidgetCache.decode(parsed(json).put("v", 2).toString()))
        assertNull(GraphWidgetCache.decode(parsed(json).put("r", "decade").toString()))
        assertNotNull(GraphWidgetCache.decode(json))
    }

    private fun withSeries(mutate: (JSONObject) -> Unit, other: ChartSeries? = null): String {
        val list = listOfNotNull(series("temp", 5), other)
        val o = parsed(GraphWidgetCache.encode(GraphRange.DAY, list)!!)
        mutate(o.getJSONArray("s").getJSONObject(0))
        return o.toString()
    }

    @Test fun lengthMismatchDropsTheSeries() {
        val json = withSeries({ it.getJSONArray("d").put(1.0) }, series("humidity", 5))
        val back = GraphWidgetCache.decode(json)!!
        assertEquals(listOf("humidity"), back.series.map { it.id })
        assertNull(GraphWidgetCache.decode(withSeries({ it.getJSONArray("d").put(1.0) })))
    }

    @Test fun bandLengthMismatchDropsTheSeries() {
        val json = GraphWidgetCache.encode(GraphRange.DAY, listOf(series("temp", 5, band = true)))!!
        val o = parsed(json)
        o.getJSONArray("s").getJSONObject(0).getJSONArray("lo").put(1.0)
        assertNull(GraphWidgetCache.decode(o.toString()))
    }

    @Test fun nanAndNonNumbersDropTheSeries() {
        assertNull(GraphWidgetCache.decode(withSeries({ it.getJSONArray("d").put(1, "NaN") })))
        assertNull(GraphWidgetCache.decode(withSeries({ it.getJSONArray("t").put(1, "x") })))
        assertNull(GraphWidgetCache.decode(withSeries({ it.getJSONArray("d").put(1, JSONObject.NULL) })))
        val text = withSeries({})
        assertNull(GraphWidgetCache.decode(Regex(""""d":\[[^,\]]+""").replaceFirst(text, """"d":[1e999""")))
    }

    @Test fun unorderedTimesDropTheSeries() =
        assertNull(GraphWidgetCache.decode(withSeries({ it.getJSONArray("t").put(0, Long.MAX_VALUE) })))

    @Test fun badEnumsAndIdsDropTheSeries() {
        assertNull(GraphWidgetCache.decode(withSeries({ it.put("a", 9) })))
        assertNull(GraphWidgetCache.decode(withSeries({ it.put("y", -1) })))
        assertNull(GraphWidgetCache.decode(withSeries({ it.put("p", 3) })))
        assertNull(GraphWidgetCache.decode(withSeries({ it.put("i", "") })))
        assertNull(GraphWidgetCache.decode(withSeries({ it.put("i", "x".repeat(200)) })))
    }

    @Test fun oversizedGivesNull() {
        val o = parsed(GraphWidgetCache.encode(GraphRange.DAY, listOf(series("temp", 5)))!!)
        val s = o.getJSONArray("s")
        o.put("s", JSONArray().put(s.get(0)).put(s.get(0)).put(s.get(0)).put(s.get(0)))
        assertNull(GraphWidgetCache.decode(o.toString()))
        val long = parsed(GraphWidgetCache.encode(GraphRange.DAY, listOf(series("temp", 5)))!!)
        val t = JSONArray()
        val d = JSONArray()
        repeat(5000) { t.put(it.toLong()); d.put(1.0) }
        long.getJSONArray("s").getJSONObject(0).put("t", t).put("d", d)
        assertNull(GraphWidgetCache.decode(long.toString()))
        assertNull(GraphWidgetCache.decode("x".repeat(300_000)))
    }

    @Test fun duplicateIdKeepsTheFirst() {
        val o = parsed(GraphWidgetCache.encode(GraphRange.DAY, listOf(series("temp", 5), series("other", 5)))!!)
        o.getJSONArray("s").getJSONObject(1).put("i", "temp")
        assertEquals(1, GraphWidgetCache.decode(o.toString())!!.series.size)
    }
}
