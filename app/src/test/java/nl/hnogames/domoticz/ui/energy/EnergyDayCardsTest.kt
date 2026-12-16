package nl.hnogames.domoticz.ui.energy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class EnergyDayCardsTest {
    private val today = EnergyDay("2026-12-15", "2026-12-01", "2026-12-15")
    private val status = EnergyCard.Status("1", null, false)
    private val grid = EnergyCard.Grid("1 W", null, null, null, null, null)
    private val balance = EnergyCard.Balance("1 kWh", 50, emptyList(), false)
    private val solar = EnergyCard.Solar("1 W", "1 kWh")

    private fun keys(c: List<EnergyCard>) = c.map { it.key }

    @Test
    fun goesAfterTheBalance() {
        val out = EnergyDayCards.insert(listOf(status, grid, balance, solar), today, null)
        assertEquals(listOf("status", "grid", "balance", "day", "solar"), keys(out))
    }

    @Test
    fun goesAfterGridWithoutBalance() {
        assertEquals(listOf("status", "grid", "day", "solar"), keys(EnergyDayCards.insert(listOf(status, grid, solar), today, null)))
        assertEquals(listOf("day", "solar"), keys(EnergyDayCards.insert(listOf(solar), today, null)))
    }

    @Test
    fun noDayNoCard() {
        val cards = listOf(grid, balance)
        assertSame(cards, EnergyDayCards.insert(cards, null, null))
    }

    @Test
    fun balanceTitleFollowsTheDay() {
        val past = today.copy(day = "2026-12-14")
        assertFalse((EnergyDayCards.insert(listOf(balance), past, null)[0] as EnergyCard.Balance).forToday)
        assertTrue((EnergyDayCards.insert(listOf(balance), today, null)[0] as EnergyCard.Balance).forToday)
    }

    @Test
    fun navigationBounds() {
        val oldest = today.copy(day = "2026-12-01")
        assertNull(oldest.prev())
        assertEquals("2026-12-02", oldest.next()!!.day)
        assertNull(today.next())
        assertEquals("2026-12-14", today.prev()!!.day)
        assertEquals("2026-11-30", today.copy(oldestDay = null, day = "2026-12-01").prev()!!.day)
    }

    @Test
    fun utcMillisOfADay() {
        assertEquals(1_796_860_800_000L, EnergyDay("2026-12-10", null, "2026-12-15").utcMillis())
        assertNull(EnergyDay("nonsense", null, "2026-12-15").utcMillis())
    }
}
