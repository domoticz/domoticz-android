package nl.hnogames.domoticz.ui.device.spark

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SparkMathTest {
    private fun raw(d: String?, vararg f: Pair<String, String?>) = RawPoint(d, mapOf(*f))

    @Test
    fun valueFieldPerSensor() {
        val row = mapOf(
            "te" to "1", "hu" to "2", "ba" to "3", "v" to "4", "eu" to "5", "u" to "6", "c" to "7", "lux" to "8",
            "mm" to "9", "sp" to "10", "uvi" to "11"
        )
        fun v(sensor: String, fields: Map<String, String?> = row) =
            SparkMath.parse(listOf(RawPoint("2024-05-01 10:00", fields)), sensor).single().v
        assertEquals(1f, v("temp"), 0f)
        assertEquals(4f, v("counter"), 0f)
        assertEquals(4f, v("Percentage"), 0f)
        assertEquals(9f, v("rain"), 0f)
        assertEquals(10f, v("wind"), 0f)
        assertEquals(11f, v("uv"), 0f)
        // the fall-backs, in order
        assertEquals(2f, v("temp", row - "te"), 0f)
        assertEquals(3f, v("temp", row - "te" - "hu"), 0f)
        // a setpoint device has no temperature: its graph rows carry "se"
        assertEquals(21f, v("temp", mapOf("se" to "21")), 0f)
        assertEquals(5f, v("counter", row - "v"), 0f)
        assertEquals(6f, v("counter", row - "v" - "eu"), 0f)
        // an air-quality sensor has only co2
        assertEquals(600f, v("counter", mapOf("co2" to "600")), 0f)
        assertEquals(7f, v("counter", row - "v" - "eu" - "u"), 0f)
        assertEquals(8f, v("counter", row - "v" - "eu" - "u" - "c"), 0f)
    }

    @Test
    fun rowsWithoutDateOrValueAreSkippedAndTheResultIsSorted() {
        val pts = SparkMath.parse(
            listOf(
                raw("2024-05-01 10:30", "te" to "2"),
                raw("2024-05-01 10:00", "te" to "1"),
                raw(null, "te" to "3"),
                raw("garbage", "te" to "3"),
                raw("2024-05-01 11:00", "te" to "x"),
                raw("2024-05-01 11:00", "te" to null),
            ),
            "temp"
        )
        assertEquals(listOf(1f, 2f), pts.map { it.v })
        assertEquals(30 * 60_000L, pts[1].t - pts[0].t)
        assertTrue(SparkMath.parse(listOf(raw("2024-05-01 10:00", "te" to "1")), "unknown").isEmpty())
    }

    @Test
    fun dateParsingHandlesMonthAndYearBoundaries() {
        val a = SparkMath.parseDate("2023-12-31 23:30")!!
        val b = SparkMath.parseDate("2024-01-01 00:30")!!
        assertEquals(60 * 60_000L, b - a)
        assertEquals(0L, SparkMath.parseDate("1970-01-01 00:00"))
        assertEquals(86_400_000L * 59, SparkMath.parseDate("1970-03-01 00:00"))
    }

    private fun pt(minutes: Int, v: Float) = SparkPoint(minutes * 60_000L, v)

    @Test
    fun downsampleAveragesBucketsRelativeToTheNewestPoint() {
        // 5-minute points over 3 hours ending at minute 1000
        val series = (0..36).map { pt(1000 - 180 + it * 5, (it / 6).toFloat()) }
        val out = SparkMath.downsample(series)
        assertTrue(out.size <= SparkMath.BUCKETS)
        assertEquals(7, out.size)
        // the newest bucket holds the last 30 minutes before the newest point (5 x 5, 1 x 6), counted back from it
        assertEquals(31f / 6f, out.last().v, 0.001f)
        assertEquals(0f, out.first().v, 0f)
    }

    @Test
    fun downsampleSkipsEmptyBucketsAndDropsOlderThan24Hours() {
        val series = listOf(pt(0, 100f), pt(2000, 1f), pt(2002, 3f), pt(2100, 5f))
        val out = SparkMath.downsample(series)
        assertEquals(listOf(2f, 5f), out.map { it.v })
        assertEquals(emptyList<SparkPoint>(), SparkMath.downsample(emptyList()))
    }

    @Test
    fun trendHasADeadBand() {
        val whole = listOf(pt(0, 0f), pt(10, 10f))
        assertEquals(Trend.UP, SparkMath.trend(listOf(pt(0, 5f), pt(30, 6f)), whole))
        assertEquals(Trend.DOWN, SparkMath.trend(listOf(pt(0, 6f), pt(30, 5f)), whole))
        assertEquals(Trend.FLAT, SparkMath.trend(listOf(pt(0, 5f), pt(30, 5.2f)), whole))
        assertEquals(Trend.FLAT, SparkMath.trend(listOf(pt(0, 5f)), whole))
        assertEquals(Trend.FLAT, SparkMath.trend(listOf(pt(0, 5f), pt(30, 5f))))
    }

    @Test
    fun trendOfUsesTheLastHour() {
        val s = listOf(pt(0, 20f), pt(60, 10f), pt(100, 10f), pt(150, 12f))
        assertEquals(Trend.UP, SparkMath.trendOf(s))
    }

    @Test
    fun appendLiveNeedsAFiveMinuteGap() {
        val s = listOf(pt(0, 1f), pt(10, 2f))
        assertEquals(s, SparkMath.appendLive(s, 3f, 14 * 60_000L))
        val appended = SparkMath.appendLive(s, 3f, 15 * 60_000L)
        assertEquals(3, appended.size)
        assertEquals(3f, appended.last().v, 0f)
        assertEquals(s, SparkMath.appendLive(s, Float.NaN, 60 * 60_000L))
        assertEquals(emptyList<SparkPoint>(), SparkMath.appendLive(emptyList(), 3f, 60 * 60_000L))
    }

    @Test
    fun aSinglePointSeriesIsKeptByDownsampleAndIsFlat() {
        val one = listOf(pt(0, 5f))
        assertEquals(one, SparkMath.downsample(one))
        assertEquals(Trend.FLAT, SparkMath.trendOf(one))
        assertEquals(Pair(4f, 6f), SparkMath.bounds(one))
        assertEquals(null, SparkMath.bounds(emptyList()))
    }

    @Test
    fun anAllEqualSeriesGetsARangeAroundTheValueAndIsFlat() {
        val s = listOf(pt(0, 7f), pt(30, 7f), pt(60, 7f))
        assertEquals(Pair(6f, 8f), SparkMath.bounds(s))
        assertEquals(Trend.FLAT, SparkMath.trendOf(s))
    }

    @Test
    fun nanAndInfiniteValuesNeverReachTheDrawing() {
        val rows = listOf(
            raw("2024-03-01 10:00", "te" to "NaN"),
            raw("2024-03-01 10:30", "te" to "Infinity"),
            raw("2024-03-01 11:00", "te" to "12.5"),
        )
        assertEquals(listOf(12.5f), SparkMath.parse(rows, "temp").map { it.v })
        val mixed = listOf(pt(0, 1f), pt(10, Float.NaN), pt(20, 3f), pt(30, Float.POSITIVE_INFINITY))
        assertEquals(listOf(1f, 3f), SparkMath.finite(mixed).map { it.v })
        assertEquals(Pair(1f, 3f), SparkMath.bounds(SparkMath.finite(mixed)))
        val clean = listOf(pt(0, 1f))
        assertTrue(SparkMath.finite(clean) === clean)
    }
}
