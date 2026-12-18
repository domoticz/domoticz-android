package nl.hnogames.domoticz.ui.graph

import nl.hnogames.domoticz.ui.device.detail.GraphKey
import nl.hnogames.domoticz.ui.device.detail.GraphRange
import nl.hnogames.domoticz.ui.device.detail.GraphState
import nl.hnogames.domoticz.ui.device.detail.GraphStats
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompareScreenModelTest {
    private fun ready(vararg rows: nl.hnogames.domoticz.ui.device.spark.RawPoint) =
        GraphState.Ready(emptyList(), GraphStats(Float.NaN, Float.NaN, Float.NaN, false), null, rows.toList())

    private val tempAndHum = ready(
        GraphFixtures.row("2026-03-10 10:00", "te" to "20", "hu" to "50"),
        GraphFixtures.row("2026-03-10 11:00", "te" to "21", "hu" to "52")
    )
    private val humOnly = ready(
        GraphFixtures.row("2026-03-10 10:00", "hu" to "60"),
        GraphFixtures.row("2026-03-10 11:00", "hu" to "61")
    )

    private fun entry(idx: Int, state: GraphState, sensor: String = "temp", left: Long = 0L) =
        CompareEntry(idx, "Dev $idx", GraphKey("srv", idx, sensor, GraphRange.DAY), state, left)

    private fun model() = CompareScreenModel("temp", "C")

    private fun CompareResult.chart() = (content as GraphScreenState.Ready).state

    @Test
    fun lineIdsAreDeviceIdsAndNamesComeAlong() {
        val r = model().update(ScreenRange.DAY, listOf(entry(5, tempAndHum), entry(7, tempAndHum)))
        assertEquals(listOf("dev:5", "dev:7"), r.chart().series.map { it.id })
        assertEquals(mapOf("dev:5" to "Dev 5", "dev:7" to "Dev 7"), r.names)
        assertEquals(listOf("temp", "humidity"), r.metrics)
        assertEquals("temp", r.metric)
        assertEquals(setOf("dev:5", "dev:7"), r.chart().visible)
    }

    @Test
    fun coloursStayWithTheDeviceWhenTheMetricChanges() {
        val m = model()
        val entries = listOf(entry(1, tempAndHum), entry(2, humOnly), entry(3, tempAndHum))
        val temp = m.update(ScreenRange.DAY, entries)
        assertEquals(listOf("dev:1", "dev:3"), temp.chart().series.map { it.id })
        assertEquals(mapOf("dev:1" to 0, "dev:2" to 1, "dev:3" to 2), temp.chart().colorSlots)
        assertTrue(m.selectMetric("humidity"))
        val hum = m.update(ScreenRange.DAY, entries)
        assertEquals(listOf("dev:1", "dev:2", "dev:3"), hum.chart().series.map { it.id })
        assertEquals(temp.chart().colorSlots, hum.chart().colorSlots)
        assertEquals(listOf(0, 1, 2), hum.devices.map { it.slot })
        assertEquals(listOf(0, 1, 2), temp.devices.map { it.slot })
        assertFalse(m.selectMetric("barometer"))
        assertEquals(CompareStatus.NO_METRIC, temp.devices[1].status)
    }

    @Test
    fun theChoiceOfMetricIsKeptWhileItIsOnOffer() {
        val m = model()
        m.update(ScreenRange.DAY, listOf(entry(1, tempAndHum)))
        m.selectMetric("humidity")
        assertEquals("humidity", m.update(ScreenRange.DAY, listOf(entry(1, tempAndHum), entry(2, humOnly))).metric)
        // only a device with no humidity: back to the first, and the choice returns with the data
        assertEquals("temp", m.update(ScreenRange.DAY, listOf(entry(1, ready(GraphFixtures.row("2026-03-10 10:00", "te" to "1"), GraphFixtures.row("2026-03-10 11:00", "te" to "2"))))).metric)
        assertEquals("humidity", m.update(ScreenRange.DAY, listOf(entry(1, tempAndHum))).metric)
    }

    @Test
    fun aLineInAnotherUnitIsLeftOutAndReported() {
        val m = CompareScreenModel("counter", "C")
        m.setDevice(1, JSONObject("""{"Counter":"1.5 kWh"}"""))
        m.setDevice(2, JSONObject("""{"Counter":"3 m3"}"""))
        val rows = ready(GraphFixtures.row("2026-03-10 10:00", "c" to "1"), GraphFixtures.row("2026-03-10 11:00", "c" to "2"))
        val r = m.update(ScreenRange.DAY, listOf(entry(1, rows, "counter"), entry(2, rows, "counter")))
        assertEquals(listOf("dev:1"), r.chart().series.map { it.id })
        assertEquals(1, r.skipped)
        assertEquals(listOf(CompareStatus.READY, CompareStatus.UNIT_MISMATCH), r.devices.map { it.status })
    }

    @Test
    fun oneFailureDoesNotBlankTheChart() {
        val r = model().update(ScreenRange.DAY, listOf(entry(1, tempAndHum), entry(2, GraphState.Error), entry(3, GraphState.Paused), entry(4, GraphState.Loading), entry(5, GraphState.Empty)))
        assertTrue(r.content is GraphScreenState.Ready)
        assertEquals(
            listOf(CompareStatus.READY, CompareStatus.ERROR, CompareStatus.PAUSED, CompareStatus.LOADING, CompareStatus.EMPTY),
            r.devices.map { it.status }
        )
        assertEquals(listOf("dev:1"), r.chart().series.map { it.id })
    }

    @Test
    fun withoutAnyLineEmptyAndErrorStatesDecideTheScreen() {
        val m = model()
        assertEquals(GraphScreenState.Empty, m.update(ScreenRange.DAY, listOf(entry(1, GraphState.Empty), entry(2, GraphState.Empty))).content)
        assertEquals(GraphScreenState.Loading, m.update(ScreenRange.DAY, listOf(entry(1, GraphState.Empty), entry(2, GraphState.Loading))).content)
        assertEquals(GraphScreenState.Loading, m.update(ScreenRange.DAY, emptyList()).content)
        // empty next to a failure: the failure is what the user can act on
        assertEquals(GraphScreenState.Error(false, 0L), m.update(ScreenRange.DAY, listOf(entry(1, GraphState.Empty), entry(2, GraphState.Error))).content)
        assertEquals(GraphScreenState.Error(false, 0L), m.update(ScreenRange.DAY, listOf(entry(1, GraphState.Paused, left = 9L), entry(2, GraphState.Error))).content)
        assertEquals(
            GraphScreenState.Error(true, 9000L),
            m.update(ScreenRange.DAY, listOf(entry(1, GraphState.Paused, left = 4000L), entry(2, GraphState.Empty), entry(3, GraphState.Paused, left = 9000L))).content
        )
        // a device that is ready but has a single point is empty
        val one = ready(GraphFixtures.row("2026-03-10 10:00", "te" to "20"))
        assertEquals(GraphScreenState.Empty, m.update(ScreenRange.DAY, listOf(entry(1, one))).content)
    }

    @Test
    fun theLastVisibleDeviceStays() {
        val m = model()
        val entries = listOf(entry(1, tempAndHum), entry(2, tempAndHum), entry(3, tempAndHum))
        m.update(ScreenRange.DAY, entries)
        assertTrue(m.toggleDevice(1))
        assertTrue(m.toggleDevice(2))
        assertFalse(m.toggleDevice(3))
        assertFalse(m.toggleDevice(99))
        val r = m.update(ScreenRange.DAY, entries)
        assertEquals(setOf("dev:3"), r.chart().visible)
        assertEquals(listOf(false, false, true), r.devices.map { it.visible })
        assertEquals(3, r.chart().series.size) // hidden lines stay in the series, as on the single screen
        assertTrue(m.toggleDevice(1))
        assertEquals(setOf("dev:1", "dev:3"), m.update(ScreenRange.DAY, entries).chart().visible)
    }

    @Test
    fun aDeviceThatIsNotDrawnDoesNotCountAsVisible() {
        val m = model()
        val entries = listOf(entry(1, tempAndHum), entry(2, GraphState.Error))
        m.update(ScreenRange.DAY, entries)
        assertFalse(m.toggleDevice(1)) // the only drawn line stays
        assertEquals(listOf(true, true), m.update(ScreenRange.DAY, entries).devices.map { it.visible })
        assertTrue(m.toggleDevice(2)) // hiding one that is not drawn changes nothing on the chart
    }

    @Test
    fun aDeviceLeftOutOfTheSelectionLosesItsHiddenFlag() {
        val m = model()
        m.update(ScreenRange.DAY, listOf(entry(1, tempAndHum), entry(2, tempAndHum)))
        assertTrue(m.toggleDevice(2))
        m.update(ScreenRange.DAY, listOf(entry(1, tempAndHum)))
        val r = m.update(ScreenRange.DAY, listOf(entry(1, tempAndHum), entry(2, tempAndHum)))
        assertEquals(listOf(true, true), r.devices.map { it.visible })
    }

    @Test
    fun theWindowIsKeptForTheSameRangeAndStartsFreshForAnother() {
        val m = model()
        val entries = listOf(entry(1, tempAndHum))
        val first = m.update(ScreenRange.DAY, entries).chart().viewport
        val zoomed = first.pinch(first.start + 1, 2.0)
        m.setViewport(zoomed)
        m.update(ScreenRange.DAY, entries)
        assertEquals(zoomed.start, m.viewport!!.start)
        m.update(ScreenRange.WEEK, entries)
        assertFalse(m.viewport!!.isZoomed)
    }

    @Test
    fun hourStartsAtTheLastHour() {
        val chart = model().update(ScreenRange.HOUR, listOf(entry(1, tempAndHum))).chart()
        assertEquals(chart.viewport.dataEnd - ScreenRange.HOUR_MS, chart.viewport.start)
    }
}
