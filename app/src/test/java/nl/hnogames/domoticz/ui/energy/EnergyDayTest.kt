package nl.hnogames.domoticz.ui.energy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EnergyDayTest {
    @Test
    fun prevAndNext() {
        val d = EnergyDay.of("2026-03-01", "2024-03-01", "2026-12-15")!!
        assertEquals("2026-02-28", d.prev()!!.day)
        assertEquals("2026-03-02", d.next()!!.day)
        assertEquals("2025-12-31", EnergyDay.of("2026-01-01", null, "2026-12-15")!!.prev()!!.day)
        assertEquals("2024-02-29", EnergyDay.of("2024-03-01", null, "2026-12-15")!!.prev()!!.day)
    }

    @Test
    fun oldestDayLimitsPrev() {
        val d = EnergyDay.of("2024-03-01", "2024-03-01", "2026-12-15")!!
        assertFalse(d.canPrev)
        assertNull(d.prev())
        assertTrue(d.canNext)
    }

    @Test
    fun noNextOnServerToday() {
        val d = EnergyDay.of("2026-12-15", "2024-03-01", "2026-12-15")!!
        assertTrue(d.isToday)
        assertFalse(d.canNext)
        assertNull(d.next())
        assertTrue(d.canPrev)
        assertFalse(d.prev()!!.isToday)
    }

    @Test
    fun invalidDaysRejected() {
        assertNull(EnergyDay.of("2026-13-01", null, "2026-12-15"))
        assertNull(EnergyDay.of("2026-02-30", null, "2026-12-15"))
        assertNull(EnergyDay.of("15-12-2026", null, "2026-12-15"))
        assertNull(EnergyDay.of(null, null, "2026-12-15"))
        assertNull(EnergyDay.of("2026-12-15", null, null))
        assertNull(EnergyDay.of("2026-12-15", "junk", "2026-12-15")!!.oldestDay)
    }
}
