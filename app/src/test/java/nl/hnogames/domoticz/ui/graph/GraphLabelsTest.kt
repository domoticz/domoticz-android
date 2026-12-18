package nl.hnogames.domoticz.ui.graph

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GraphLabelsTest {
    private fun s(id: String) = ChartSeries(id, "", AxisHint.LEFT, SeriesStyle.LINE, longArrayOf(0, 1), doubleArrayOf(1.0, 2.0))

    @Test
    fun titleNamesASingleCounter() {
        assertEquals(mapOf("counter" to "Gas"), GraphLabels.names(listOf(s("counter")), "Gas"))
        assertEquals(mapOf("counter" to "Gas"), GraphLabels.names(listOf(s("counter")), "  Gas "))
    }

    @Test
    fun noTitleNameOtherwise() {
        assertEquals(emptyMap<String, String>(), GraphLabels.names(listOf(s("counter")), null))
        assertEquals(emptyMap<String, String>(), GraphLabels.names(listOf(s("counter")), " "))
        assertEquals(emptyMap<String, String>(), GraphLabels.names(listOf(s("counter"), s("value")), "Gas"))
        assertEquals(emptyMap<String, String>(), GraphLabels.names(listOf(s("temp")), "Gas"))
        assertEquals(emptyMap<String, String>(), GraphLabels.names(emptyList(), "Gas"))
    }

    @Test
    fun periodText() {
        val f = { d: java.time.LocalDate -> "${d.dayOfMonth}/${d.monthValue}" }
        assertEquals("1/3 – 9/3", GraphLabels.period("2026-03-01T2026-03-09", f))
        assertEquals("5/3", GraphLabels.period("2026-03-05T2026-03-05", f))
        assertNull(GraphLabels.period("2026-03-09T2026-03-01", f))
        assertNull(GraphLabels.period(null, f))
        assertNull(GraphLabels.period("month", f))
    }
}
