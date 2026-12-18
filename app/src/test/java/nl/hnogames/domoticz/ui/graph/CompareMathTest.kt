package nl.hnogames.domoticz.ui.graph

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class CompareMathTest {
    private fun s(id: String, unit: String, t: LongArray, v: DoubleArray, lo: DoubleArray? = null, hi: DoubleArray? = null) =
        ChartSeries(id, unit, AxisHint.LEFT, SeriesStyle.LINE, t, v, lo, hi)

    private val kitchen = CompareDevice(
        "1", "Kitchen",
        listOf(s("temp", "°C", longArrayOf(100, 200, 300), doubleArrayOf(18.0, 20.0, 19.0)), s("humidity", "%", longArrayOf(100, 200), doubleArrayOf(40.0, 50.0)))
    )
    private val cellar = CompareDevice("2", "Cellar", listOf(s("humidity", "%", longArrayOf(150, 250, 350), doubleArrayOf(70.0, 75.0, 72.0))))
    private val hall = CompareDevice(
        "3", "Hall",
        listOf(
            s("temp", "°C", longArrayOf(50, 250), doubleArrayOf(17.0, 22.0), doubleArrayOf(15.0, 21.0), doubleArrayOf(19.0, 25.0)),
            s("setpoint", "°C", longArrayOf(50, 250), doubleArrayOf(20.0, 20.0)),
            s("barometer", "hPa", LongArray(0), DoubleArray(0))
        )
    )
    private val devices = listOf(kitchen, cellar, hall)

    @Test
    fun metricsThatSomeDeviceHas() {
        assertEquals(listOf("temp", "setpoint", "humidity"), CompareMath.available(devices))
        assertEquals(emptyList<String>(), CompareMath.available(emptyList()))
    }

    @Test
    fun devicesWithoutTheMetricAreSkipped() {
        val temp = CompareMath.build(devices, "temp")!!
        assertEquals(listOf("Kitchen", "Hall"), temp.lines.map { it.name })
        val hum = CompareMath.build(devices, "humidity")!!
        assertEquals(listOf("Kitchen", "Cellar"), hum.lines.map { it.name })
        assertEquals("%", hum.unit)
        assertEquals(listOf("Hall"), CompareMath.build(devices, "setpoint")!!.lines.map { it.name })
    }

    @Test
    fun noDeviceHasTheMetric() {
        assertNull(CompareMath.build(devices, "barometer")) // Hall's barometer series has no points
        assertNull(CompareMath.build(emptyList(), "temp"))
    }

    @Test
    fun colourIndexFollowsTheDeviceOrderNotTheLine() {
        val temp = CompareMath.build(devices, "temp")!!
        assertEquals(listOf(0, 2), temp.lines.map { it.colorIndex })
        val hum = CompareMath.build(devices, "humidity")!!
        assertEquals(listOf(0, 1), hum.lines.map { it.colorIndex })
        // the same device list again gives the same colours
        assertEquals(temp.lines.map { it.colorIndex }, CompareMath.build(devices, "temp")!!.lines.map { it.colorIndex })
        assertSame(kitchen.series[0], temp.lines[0].series)
    }

    @Test
    fun unionBoundsIncludeTheBand() {
        val temp = CompareMath.build(devices, "temp")!!
        assertEquals(50L, temp.tMin)
        assertEquals(300L, temp.tMax)
        assertEquals(15.0, temp.vMin!!, 0.0) // Hall's band minimum
        assertEquals(25.0, temp.vMax!!, 0.0)
        val hum = CompareMath.build(devices, "humidity")!!
        assertEquals(100L, hum.tMin)
        assertEquals(350L, hum.tMax)
        assertEquals(40.0, hum.vMin!!, 0.0)
        assertEquals(75.0, hum.vMax!!, 0.0)
    }

    @Test
    fun aLineInAnotherUnitIsSkippedAndCounted() {
        val a = CompareDevice("dev:1", "A", listOf(s("temp", "°C", longArrayOf(1, 2), doubleArrayOf(1.0, 2.0))))
        val b = CompareDevice("dev:2", "B", listOf(s("temp", "°F", longArrayOf(1, 2), doubleArrayOf(70.0, 71.0))))
        val c = CompareDevice("dev:3", "C", listOf(s("temp", "°C", longArrayOf(1, 2), doubleArrayOf(3.0, 4.0))))
        val set = CompareMath.build(listOf(a, b, c), "temp")!!
        assertEquals(listOf("A", "C"), set.lines.map { it.name })
        assertEquals(listOf("dev:2"), set.skippedKeys)
        assertEquals(1, set.skipped)
        assertEquals(listOf(0, 2), set.lines.map { it.colorIndex })
        assertEquals(1.0, set.vMin!!, 0.0) // the skipped line does not count in the bounds
        assertEquals(4.0, set.vMax!!, 0.0)
        // the first line sets the unit
        val flipped = CompareMath.build(listOf(b, a, c), "temp")!!
        assertEquals(listOf("B"), flipped.lines.map { it.name })
        assertEquals(2, flipped.skipped)
    }

    @Test
    fun metricsFollowTheMapperOrderForAnySensor() {
        val d = CompareDevice(
            "dev:1", "Meter",
            listOf(s("usage", "W", longArrayOf(1, 2), doubleArrayOf(1.0, 2.0)), s("counter", "kWh", longArrayOf(1, 2), doubleArrayOf(1.0, 2.0)))
        )
        assertEquals(listOf("counter", "usage"), CompareMath.available(listOf(d)))
    }

    @Test
    fun mapperIdsAreInMapperOrder() {
        val out = SeriesMapper.map(GraphFixtures.rows("temp_day.json"), "temp", nl.hnogames.domoticz.ui.device.detail.GraphRange.DAY, "C").map { it.id }
        assertEquals(SeriesMapper.IDS.filter { it in out }, out)
    }
}
