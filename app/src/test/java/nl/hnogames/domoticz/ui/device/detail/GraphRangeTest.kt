package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.ui.device.SparkKey
import nl.hnogames.domoticz.ui.device.spark.SparkMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GraphRangeTest {
    @Test
    fun paramsAreTheRangeStringsOfTheGraphScreen() {
        assertEquals(listOf("day", "week", "month", "year"), GraphRange.entries.map { it.param })
    }

    @Test
    fun weekIsOnlyForCounterAndRain() {
        for (sensor in listOf("counter", "rain"))
            assertEquals(sensor, listOf(GraphRange.DAY, GraphRange.WEEK, GraphRange.MONTH, GraphRange.YEAR), GraphRange.available(sensor))
        for (sensor in listOf("temp", "Percentage", "wind", "uv"))
            assertEquals(sensor, listOf(GraphRange.DAY, GraphRange.MONTH, GraphRange.YEAR), GraphRange.available(sensor))
    }

    @Test
    fun anUnknownSensorHasNoRanges() {
        assertEquals(emptyList<GraphRange>(), GraphRange.available(null))
        assertEquals(emptyList<GraphRange>(), GraphRange.available("nope"))
    }

    @Test
    fun theTypeComesFromTheSparkSensor() {
        for (sensor in listOf("temp", "counter", "Percentage", "rain", "wind", "uv")) assertEquals(sensor, GraphRange.typeFor(sensor))
        assertNull(GraphRange.typeFor("nope"))
        assertNull(GraphRange.typeFor(null))
    }

    @Test
    fun requestCarriesIdxRangeAndType() {
        assertEquals(GraphRequest(5, "month", "counter"), GraphRange.request(SparkKey(5, "counter"), GraphRange.MONTH))
        assertEquals(GraphRequest(5, "week", "rain"), GraphRange.request(SparkKey(5, "rain"), GraphRange.WEEK))
    }

    @Test
    fun noGraphWithoutASparkKey() {
        assertNull(GraphRange.request(null, GraphRange.DAY))
        assertNull(GraphRange.request(SparkKey(5, "nope"), GraphRange.DAY))
        // a range the sensor does not offer is not requested
        assertNull(GraphRange.request(SparkKey(5, "temp"), GraphRange.WEEK))
    }

    @Test
    fun aSavedRangeThatIsUnavailableFallsBackToDay() {
        assertEquals(GraphRange.WEEK, GraphRange.resolve("week", "counter"))
        assertEquals(GraphRange.DAY, GraphRange.resolve("week", "temp"))
        assertEquals(GraphRange.YEAR, GraphRange.resolve("year", "temp"))
        assertEquals(GraphRange.DAY, GraphRange.resolve("decade", "temp"))
        assertEquals(GraphRange.DAY, GraphRange.resolve(null, "temp"))
        assertEquals(GraphRange.DAY, GraphRange.resolve("year", null))
    }

    @Test
    fun tempFieldsPerRange() {
        assertEquals(TempFields("te", null, null, listOf("se", "hu", "ba")), GraphRange.DAY.tempFields)
        for (r in listOf(GraphRange.WEEK, GraphRange.MONTH, GraphRange.YEAR))
            assertEquals(r.name, TempFields("ta", "tm", "te", listOf("se", "hu", "ba")), r.tempFields)
    }

    @Test
    fun bucketSizeGrowsWithTheRange() {
        assertEquals(SparkMath.BUCKET_MS, GraphRange.DAY.bucketMs)
        val sizes = GraphRange.entries.map { it.bucketMs }
        assertEquals(sizes.sorted(), sizes)
        assertEquals(sizes.distinct(), sizes)
    }
}
