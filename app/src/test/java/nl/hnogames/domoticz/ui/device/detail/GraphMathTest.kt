package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.ui.device.spark.RawPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class GraphMathTest {
    private fun row(d: String?, vararg f: Pair<String, String>) = RawPoint(d, f.toMap())

    @Test
    fun aDayTempRowUsesTe() {
        val pts = GraphMath.points(listOf(row("2024-05-01 10:00", "te" to "18.5", "hu" to "40")), "temp", GraphRange.DAY)
        assertEquals(listOf(GraphPoint(SparkMathT.t("2024-05-01 10:00"), 18.5f)), pts)
    }

    @Test
    fun aLongerTempRowUsesTaWithTmAndTeAsBand() {
        val rows = listOf(row("2024-05-01", "ta" to "15", "tm" to "10", "te" to "20"))
        val p = GraphMath.points(rows, "temp", GraphRange.MONTH).single()
        assertEquals(15f, p.v, 0f)
        assertEquals(10f, p.lo!!, 0f)
        assertEquals(20f, p.hi!!, 0f)
        assertEquals(SparkMathT.t("2024-05-01 00:00"), p.t)
    }

    @Test
    fun aDayRowHasNoBand() {
        val p = GraphMath.points(listOf(row("2024-05-01 10:00", "te" to "1", "tm" to "0")), "temp", GraphRange.DAY).single()
        assertNull(p.lo)
        assertNull(p.hi)
    }

    @Test
    fun aBackwardsBandIsDropped() {
        val rows = listOf(row("2024-05-01", "ta" to "15", "tm" to "20", "te" to "10"))
        assertNull(GraphMath.points(rows, "temp", GraphRange.YEAR).single().lo)
    }

    @Test
    fun percentageUsesVOrVAvgAndHasABandOnTheLongerRanges() {
        val rows = listOf(row("2024-05-01", "v_avg" to "50", "v_min" to "40", "v_max" to "60"))
        val p = GraphMath.points(rows, "Percentage", GraphRange.MONTH).single()
        assertEquals(50f, p.v, 0f)
        assertEquals(40f, p.lo!!, 0f)
        assertEquals(60f, p.hi!!, 0f)
        assertNull(GraphMath.points(listOf(row("2024-05-01 10:00", "v" to "5")), "Percentage", GraphRange.DAY).single().lo)
    }

    @Test
    fun counterAndRainUseTheirFields() {
        assertEquals(3f, GraphMath.points(listOf(row("2024-05-01", "v" to "3")), "counter", GraphRange.WEEK).single().v, 0f)
        assertEquals(2.5f, GraphMath.points(listOf(row("2024-05-01", "mm" to "2.5")), "rain", GraphRange.WEEK).single().v, 0f)
    }

    @Test
    fun aTempSensorWithoutTeFallsBackToTheOtherFields() {
        val pts = GraphMath.points(listOf(row("2024-05-01 10:00", "hu" to "55")), "temp", GraphRange.DAY)
        assertEquals(55f, pts.single().v, 0f)
    }

    @Test
    fun badRowsAreSkippedAndTheRestIsSorted() {
        val rows = listOf(
            row("2024-05-02 10:00", "te" to "2"),
            row(null, "te" to "9"),
            row("garbage", "te" to "9"),
            row("2024-05-01 10:00", "te" to "NaN"),
            row("2024-05-01 11:00", "te" to "1"),
        )
        assertEquals(listOf(1f, 2f), GraphMath.points(rows, "temp", GraphRange.DAY).map { it.v })
    }

    @Test
    fun anUnknownSensorHasNoPoints() {
        assertTrue(GraphMath.points(listOf(row("2024-05-01 10:00", "te" to "2")), "nope", GraphRange.DAY).isEmpty())
    }

    @Test
    fun statsCoverTheBandAndTheLastValue() {
        val s = GraphMath.stats(listOf(GraphPoint(1, 5f, 2f, 9f), GraphPoint(2, 6f, 4f, 7f), GraphPoint(3, 3f, 1f, 4f)))!!
        assertEquals(GraphStats(1f, 9f, 3f, true), s)
        assertEquals(GraphStats(1f, 4f, 4f, false), GraphMath.stats(listOf(GraphPoint(1, 1f), GraphPoint(2, 4f))))
        assertNull(GraphMath.stats(emptyList()))
    }

    @Test
    fun unitsAndValueLabels() {
        assertEquals("°C", GraphMath.unit("temp", "C"))
        assertEquals("°F", GraphMath.unit("temp", "F"))
        assertEquals("°C", GraphMath.unit("temp", null))
        assertEquals("%", GraphMath.unit("Percentage", null))
        assertEquals("mm", GraphMath.unit("rain", null))
        assertEquals("", GraphMath.unit("counter", null))
        assertEquals("", GraphMath.unit("counter", null, "v"))
        assertEquals("lx", GraphMath.unit("counter", null, "lux_avg"))
        assertEquals("lx", GraphMath.unit("counter", null, "lux"))
        assertEquals("300 lx", GraphMath.valueLabel(300f, "lx"))
        assertEquals("%", GraphMath.unit("temp", "C", "hu"))
        assertEquals("hPa", GraphMath.unit("temp", "F", "ba"))
        assertEquals("°F", GraphMath.unit("temp", "F", "se"))
        assertEquals("°C", GraphMath.unit("temp", "C", "te"))
        Locale.setDefault(Locale.US)
        assertEquals("18.5°C", GraphMath.valueLabel(18.5f, "°C"))
        assertEquals("40%", GraphMath.valueLabel(40f, "%"))
        assertEquals("2.5 mm", GraphMath.valueLabel(2.5f, "mm"))
        assertEquals("7", GraphMath.valueLabel(7f, ""))
    }

    @Test
    fun timeLabelsFollowThePatternOfTheLocale() {
        val t = SparkMathT.t("2024-05-01 15:05")
        assertEquals("3:05 PM", GraphMath.timeLabel(t, Locale.US, "h:mm a"))
        assertEquals("15:05", GraphMath.timeLabel(t, Locale.US, "HH:mm"))
        assertEquals("Hm", GraphMath.timeSkeleton(GraphRange.DAY, true))
        assertEquals("hm", GraphMath.timeSkeleton(GraphRange.DAY, false))
        assertEquals("dMMM", GraphMath.timeSkeleton(GraphRange.MONTH, true))
        assertEquals("MMMyyyy", GraphMath.timeSkeleton(GraphRange.YEAR, false))
    }

    @Test
    fun launchExtrasAreWhatGraphActivityReads() {
        val extras = GraphMath.launchExtras(GraphRequest(7, "month", "temp"), "Hall")
        assertEquals(mapOf("IDX" to 7, "RANGE" to "month", "TYPE" to "temp", "TITLE" to "HALL"), extras)
    }

    @Test
    fun aHumidityOrBarometerOnlyRowReportsItsFieldSoTheUnitIsRight() {
        val hu = GraphMath.series(listOf(row("2024-05-01 10:00", "hu" to "45"), row("2024-05-01 10:30", "hu" to "46")), "temp", GraphRange.DAY)
        assertEquals("hu", hu.field)
        assertEquals("%", GraphMath.unit("temp", "C", hu.field))
        val ba = GraphMath.series(listOf(row("2024-05-01", "ba" to "1013")), "temp", GraphRange.MONTH)
        assertEquals("ba", ba.field)
        assertEquals("hPa", GraphMath.unit("temp", "C", ba.field))
        val te = GraphMath.series(listOf(row("2024-05-01", "ta" to "15", "tm" to "10", "te" to "20", "hu" to "40")), "temp", GraphRange.MONTH)
        assertEquals("ta", te.field)
        assertEquals("°C", GraphMath.unit("temp", "C", te.field))
    }

    @Test
    fun counterLongRangeRowsUseAvgFieldsWithBands() {
        val v = GraphMath.points(listOf(row("2024-05-01", "v_avg" to "5", "v_min" to "2", "v_max" to "9")), "counter", GraphRange.MONTH).single()
        assertEquals(GraphPoint(SparkMathT.t("2024-05-01 00:00"), 5f, 2f, 9f), v)
        val lux = GraphMath.points(listOf(row("2024-05-01", "lux_avg" to "300", "lux_min" to "10", "lux_max" to "900")), "counter", GraphRange.YEAR).single()
        assertEquals(300f, lux.v, 0f)
        assertEquals(10f, lux.lo!!, 0f)
        assertEquals(900f, lux.hi!!, 0f)
        val co2 = GraphMath.points(listOf(row("2024-05-01", "co2_avg" to "600", "co2_min" to "400", "co2_max" to "800")), "counter", GraphRange.MONTH).single()
        assertEquals(600f, co2.v, 0f)
        assertEquals(400f, co2.lo!!, 0f)
        assertEquals(800f, co2.hi!!, 0f)
        // the day line is plain co2, no band
        assertNull(GraphMath.points(listOf(row("2024-05-01 10:00", "co2" to "600", "co2_min" to "400", "co2_max" to "800")), "counter", GraphRange.DAY).single().lo)
        assertEquals(7f, GraphMath.points(listOf(row("2024-05-01", "u_max" to "7")), "counter", GraphRange.MONTH).single().v, 0f)
        // the plain fields keep no band, and the day graph reads the same fields as the sparkline
        assertNull(GraphMath.points(listOf(row("2024-05-01 10:00", "v" to "5", "v_min" to "2", "v_max" to "9")), "counter", GraphRange.DAY).single().lo)
        assertEquals(4f, GraphMath.points(listOf(row("2024-05-01 10:00", "lux" to "4")), "counter", GraphRange.DAY).single().v, 0f)
    }

    @Test
    fun airQualityMonthAndYearRowsPlotCo2Avg() {
        for (range in listOf(GraphRange.MONTH, GraphRange.YEAR)) {
            val p = GraphMath.series(listOf(row("2024-05-01", "co2_avg" to "550", "co2_min" to "400", "co2_max" to "900")), "counter", range)
            assertEquals("co2_avg", p.field)
            assertEquals(GraphPoint(SparkMathT.t("2024-05-01 00:00"), 550f, 400f, 900f), p.points.single())
        }
    }

    @Test
    fun p1MonthAndYearRowsPlotTheTariffTotal() {
        for (range in listOf(GraphRange.MONTH, GraphRange.YEAR)) {
            assertEquals(5f, GraphMath.points(listOf(row("2024-05-01", "v1" to "2", "v2" to "3")), "counter", range).single().v, 0f)
            assertEquals(2f, GraphMath.points(listOf(row("2024-05-01", "v1" to "2")), "counter", range).single().v, 0f)
            // a plain v wins
            assertEquals(7f, GraphMath.points(listOf(row("2024-05-01", "v" to "7", "v1" to "2", "v2" to "3")), "counter", range).single().v, 0f)
            assertEquals(1.5f, GraphMath.combined(mapOf("r1" to "1", "r2" to "0.5"), range, "r", "r1", "r2")!!, 0f)
            assertEquals(4f, GraphMath.combined(mapOf("r" to "4", "r1" to "1"), range, "r", "r1", "r2")!!, 0f)
            assertNull(GraphMath.combined(mapOf("x" to "1"), range, "r", "r1", "r2"))
        }
        // the day range never sums
        assertNull(GraphMath.combined(mapOf("v1" to "2", "v2" to "3"), GraphRange.DAY, "v", "v1", "v2"))
        assertEquals(emptyList<GraphPoint>(), GraphMath.points(listOf(row("2024-05-01 10:00", "v1" to "2", "v2" to "3")), "counter", GraphRange.DAY))
    }

    @Test
    fun p1ZeroValuesAreNotSummedAndAZeroSumIsMissing() {
        // a zero v is a value, the tariffs are not summed in its place
        assertEquals(0f, GraphMath.points(listOf(row("2024-05-01", "v" to "0", "v1" to "2", "v2" to "3")), "counter", GraphRange.MONTH).single().v, 0f)
        assertNull(GraphMath.combined(mapOf("r1" to "0", "r2" to "0"), GraphRange.MONTH, "r", "r1", "r2"))
        assertEquals(emptyList<GraphPoint>(), GraphMath.points(listOf(row("2024-05-01", "v1" to "0", "v2" to "0")), "counter", GraphRange.MONTH))
    }

    @Test
    fun aWeekCo2RowKeepsItsBand() {
        val p = GraphMath.points(listOf(row("2024-05-01", "co2" to "600", "co2_min" to "400", "co2_max" to "800")), "counter", GraphRange.WEEK).single()
        assertEquals(400f, p.lo!!, 0f)
        assertEquals(800f, p.hi!!, 0f)
    }

    @Test
    fun kwhMonthAndYearRowsPlotTheDailyValue() {
        for (range in listOf(GraphRange.MONTH, GraphRange.YEAR)) {
            assertEquals(3f, GraphMath.points(listOf(row("2024-05-01", "v" to "3", "c" to "120")), "counter", range).single().v, 0f)
        }
    }

    @Test
    fun aDateOnlyAndADateTimeParse() {
        assertEquals(GraphMath.parseDate("2024-05-01 00:00"), GraphMath.parseDate("2024-05-01"))
        assertNull(GraphMath.parseDate("2024-5-1"))
        assertNull(GraphMath.parseDate(null))
    }
}

private object SparkMathT {
    fun t(d: String) = nl.hnogames.domoticz.ui.device.spark.SparkMath.parseDate(d)!!
}
