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
        Locale.setDefault(Locale.US)
        assertEquals("18.5°C", GraphMath.valueLabel(18.5f, "°C"))
        assertEquals("40%", GraphMath.valueLabel(40f, "%"))
        assertEquals("2.5 mm", GraphMath.valueLabel(2.5f, "mm"))
        assertEquals("7", GraphMath.valueLabel(7f, ""))
    }

    @Test
    fun timeLabelsPerRange() {
        val t = SparkMathT.t("2024-05-01 10:05")
        assertEquals("10:05", GraphMath.timeLabel(t, GraphRange.DAY, Locale.US))
        assertEquals("1 May", GraphMath.timeLabel(t, GraphRange.MONTH, Locale.US))
        assertEquals("1 May", GraphMath.timeLabel(t, GraphRange.WEEK, Locale.US))
        assertEquals("May 2024", GraphMath.timeLabel(t, GraphRange.YEAR, Locale.US))
    }

    @Test
    fun launchExtrasAreWhatGraphActivityReads() {
        val extras = GraphMath.launchExtras(GraphRequest(7, "month", "temp"), "Hall")
        assertEquals(mapOf("IDX" to 7, "RANGE" to "month", "TYPE" to "temp", "TITLE" to "HALL", "STEPS" to 3), extras)
        assertEquals(1, GraphMath.launchExtras(GraphRequest(7, "week", "rain"), "x")["STEPS"])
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
