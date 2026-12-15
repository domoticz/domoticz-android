package nl.hnogames.domoticz.ui.energy

import nl.hnogames.domoticz.ui.device.spark.RawPoint
import nl.hnogames.domoticzapi.Containers.EnergyBalanceInfo
import nl.hnogames.domoticzapi.Containers.EnergyBalancePoint
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EnergyChartMathTest {
    private fun hhmm(minutes: Int) = "2026-12-15 %02d:%02d".format(minutes / 60, minutes % 60)

    @Test
    fun stackOrderAndSums() {
        val s = EnergyChartMath.stack(listOf(EnergyBalancePoint("2026-12-15 00:10", 3000, 150, 10, 20)))
        val p = s.points.single()
        assertEquals(3000f, p.g, 0f)
        assertEquals(3010f, p.bg, 0f)
        assertEquals(3030f, p.bs, 0f)
        assertEquals(3180f, p.s, 0f)
        assertEquals(5000f, s.maxY, 0f)
        assertFalse(p.gapBefore)
    }

    @Test
    fun fixtureSeries() {
        val text = javaClass.classLoader!!.getResourceAsStream("energy/getenergybalance.json")!!.readBytes().toString(Charsets.UTF_8)
        val s = EnergyChartMath.stack(EnergyBalanceInfo.parse(JSONObject(text)).series)
        assertEquals(2, s.points.size)
        assertEquals(5 * 60_000L, s.points[1].t - s.points[0].t)
        assertEquals(5000f, s.maxY, 0f)
    }

    @Test
    fun fullDaySeriesHasNoGaps() {
        val series = (1..106).map { EnergyBalancePoint(hhmm(it * 5), 100 + it, 0, 0, 0) }
        val s = EnergyChartMath.stack(series)
        assertEquals(106, s.points.size)
        assertTrue(s.points.none { it.gapBefore })
        assertEquals(206f, s.points.last().g, 0f)
        assertEquals(250f, s.maxY, 0f)
    }

    @Test
    fun gapsAreMarkedAndOrderIsSorted() {
        val s = EnergyChartMath.stack(listOf(
            EnergyBalancePoint(hhmm(30), 1, 0, 0, 0),
            EnergyBalancePoint(hhmm(5), 1, 0, 0, 0),
            EnergyBalancePoint(hhmm(10), 1, 0, 0, 0),
            EnergyBalancePoint("bad", 1, 0, 0, 0),
        ))
        assertEquals(listOf(false, false, true), s.points.map { it.gapBefore })
    }

    @Test
    fun negativesClamped() {
        val p = EnergyChartMath.stack(listOf(EnergyBalancePoint(hhmm(5), -50, 10, -3, 0))).points.single()
        assertEquals(0f, p.g, 0f)
        assertEquals(0f, p.bg, 0f)
        assertEquals(10f, p.s, 0f)
    }

    @Test
    fun niceMax() {
        assertEquals(1000f, EnergyChartMath.niceMax(0f), 0f)
        assertEquals(1000f, EnergyChartMath.stack(emptyList()).maxY, 0f)
        assertEquals(1000f, EnergyChartMath.niceMax(1000f), 0f)
        assertEquals(2000f, EnergyChartMath.niceMax(1001f), 0f)
        assertEquals(2500f, EnergyChartMath.niceMax(2100f), 0f)
        assertEquals(5000f, EnergyChartMath.niceMax(4164f), 0f)
        assertEquals(10000f, EnergyChartMath.niceMax(5001f), 0f)
        assertEquals(10f, EnergyChartMath.niceMax(7f), 0f)
    }

    @Test
    fun weekBarsFromP1Rows() {
        val rows = listOf(
            RawPoint("2026-12-09", mapOf("v1" to "1.5", "v2" to "2.5", "r1" to "0.5", "r2" to "0.25")),
            RawPoint("2026-12-08", mapOf("v" to "6.0", "r" to "1.0")),
            RawPoint("2026-12-10", mapOf("v1" to "3.0", "v2" to "0")),
            RawPoint("2026-12-11", mapOf("r" to "2.0")),
            RawPoint("2026-12-12", emptyMap()),
            RawPoint(null, mapOf("v" to "1")),
        )
        val bars = EnergyChartMath.weekBars(rows)
        assertEquals(4, bars.size)
        assertEquals(6.0f, bars[0].usageKwh!!, 1e-6f)
        assertEquals(1.0f, bars[0].returnKwh!!, 1e-6f)
        assertEquals(4.0f, bars[1].usageKwh!!, 1e-6f)
        assertEquals(0.75f, bars[1].returnKwh!!, 1e-6f)
        assertEquals(3.0f, bars[2].usageKwh!!, 1e-6f)
        assertNull(bars[2].returnKwh)
        assertNull(bars[3].usageKwh)
        assertEquals(2.0f, bars[3].returnKwh!!, 1e-6f)
        assertEquals(24 * 3600_000L, bars[1].t - bars[0].t)
    }
}
