package nl.hnogames.domoticz.ui.graph

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AxisAssignTest {
    private fun s(id: String, unit: String, hint: AxisHint = AxisHint.LEFT) =
        ChartSeries(id, unit, hint, SeriesStyle.LINE, longArrayOf(0L), doubleArrayOf(1.0))

    private val temp = s("temp", "°C")
    private val hum = s("hu", "%", AxisHint.RIGHT)
    private val baro = s("ba", "hPa", AxisHint.RIGHT)
    private val all = listOf(temp, hum, baro)

    @Test
    fun firstVisibleUnitLeftSecondRightThirdDisabled() {
        val a = AxisAssign.assign(all, setOf("temp", "hu", "ba"))
        assertEquals(AxisSide.LEFT, a.sides["temp"])
        assertEquals(AxisSide.RIGHT, a.sides["hu"])
        assertEquals(AxisSide.DISABLED, a.sides["ba"])
        assertEquals("°C", a.leftUnit)
        assertEquals("%", a.rightUnit)
        assertEquals(listOf("temp", "hu"), AxisAssign.drawn(all, setOf("temp", "hu", "ba")).map { it.id })
    }

    @Test
    fun togglingASeriesFreesItsAxis() {
        val a = AxisAssign.assign(all, setOf("temp", "ba"))
        assertEquals(AxisSide.RIGHT, a.sides["ba"])
        assertEquals(AxisSide.DISABLED, a.sides["hu"]) // hidden, and both axes are taken: it cannot be shown now
        val b = AxisAssign.assign(all, setOf("hu", "ba"))
        assertEquals(AxisSide.LEFT, b.sides["hu"]) // the left axis emptied: the next unit moves up
        assertEquals(AxisSide.RIGHT, b.sides["ba"])
        assertEquals(AxisSide.DISABLED, b.sides["temp"]) // hidden, both axes taken by other units
    }

    @Test
    fun aHiddenThirdUnitStaysDisabled() {
        val a = AxisAssign.assign(all, setOf("temp", "hu"))
        assertEquals(AxisSide.DISABLED, a.sides["ba"])
    }

    @Test
    fun seriesOfOneUnitShareAnAxis() {
        val list = listOf(s("a", "W"), s("b", "W"), s("c", "°C"))
        val a = AxisAssign.assign(list, setOf("a", "b", "c"))
        assertEquals(AxisSide.LEFT, a.sides["a"])
        assertEquals(AxisSide.LEFT, a.sides["b"])
        assertEquals(AxisSide.RIGHT, a.sides["c"])
    }

    @Test
    fun aRightHintKeepsAUnitApart() {
        val list = listOf(s("v", ""), s("eu", ""), s("c", "", AxisHint.RIGHT))
        val a = AxisAssign.assign(list, setOf("v", "eu", "c"))
        assertEquals(AxisSide.LEFT, a.sides["v"])
        assertEquals(AxisSide.LEFT, a.sides["eu"])
        assertEquals(AxisSide.RIGHT, a.sides["c"])
        // alone, the total takes the left axis
        assertEquals(AxisSide.LEFT, AxisAssign.assign(list, setOf("c")).sides["c"])
    }

    @Test
    fun nothingVisibleLeavesNoAxisText() {
        val a = AxisAssign.assign(all, emptySet())
        assertNull(a.leftUnit)
        assertNull(a.rightUnit)
        assertEquals(emptyList<ChartSeries>(), AxisAssign.drawn(all, emptySet()))
    }

    @Test
    fun withUnitKeepsTheSeriesAndSeparatesBlankUnitSeries() {
        val a = s("counter", "")
        val b = s("wind", "")
        val merged = AxisAssign.assign(listOf(a, b), setOf("counter", "wind"))
        assertEquals(merged.sides["counter"], merged.sides["wind"])
        val c = a.withUnit("kWh")
        assertEquals("kWh", c.unit)
        assertEquals("counter", c.id)
        assertEquals(AxisHint.LEFT, c.axisHint)
        val split = AxisAssign.assign(listOf(c, b.withUnit("m/s")), setOf("counter", "wind"))
        assertEquals(AxisSide.LEFT, split.sides["counter"])
        assertEquals(AxisSide.RIGHT, split.sides["wind"])
    }
}
