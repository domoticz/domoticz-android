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
        assertEquals(listOf(CompareMetric.TEMPERATURE, CompareMetric.HUMIDITY, CompareMetric.SETPOINT), CompareMath.available(devices))
        assertEquals(emptyList<CompareMetric>(), CompareMath.available(emptyList()))
    }

    @Test
    fun devicesWithoutTheMetricAreSkipped() {
        val temp = CompareMath.build(devices, CompareMetric.TEMPERATURE)!!
        assertEquals(listOf("Kitchen", "Hall"), temp.lines.map { it.name })
        val hum = CompareMath.build(devices, CompareMetric.HUMIDITY)!!
        assertEquals(listOf("Kitchen", "Cellar"), hum.lines.map { it.name })
        assertEquals("%", hum.unit)
        assertEquals(listOf("Hall"), CompareMath.build(devices, CompareMetric.SETPOINT)!!.lines.map { it.name })
    }

    @Test
    fun noDeviceHasTheMetric() {
        assertNull(CompareMath.build(devices, CompareMetric.BAROMETER)) // Hall's barometer series has no points
        assertNull(CompareMath.build(emptyList(), CompareMetric.TEMPERATURE))
    }

    @Test
    fun colourIndexFollowsTheDeviceOrderNotTheLine() {
        val temp = CompareMath.build(devices, CompareMetric.TEMPERATURE)!!
        assertEquals(listOf(0, 2), temp.lines.map { it.colorIndex })
        val hum = CompareMath.build(devices, CompareMetric.HUMIDITY)!!
        assertEquals(listOf(0, 1), hum.lines.map { it.colorIndex })
        // the same device list again gives the same colours
        assertEquals(temp.lines.map { it.colorIndex }, CompareMath.build(devices, CompareMetric.TEMPERATURE)!!.lines.map { it.colorIndex })
        assertSame(kitchen.series[0], temp.lines[0].series)
    }

    @Test
    fun unionBoundsIncludeTheBand() {
        val temp = CompareMath.build(devices, CompareMetric.TEMPERATURE)!!
        assertEquals(50L, temp.tMin)
        assertEquals(300L, temp.tMax)
        assertEquals(15.0, temp.vMin!!, 0.0) // Hall's band minimum
        assertEquals(25.0, temp.vMax!!, 0.0)
        val hum = CompareMath.build(devices, CompareMetric.HUMIDITY)!!
        assertEquals(100L, hum.tMin)
        assertEquals(350L, hum.tMax)
        assertEquals(40.0, hum.vMin!!, 0.0)
        assertEquals(75.0, hum.vMax!!, 0.0)
    }
}
