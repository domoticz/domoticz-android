package nl.hnogames.domoticz.ui.graph

import nl.hnogames.domoticz.ui.device.detail.GraphRange
import nl.hnogames.domoticz.ui.graph.GraphFixtures.utc
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class ScrubMathTest {
    private val t = longArrayOf(10, 20, 30, 40, 50)
    private val v = doubleArrayOf(1.0, 2.0, 3.0, 4.0, 5.0)

    @Test
    fun stepMovesToTheNextPointOnThatSide() {
        assertEquals(3, ScrubMath.step(t, v, 30, 1, 0, 100))
        assertEquals(1, ScrubMath.step(t, v, 30, -1, 0, 100))
        assertEquals(2, ScrubMath.step(t, v, 25, 1, 0, 100)) // not on a point: the next one
        assertEquals(1, ScrubMath.step(t, v, 25, -1, 0, 100))
    }

    @Test
    fun stepStopsAtTheEndsAndTheWindow() {
        assertEquals(-1, ScrubMath.step(t, v, 50, 1, 0, 100))
        assertEquals(-1, ScrubMath.step(t, v, 10, -1, 0, 100))
        assertEquals(-1, ScrubMath.step(t, v, 30, 1, 0, 35)) // the next point is outside the window
        assertEquals(-1, ScrubMath.step(t, v, 30, -1, 25, 100))
        assertEquals(-1, ScrubMath.step(LongArray(0), DoubleArray(0), 0, 1, 0, 100))
    }

    @Test
    fun segmentBoundsCoverTheWindow() {
        val b = ScrubMath.segmentBounds(0, 1200, 12)
        assertEquals(13, b.size)
        assertEquals(0L, b.first())
        assertEquals(1200L, b.last())
        assertEquals(100L, b[1])
        for (i in 1 until b.size) assertTrue(b[i] > b[i - 1])
    }

    @Test
    fun segmentBoundsOfATinyWindowHaveFewerSegments() {
        assertArrayEquals(longArrayOf(5, 6, 7, 8), ScrubMath.segmentBounds(5, 8, 12))
        assertArrayEquals(longArrayOf(5, 5), ScrubMath.segmentBounds(5, 5, 12))
        assertEquals(1, ScrubMath.segmentBounds(0, 100, 0).size - 1)
    }

    // segment texts

    private val english = object : SummaryTexts {
        override fun seriesName(id: String) = if (id == "temp") "Temperature" else id
        override fun rangeName(range: GraphRange) = range.param
        override fun header(name: String, range: String) = "$name, $range"
        override fun sentence(header: String, body: String) = "$header: $body"
        override fun minimum(value: String, time: String) = "minimum $value at $time"
        override fun maximum(value: String, time: String) = "maximum $value at $time"
        override fun average(value: String) = "average $value"
        override fun latest(value: String) = "latest $value"
        override fun total(value: String) = "total $value"
        override fun noData(header: String) = "$header: no data"
        override fun joinParts(parts: List<String>) = parts.joinToString(", ")
        override fun joinSentences(parts: List<String>) = parts.joinToString(". ")
        override fun compareHeader(metric: String, range: String, devices: Int) = "$metric, $range, $devices"
        override fun compareDevice(name: String, minimum: String, maximum: String, latest: String) = name
    }
    private val formats = TimeFormatters()
    private val format: SummaryFormat = object : SummaryFormat {
        override fun value(v: Double, unit: String) = String.format(Locale.ROOT, "%.1f", v) + if (unit.isEmpty()) "" else " $unit"
        override fun time(t: Long, range: GraphRange) = formats.format(t, Locale.US, "Hm")
    }

    private fun temp(id: String, unit: String, vararg v: Double) =
        ChartSeries(id, unit, AxisHint.LEFT, SeriesStyle.LINE, LongArray(v.size) { utc(2026, 3, 10, it) }, v)

    @Test
    fun segmentTextsGiveTheTimeAndTheRangeOfTheValues() {
        val s = temp("temp", "°C", 19.1, 19.4, 19.8, 20.0, 20.5)
        val segs = ChartSummary.segments(listOf(s), GraphRange.DAY, english, format, utc(2026, 3, 10, 0), utc(2026, 3, 10, 4), 2)
        assertEquals(2, segs.size)
        assertEquals("00:00–02:00, 19.1 to 19.4 °C", segs[0].text)
        // the last segment holds its end point: 02:00 to 04:00 has 02, 03 and 04
        assertEquals("02:00–04:00, 19.8 to 20.5 °C", segs[1].text)
        assertEquals(utc(2026, 3, 10, 2), segs[0].to)
    }

    @Test
    fun aSegmentWithOneValueAndOneWithoutPoints() {
        val s = ChartSeries("temp", "°C", AxisHint.LEFT, SeriesStyle.LINE, longArrayOf(utc(2026, 3, 10, 0), utc(2026, 3, 10, 3)), doubleArrayOf(18.0, 21.0))
        val segs = ChartSummary.segments(listOf(s), GraphRange.DAY, english, format, utc(2026, 3, 10, 0), utc(2026, 3, 10, 4), 4)
        assertEquals("00:00–01:00, 18.0 °C", segs[0].text)
        assertEquals("01:00–02:00, no data", segs[1].text)
        assertEquals("03:00–04:00, 21.0 °C", segs[3].text)
    }

    @Test
    fun severalSeriesNameTheirValues() {
        val a = temp("temp", "°C", 19.0, 20.0)
        val b = temp("humidity", "%", 40.0, 45.0)
        val segs = ChartSummary.segments(listOf(a, b), GraphRange.DAY, english, format, utc(2026, 3, 10, 0), utc(2026, 3, 10, 1), 1)
        assertEquals("00:00–01:00, Temperature: 19.0 to 20.0 °C, humidity: 40.0 to 45.0 %", segs[0].text)
        assertTrue(ChartSummary.segments(emptyList(), GraphRange.DAY, english, format, 0, 10).isEmpty())
    }

    @Test
    fun scrubTextHasTimeAndValues() {
        val a = temp("temp", "°C", 19.0, 20.0)
        val item = HitItem("temp", 1, a.t[1], 20.0, null, null)
        assertEquals("01:00, Temperature: 20.0 °C", ChartSummary.scrub(a.t[1], listOf(item), listOf(a), GraphRange.DAY, english, format))
    }

    @Test
    fun stepSkipsNonFiniteValuesBothWays() {
        val g = doubleArrayOf(1.0, Double.NaN, Double.NaN, 4.0, Double.POSITIVE_INFINITY)
        assertEquals(3, ScrubMath.step(t, g, 10, 1, 0, 100))
        assertEquals(0, ScrubMath.step(t, g, 40, -1, 0, 100))
        assertEquals(-1, ScrubMath.step(t, g, 40, 1, 0, 100)) // only an infinite point is left
        assertEquals(-1, ScrubMath.step(t, g, 10, -1, 0, 100))
        assertEquals(-1, ScrubMath.step(t, doubleArrayOf(1.0, Double.NaN, Double.NaN, Double.NaN, Double.NaN), 10, 1, 0, 100))
    }

    @Test
    fun cardTopClamps() {
        assertEquals(14f, ScrubMath.cardTop(10f, 4f, 50f, 200f), 0f)
        assertEquals(150f, ScrubMath.cardTop(190f, 4f, 50f, 200f), 0f) // would leave the bottom
        assertEquals(0f, ScrubMath.cardTop(-30f, 4f, 50f, 200f), 0f)
        assertEquals(0f, ScrubMath.cardTop(10f, 4f, 300f, 200f), 0f) // taller than the view
    }
}
