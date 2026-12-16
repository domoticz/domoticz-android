package nl.hnogames.domoticz.ui.energy

import nl.hnogames.domoticz.ui.device.spark.RawPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class EnergyWeekTest {
    private val format = EnergyFormat(Locale.US)
    private val day = 24 * 60 * 60 * 1000L

    // 2026-12-10 00:00 read as UTC
    private val t0 = 1_796_860_800_000L

    private fun bar(i: Int, v: Float?) = DayBar(t0 + i * day, v, null)

    @Test
    fun sevenDaysOldestFirstWithTotal() {
        val bars = (0..9).map { bar(it, (it + 1).toFloat()) }
        val d = EnergyWeek.data(bars, WeekUnit.KWH, format, Locale.US)!!
        assertEquals(7, d.items.size)
        assertEquals(listOf(4f, 5f, 6f, 7f, 8f, 9f, 10f), d.items.map { it.value })
        assertEquals("49.00 kWh", d.total)
        assertEquals("10.00 kWh", d.items.last().text)
    }

    @Test
    fun labelsAreLocalWeekdays() {
        val d = EnergyWeek.data((0..6).map { bar(it, 1f) }, WeekUnit.KWH, format, Locale.US)!!
        assertEquals(7, d.items.map { it.label }.distinct().size)
        assertEquals("Thu", d.items.first().label) // 2026-12-10
    }

    @Test
    fun missingDaysStayAsEmptySlots() {
        val d = EnergyWeek.data(listOf(bar(0, 1f), bar(2, 3f), bar(3, null), bar(5, Float.NaN), bar(6, -1f)), WeekUnit.KWH, format, Locale.US)!!
        // the newest bar (day 6) only sets the window; it has no usable value
        assertEquals(listOf(1f, null, 3f, null, null, null, null), d.items.map { it.value })
        assertNull(d.items[1].text)
        assertEquals("4.00 kWh", d.total)
    }

    @Test
    fun noUsableValueIsNull() {
        assertNull(EnergyWeek.data(emptyList(), WeekUnit.KWH, format, Locale.US))
        assertNull(EnergyWeek.data(listOf(bar(0, null), bar(1, Float.NaN)), WeekUnit.KWH, format, Locale.US))
    }

    @Test
    fun waterIsM3OrLiters() {
        val bars = listOf(bar(0, 0.25f), bar(1, 0.5f))
        assertEquals("0.750 m³", EnergyWeek.data(bars, WeekUnit.M3, format, Locale.US)!!.total)
        assertEquals("750 L", EnergyWeek.data(bars, WeekUnit.LITER, format, Locale.US)!!.total)
    }

    @Test
    fun weekRowsOfAP1MeterGoThroughTheChartMath() {
        val rows = listOf(
            RawPoint("2026-12-14", mapOf("v1" to "2.0", "v2" to "3.0", "r1" to "0.5")),
            RawPoint("2026-12-15", mapOf("v" to "4.5")),
        )
        val d = EnergyWeek.data(EnergyChartMath.weekBars(rows), WeekUnit.KWH, format, Locale.US)!!
        assertEquals(5f, d.items[5].value)
        assertEquals(4.5f, d.items[6].value)
    }

    private fun week(kind: WeekKind, idx: Int, unit: WeekUnit = WeekUnit.KWH) = EnergyCard.Week(kind, idx, unit)

    @Test
    fun applyFillsDropsAndKeeps() {
        val cards = listOf(
            EnergyCard.Gas("1", "2"),
            week(WeekKind.ELECTRICITY, 1), week(WeekKind.GAS, 2), week(WeekKind.WATER, 3),
        )
        val out = EnergyWeek.apply(cards, { id ->
            when (id) {
                1 -> WeekFetch.Rows(listOf(bar(0, 2f)))
                2 -> WeekFetch.Loading
                else -> WeekFetch.Unavailable
            }
        }, format, Locale.US)
        assertEquals(3, out.size)
        assertTrue(out[0] is EnergyCard.Gas)
        assertEquals("2.00 kWh", (out[1] as EnergyCard.Week).data!!.total)
        assertNull((out[2] as EnergyCard.Week).data)
    }

    @Test
    fun applyDropsACardWhoseRowsHaveNoValue() {
        val out = EnergyWeek.apply(listOf(week(WeekKind.GAS, 2)), { WeekFetch.Rows(listOf(bar(0, null))) }, format, Locale.US)
        assertTrue(out.isEmpty())
    }

    @Test
    fun barsScaleToTheTallest() {
        val r = EnergyWeekBarsMath.bars(listOf(1f, null, 2f, Float.NaN, -1f), 0f, 100f, 0f, 50f, 0.5f)
        assertEquals(listOf(0, 2), r.map { it.index })
        assertEquals(25f, r[0].top, 0.001f)
        assertEquals(0f, r[1].top, 0.001f)
        assertEquals(50f, r[1].bottom, 0.001f)
        assertEquals(10f, r[0].right - r[0].left, 0.001f) // slot 20, half of it
        assertEquals(10f, (r[0].left + r[0].right) / 2f, 0.001f)
    }

    @Test
    fun barsOfNothingOrZero() {
        assertTrue(EnergyWeekBarsMath.bars(emptyList(), 0f, 10f, 0f, 10f).isEmpty())
        assertTrue(EnergyWeekBarsMath.bars(listOf(null, Float.NaN), 0f, 10f, 0f, 10f).isEmpty())
        assertTrue(EnergyWeekBarsMath.bars(listOf(1f), 10f, 10f, 0f, 10f).isEmpty())
        val zero = EnergyWeekBarsMath.bars(listOf(0f, 0f), 0f, 10f, 0f, 10f)
        assertEquals(listOf(10f, 10f), zero.map { it.top })
    }
}
