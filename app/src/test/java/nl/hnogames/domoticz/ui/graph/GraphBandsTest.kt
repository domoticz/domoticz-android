package nl.hnogames.domoticz.ui.graph

import nl.hnogames.domoticz.ui.device.range.RangeStop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class GraphBandsTest {
    private val stops = listOf(RangeStop(0.0, 10.0, 0xFF00FF00.toInt()))

    private fun s(id: String, unit: String, hint: AxisHint = AxisHint.LEFT) =
        ChartSeries(id, unit, hint, SeriesStyle.LINE, longArrayOf(0, 1), doubleArrayOf(1.0, 2.0))

    private val temp = listOf(s("temp", "°C"), s("setpoint", "°C"), s("humidity", "%", AxisHint.RIGHT), s("barometer", "hPa", AxisHint.RIGHT))

    private fun bands(key: String?, series: List<ChartSeries>, visible: Set<String>) =
        GraphBands.of(stops, key, series, visible, AxisAssign.assign(series, visible))

    @Test
    fun keyMapsToSeries() {
        assertEquals("temp", GraphBands.seriesFor("temp"))
        assertEquals("humidity", GraphBands.seriesFor("hum"))
        assertEquals("barometer", GraphBands.seriesFor("baro"))
        assertEquals("speed", GraphBands.seriesFor("speed"))
        assertEquals("rain", GraphBands.seriesFor("rain"))
        assertEquals("uv", GraphBands.seriesFor("uvi"))
        assertNull(GraphBands.seriesFor("data"))
        assertNull(GraphBands.seriesFor(null))
    }

    @Test
    fun sideFromAssignment() {
        val all = setOf("temp", "humidity")
        assertEquals(AxisSide.LEFT, bands("temp", temp, all)!!.side)
        assertEquals(AxisSide.RIGHT, bands("hum", temp, all)!!.side)
        // hiding temp moves humidity to the left axis
        assertEquals(AxisSide.LEFT, bands("hum", temp, setOf("humidity"))!!.side)
    }

    @Test
    fun unknownKeyUsesFirstSeries() {
        val series = listOf(s("value", "kWh"), s("usage", "W"))
        assertEquals(AxisSide.LEFT, bands("data", series, setOf("value", "usage"))!!.side)
        assertEquals(AxisSide.LEFT, bands(null, series, setOf("value", "usage"))!!.side)
        assertNull(bands("data", series, setOf("usage"))) // the first series is hidden
    }

    @Test
    fun noBands() {
        assertNull(bands("temp", temp, setOf("humidity")))      // hidden
        assertNull(bands("baro", temp, setOf("temp", "humidity", "barometer"))) // third unit: disabled
        assertNull(bands("rain", temp, setOf("temp")))          // no such series
        assertNull(GraphBands.of(emptyList(), "temp", temp, setOf("temp"), AxisAssign.assign(temp, setOf("temp"))))
        assertNull(bands(null, emptyList(), emptySet()))
        assertNotNull(bands("temp", temp, setOf("temp")))
    }
}
