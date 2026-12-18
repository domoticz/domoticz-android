package nl.hnogames.domoticz.ui.graph

import nl.hnogames.domoticz.ui.device.detail.GraphKey
import nl.hnogames.domoticz.ui.device.detail.GraphRange
import nl.hnogames.domoticz.ui.device.detail.GraphState
import nl.hnogames.domoticz.ui.device.detail.GraphStats
import nl.hnogames.domoticz.ui.device.range.RangeStop
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class GraphScreenModelTest {
    private fun ready(name: String) =
        GraphState.Ready(emptyList(), GraphStats(Float.NaN, Float.NaN, Float.NaN, false), null, GraphFixtures.rows(name))

    private fun key(range: GraphRange, sensor: String = "temp", custom: String? = null) = GraphKey("srv", 1, sensor, range, custom)

    private fun GraphScreenState.chart() = (this as GraphScreenState.Ready).state

    private val tempDay = ready("temp_day.json")

    @Test
    fun passThroughStates() {
        val m = GraphScreenModel("temp", "C")
        val k = key(GraphRange.DAY)
        assertEquals(GraphScreenState.Loading, m.update(k, ScreenRange.DAY, GraphState.Loading))
        assertEquals(GraphScreenState.Empty, m.update(k, ScreenRange.DAY, GraphState.Empty))
        assertEquals(GraphScreenState.Error(false, 0L), m.update(k, ScreenRange.DAY, GraphState.Error))
        assertEquals(GraphScreenState.Error(true, 5000L), m.update(k, ScreenRange.DAY, GraphState.Paused, 5000L))
    }

    @Test
    fun readyMapsAndFillsUnits() {
        val m = GraphScreenModel("temp", "C")
        val out = m.update(key(GraphRange.DAY), ScreenRange.DAY, tempDay) as GraphScreenState.Ready
        assertEquals(GraphRange.DAY, out.range)
        assertEquals(listOf("temp", "setpoint", "humidity", "barometer"), out.state.series.map { it.id })
        assertEquals("°C", out.state.series[0].unit)
    }

    @Test
    fun emptyWhenNoSeriesHasTwoPoints() {
        val m = GraphScreenModel("temp", "C")
        val one = GraphState.Ready(emptyList(), GraphStats(0f, 0f, 0f, false), null, listOf(GraphFixtures.row("2026-03-10 10:00", "te" to "20")))
        assertEquals(GraphScreenState.Empty, m.update(key(GraphRange.DAY), ScreenRange.DAY, one))
        val none = GraphState.Ready(emptyList(), GraphStats(0f, 0f, 0f, false), null, listOf(GraphFixtures.row("2026-03-10 10:00", "zz" to "20")))
        assertEquals(GraphScreenState.Empty, m.update(key(GraphRange.DAY), ScreenRange.DAY, none))
    }

    @Test
    fun thirdUnitStartsUnchecked() {
        val m = GraphScreenModel("temp", "C")
        val c = m.update(key(GraphRange.DAY), ScreenRange.DAY, tempDay).chart()
        assertEquals(setOf("temp", "setpoint", "humidity"), c.visible)
        assertTrue("barometer" !in c.visible)
        // checking it makes it visible but without an axis
        assertTrue(m.toggle("barometer"))
        val c2 = m.update(key(GraphRange.DAY), ScreenRange.DAY, tempDay).chart()
        assertTrue("barometer" in c2.visible)
        assertEquals(AxisSide.DISABLED, c2.assignment.sides["barometer"])
    }

    @Test
    fun lastVisibleCannotBeHidden() {
        val m = GraphScreenModel("temp", "C")
        m.update(key(GraphRange.DAY), ScreenRange.DAY, tempDay)
        assertTrue(m.toggle("setpoint"))
        assertTrue(m.toggle("humidity"))
        assertFalse(m.toggle("temp"))
        assertFalse(m.toggle("nope"))
        val c = m.update(key(GraphRange.DAY), ScreenRange.DAY, tempDay).chart()
        assertEquals(setOf("temp"), c.visible)
        assertTrue(m.toggle("humidity"))
    }

    @Test
    fun hiddenKeptAcrossRanges() {
        val m = GraphScreenModel("temp", "C")
        m.update(key(GraphRange.DAY), ScreenRange.DAY, tempDay)
        assertTrue(m.toggle("humidity"))
        val month = m.update(key(GraphRange.MONTH), ScreenRange.MONTH, ready("temp_month.json")).chart()
        assertTrue("humidity" !in month.visible)
        assertTrue("temp" in month.visible)
    }

    @Test
    fun memoisedPerKey() {
        val m = GraphScreenModel("temp", "C")
        val k = key(GraphRange.DAY)
        val a = m.update(k, ScreenRange.DAY, tempDay).chart().series
        val b = m.update(k, ScreenRange.DAY, tempDay).chart().series
        assertSame(a[0], b[0])
        // another store result for the key maps again
        val c = m.update(k, ScreenRange.DAY, ready("temp_day.json")).chart().series
        assertTrue(a[0] !== c[0])
    }

    @Test
    fun deviceUnitsRemap() {
        val m = GraphScreenModel("counter", null)
        val k = key(GraphRange.DAY, "counter")
        val data = ready("counter_day.json")
        val before = m.update(k, ScreenRange.DAY, data).chart().series.first { it.id == "value" }
        assertEquals("kWh", before.unit)
        m.setDevice(JSONObject("""{"CounterToday":"1.2 m3"}"""))
        val after = m.update(k, ScreenRange.DAY, data).chart().series.first { it.id == "value" }
        assertEquals("m3", after.unit)
    }

    @Test
    fun viewportKeptForSameKeyFreshForNew() {
        val m = GraphScreenModel("temp", "C")
        val k = key(GraphRange.DAY)
        val first = m.update(k, ScreenRange.DAY, tempDay).chart().viewport
        assertFalse(first.isZoomed)
        val zoomed = first.pinch((first.start + first.end) / 2, 2.0)
        assertTrue(zoomed.isZoomed)
        m.setViewport(zoomed)
        val same = m.update(k, ScreenRange.DAY, ready("temp_day.json")).chart().viewport
        assertEquals(zoomed.start, same.start)
        assertEquals(zoomed.end, same.end)
        val other = m.update(key(GraphRange.MONTH), ScreenRange.MONTH, ready("temp_month.json")).chart().viewport
        assertFalse(other.isZoomed)
        // back to day: fresh again
        assertFalse(m.update(k, ScreenRange.DAY, tempDay).chart().viewport.isZoomed)
    }

    @Test
    fun hourPresetIsLastHourOfDay() {
        val m = GraphScreenModel("counter", null)
        // a day of 5 minute points
        val rows = (0 until 288).map { i ->
            val min = i * 5
            GraphFixtures.row("2026-03-10 %02d:%02d".format(min / 60, min % 60), "v" to "$i")
        }
        val data = GraphState.Ready(emptyList(), GraphStats(0f, 0f, 0f, false), null, rows)
        val k = key(GraphRange.DAY, "counter")
        val hour = m.update(k, ScreenRange.HOUR, data).chart().viewport
        assertEquals(ScreenRange.HOUR_MS, hour.span)
        assertEquals(hour.dataEnd, hour.end)
        // the same key as DAY is another screen range: all data
        val day = m.update(k, ScreenRange.DAY, data).chart().viewport
        assertFalse(day.isZoomed)
    }

    @Test
    fun statsOfFirstDrawnInWindow() {
        val m = GraphScreenModel("temp", "C")
        val r = m.update(key(GraphRange.DAY), ScreenRange.DAY, tempDay) as GraphScreenState.Ready
        val all = m.stats(r, r.state.viewport)!!
        assertEquals(18.2, all.min, 0.0)
        assertEquals(23.1, all.max, 0.0)
        assertEquals(23.1, all.last, 0.0)
        assertEquals(3, all.count)
        val tiny = Viewport(r.state.viewport.dataStart, r.state.viewport.dataEnd, 1L, r.state.viewport.dataStart, r.state.viewport.dataStart + 1)
        assertEquals(1, m.stats(r, tiny)!!.count)
    }

    @Test
    fun thresholdAndBandsInState() {
        val m = GraphScreenModel("temp", "C")
        m.threshold = 0.0
        m.setBands(listOf(RangeStop(0.0, 10.0, 0xFF00FF00.toInt())), "hum")
        val c = m.update(key(GraphRange.DAY), ScreenRange.DAY, tempDay).chart()
        assertEquals(0.0, c.threshold!!.value, 0.0)
        assertEquals(AxisSide.LEFT, c.threshold.side)
        assertEquals(AxisSide.RIGHT, c.rangeBands!!.side)
        assertTrue(m.toggle("humidity"))
        assertNull(m.update(key(GraphRange.DAY), ScreenRange.DAY, tempDay).chart().rangeBands)
        m.threshold = null
        assertNull(m.update(key(GraphRange.DAY), ScreenRange.DAY, tempDay).chart().threshold)
        assertNotNull(c)
    }
}
