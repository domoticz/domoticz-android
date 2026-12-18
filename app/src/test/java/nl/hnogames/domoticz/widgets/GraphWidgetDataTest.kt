package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticz.ui.device.detail.GraphRange
import nl.hnogames.domoticz.ui.graph.GraphFixtures
import nl.hnogames.domoticz.ui.graph.SeriesMapper
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GraphWidgetDataTest {
    @Test fun temperatureRowsRoundTripThroughTheCache() {
        val rows = GraphFixtures.rows("temp_month.json")
        val spec = GraphWidgetSpec.of("temp", GraphRange.MONTH)!!
        val json = GraphWidgetData.cacheJson(rows, spec, "F", null)
        val back = GraphWidgetCache.decode(json)!!
        val expected = SeriesMapper.map(rows, "temp", GraphRange.MONTH, "F")
        assertEquals(GraphRange.MONTH, back.range)
        assertEquals(expected.take(GraphWidgetCache.MAX_SERIES).map { it.id }, back.series.map { it.id })
        assertArrayEquals(expected[0].t, back.series[0].t)
        assertArrayEquals(expected[0].v, back.series[0].v, 0.0)
        assertEquals("°F", back.series[0].unit)
    }

    @Test fun counterUnitComesFromTheSavedHints() {
        val rows = GraphFixtures.rows("counter_month.json")
        val hints = GraphWidgetSpec.unitHints("""{"Counter":"1234 m3","CounterToday":"1.500 m3","Name":"Water"}""")
        val spec = GraphWidgetSpec.of("counter", GraphRange.MONTH, hints)!!
        val back = GraphWidgetCache.decode(GraphWidgetData.cacheJson(rows, spec, null, null))!!
        assertTrue(back.series.isNotEmpty())
        assertEquals("m3", back.series.first { it.id == SeriesMapper.COUNTER }.unit)
    }

    @Test fun counterWithoutHintsKeepsTheLegacyUnit() {
        val rows = GraphFixtures.rows("counter_month.json")
        val spec = GraphWidgetSpec.of("counter", GraphRange.MONTH)!!
        val back = GraphWidgetCache.decode(GraphWidgetData.cacheJson(rows, spec, null, null))!!
        assertEquals("kWh", back.series.first { it.id == SeriesMapper.COUNTER }.unit)
    }

    @Test fun noRowsGiveNullSoTheOldCacheStays() {
        val spec = GraphWidgetSpec.of("temp", GraphRange.DAY)!!
        assertNull(GraphWidgetData.cacheJson(emptyList(), spec, "C", null))
    }

    @Test fun cacheIsNeverADeviceRow() {
        val spec = GraphWidgetSpec.of("temp", GraphRange.DAY)!!
        val json = GraphWidgetData.cacheJson(GraphFixtures.rows("temp_day.json"), spec, "C", null)
        assertNotNull(json)
        // the device decoder must not make a device out of it, which is why the refresher never calls it for this kind
        assertNull(GraphWidgetCache.decode("""{"idx":"1","Name":"x"}"""))
    }

    @Test fun specRoundTripKeepsUnitHints() {
        val hints = GraphWidgetSpec.unitHints("""{"Usage":"432 Watt","Other":"x"}""")!!
        val spec = GraphWidgetSpec.of("counter", GraphRange.WEEK, hints)!!
        assertEquals(spec, GraphWidgetSpec.parse(spec.toJson()))
        assertEquals("432 Watt", GraphWidgetSpec.parse(spec.toJson())!!.unitsObject()!!.getString("Usage"))
    }

    @Test fun noUsefulFieldsGiveNoHints() {
        assertNull(GraphWidgetSpec.unitHints("""{"Name":"x"}"""))
        assertNull(GraphWidgetSpec.unitHints("""{"Usage":"  ","Counter":null}"""))
        assertNull(GraphWidgetSpec.unitHints("nope"))
        assertNull(GraphWidgetSpec.unitHints(null))
    }
}
