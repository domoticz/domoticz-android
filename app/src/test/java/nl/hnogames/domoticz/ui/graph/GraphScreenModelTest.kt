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
    }

    private val dayOfFiveMinutes = GraphState.Ready(
        emptyList(), GraphStats(0f, 0f, 0f, false), null,
        (0 until 288).map { i ->
            val min = i * 5
            GraphFixtures.row("2026-03-10 %02d:%02d".format(min / 60, min % 60), "v" to "$i")
        }
    )

    @Test
    fun hourDayHourGivesFreshWindow() {
        val m = GraphScreenModel("counter", null)
        val k = key(GraphRange.DAY, "counter")
        val hour = m.update(k, ScreenRange.HOUR, dayOfFiveMinutes).chart().viewport
        val zoomed = hour.panBy(-ScreenRange.HOUR_MS / 2)
        m.setViewport(zoomed)
        val day = m.update(k, ScreenRange.DAY, dayOfFiveMinutes).chart().viewport
        assertFalse(day.isZoomed)
        m.setViewport(day.pinch((day.start + day.end) / 2, 2.0))
        val again = m.update(k, ScreenRange.HOUR, dayOfFiveMinutes).chart().viewport
        assertEquals(ScreenRange.HOUR_MS, again.span)
        assertEquals(again.dataEnd, again.end)
    }

    @Test
    fun anotherRangeInAnyStateDropsTheWindow() {
        val m = GraphScreenModel("temp", "C")
        val k = key(GraphRange.DAY)
        val first = m.update(k, ScreenRange.DAY, tempDay).chart().viewport
        m.setViewport(first.pinch((first.start + first.end) / 2, 2.0))
        // the month is still loading when the user goes back: the zoom of the day is stale
        assertEquals(GraphScreenState.Loading, m.update(key(GraphRange.MONTH), ScreenRange.MONTH, GraphState.Loading))
        assertNull(m.viewport)
        assertFalse(m.update(k, ScreenRange.DAY, tempDay).chart().viewport.isZoomed)
    }

    @Test
    fun viewportKeptAcrossErrorAndReady() {
        val m = GraphScreenModel("temp", "C")
        val k = key(GraphRange.DAY)
        val first = m.update(k, ScreenRange.DAY, tempDay).chart().viewport
        val zoomed = first.pinch((first.start + first.end) / 2, 2.0)
        m.setViewport(zoomed)
        assertEquals(GraphScreenState.Error(false, 0L), m.update(k, ScreenRange.DAY, GraphState.Error))
        assertEquals(zoomed.start, m.viewport!!.start)
        val back = m.update(k, ScreenRange.DAY, ready("temp_day.json")).chart().viewport
        assertEquals(zoomed.start, back.start)
        assertEquals(zoomed.end, back.end)
    }

    @Test
    fun toggleBeforeAnyDataChangesNothing() {
        val m = GraphScreenModel("temp", "C")
        assertFalse(m.toggle("temp"))
        assertTrue(m.seriesIds.isEmpty())
        assertTrue(m.visible.isEmpty())
        val c = m.update(key(GraphRange.DAY), ScreenRange.DAY, tempDay).chart()
        assertTrue("temp" in c.visible)
    }

    @Test
    fun emptyAfterReady() {
        val m = GraphScreenModel("temp", "C")
        val k = key(GraphRange.DAY)
        m.update(k, ScreenRange.DAY, tempDay).chart()
        assertEquals(GraphScreenState.Empty, m.update(k, ScreenRange.DAY, GraphState.Empty))
        // data again: a chart again
        assertTrue(m.update(k, ScreenRange.DAY, tempDay) is GraphScreenState.Ready)
    }

    @Test
    fun windUnitFromServerOrDefault() {
        val rows = GraphState.Ready(
            emptyList(), GraphStats(0f, 0f, 0f, false), null,
            listOf(
                GraphFixtures.row("2026-03-10 10:00", "sp" to "3.5", "di" to "90"),
                GraphFixtures.row("2026-03-10 10:05", "sp" to "4.5", "di" to "100")
            )
        )
        val k = key(GraphRange.DAY, "wind")
        fun speedUnit(m: GraphScreenModel) = (m.update(k, ScreenRange.DAY, rows) as GraphScreenState.Ready).state.series.first { it.id == "speed" }.unit
        assertEquals("km/h", speedUnit(GraphScreenModel("wind", "C", windSign = "km/h")))
        assertEquals("m/s", speedUnit(GraphScreenModel("wind", "C")))
    }

    private val lyKey = key(GraphRange.MONTH, custom = "2025-03-01T2025-03-31")

    @Test
    fun lastYearOfferedForWeekMonthYearAndLongCustom() {
        assertFalse(GraphScreenModel.lastYearOffered(ScreenRange.HOUR, null))
        assertFalse(GraphScreenModel.lastYearOffered(ScreenRange.DAY, null))
        assertTrue(GraphScreenModel.lastYearOffered(ScreenRange.WEEK, null))
        assertTrue(GraphScreenModel.lastYearOffered(ScreenRange.MONTH, null))
        assertTrue(GraphScreenModel.lastYearOffered(ScreenRange.YEAR, null))
        assertTrue(GraphScreenModel.lastYearOffered(ScreenRange.CUSTOM, "2026-03-01T2026-03-09"))
        assertTrue(GraphScreenModel.lastYearOffered(ScreenRange.CUSTOM, "2026-03-01T2026-03-03"))
        assertFalse(GraphScreenModel.lastYearOffered(ScreenRange.CUSTOM, "2026-03-01T2026-03-02"))
        assertFalse(GraphScreenModel.lastYearOffered(ScreenRange.CUSTOM, "2026-03-01T2026-03-01"))
        assertFalse(GraphScreenModel.lastYearOffered(ScreenRange.CUSTOM, null))
    }

    @Test
    fun lastYearSeriesBecomeShiftedOverlays() {
        val m = GraphScreenModel("temp", "C")
        val k = key(GraphRange.MONTH)
        val month = ready("temp_month.json")
        val c = m.update(k, ScreenRange.MONTH, month, 0L, month, lyKey).chart()
        val main = c.series
        assertEquals(main.filter { it.size >= 2 }.map { it.id + "_ly" }, c.lastYear.map { it.id })
        for (o in c.lastYear) {
            assertTrue(o.overlay)
            val base = main.first { it.id == o.baseId }
            assertEquals(LastYear.shift(base.t[0]), o.t[0])
            assertEquals(base.v[0], o.v[0], 0.0)
        }
        // the overlays are not series: no stats, no axis assignment of their own
        assertTrue(c.drawn.none { it.overlay })
        assertTrue(c.assignment.sides.keys.none { it.endsWith("_ly") })
        val r = m.update(k, ScreenRange.MONTH, month, 0L, month, lyKey) as GraphScreenState.Ready
        assertTrue(m.stats(r, r.state.viewport)!!.count > 0)
    }

    @Test
    fun noOverlayUntilLastYearIsReady() {
        val m = GraphScreenModel("temp", "C")
        val k = key(GraphRange.MONTH)
        val month = ready("temp_month.json")
        assertTrue(m.update(k, ScreenRange.MONTH, month).chart().lastYear.isEmpty())
        for (ly in listOf(GraphState.Loading, GraphState.Empty, GraphState.Error, GraphState.Paused)) {
            assertTrue(m.update(k, ScreenRange.MONTH, month, 0L, ly, lyKey).chart().lastYear.isEmpty())
        }
        // a state without its key is not used
        assertTrue(m.update(k, ScreenRange.MONTH, month, 0L, month, null).chart().lastYear.isEmpty())
        // a failed last year never turns the main chart into an error
        assertTrue(m.update(k, ScreenRange.MONTH, month, 0L, GraphState.Error, lyKey) is GraphScreenState.Ready)
    }

    @Test
    fun overlayOfAHiddenBaseIsNotDrawn() {
        val m = GraphScreenModel("temp", "C")
        val k = key(GraphRange.MONTH)
        val data = GraphState.Ready(
            emptyList(), GraphStats(0f, 0f, 0f, false), null,
            (1..4).map { GraphFixtures.row("2026-03-0$it", "te" to "${10 + it}", "hu" to "${50 + it}") }
        )
        val before = m.update(k, ScreenRange.MONTH, data, 0L, data, lyKey).chart()
        assertEquals(setOf("temp", "humidity"), before.visible)
        val overlay = before.lastYear.first { it.baseId == "humidity" }
        assertNotNull(before.overlaySide(overlay))
        assertEquals(before.assignment.sides["humidity"], before.overlaySide(overlay))
        assertTrue(m.toggle("humidity"))
        val after = m.update(k, ScreenRange.MONTH, data, 0L, data, lyKey).chart()
        assertNull(after.overlaySide(after.lastYear.first { it.baseId == "humidity" }))
        assertNotNull(after.overlaySide(after.lastYear.first { it.baseId == "temp" }))
        // shown again: the line is back
        assertTrue(m.toggle("humidity"))
        val back = m.update(k, ScreenRange.MONTH, data, 0L, data, lyKey).chart()
        assertNotNull(back.overlaySide(back.lastYear.first { it.baseId == "humidity" }))
    }

    @Test
    fun overlayHasOnlyIdsOfTheMainSeries() {
        val m = GraphScreenModel("temp", "C")
        val k = key(GraphRange.DAY)
        val oneSeries = GraphState.Ready(
            emptyList(), GraphStats(0f, 0f, 0f, false), null,
            listOf(GraphFixtures.row("2026-03-10 10:00", "te" to "20"), GraphFixtures.row("2026-03-10 10:05", "te" to "21"))
        )
        val c = m.update(k, ScreenRange.WEEK, oneSeries, 0L, tempDay, lyKey).chart()
        assertEquals(listOf("temp_ly"), c.lastYear.map { it.id })
    }
}
