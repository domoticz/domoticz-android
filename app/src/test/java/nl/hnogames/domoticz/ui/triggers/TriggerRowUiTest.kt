package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.ui.triggers.TriggerRowUi.Age
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerRowUiTest {
    private val now = 1_000_000_000_000L
    private val min = 60_000L

    @Test fun serverLabelOnlyForMoreThanOneServer() {
        assertFalse(TriggerRowUi.showServerLabel(0))
        assertFalse(TriggerRowUi.showServerLabel(1))
        assertTrue(TriggerRowUi.showServerLabel(2))
        assertNull(TriggerRowUi.serverLabel("Home", 1))
        assertEquals("Home", TriggerRowUi.serverLabel("Home", 2))
        assertNull(TriggerRowUi.serverLabel(" ", 2))
        assertNull(TriggerRowUi.serverLabel(null, 3))
    }

    @Test fun buckets() {
        fun s(ago: Long) = TriggerRowUi.age(now - ago, now)
        assertEquals(Age.JUST_NOW to 0, s(0))
        assertEquals(Age.JUST_NOW to 0, s(59_999))
        assertEquals(Age.MINUTES to 1, s(min))
        assertEquals(Age.MINUTES to 59, s(59 * min + 59_000))
        assertEquals(Age.HOURS to 1, s(60 * min))
        assertEquals(Age.HOURS to 23, s(23 * 60 * min + 59 * min))
        assertEquals(Age.DAYS to 1, s(24 * 60 * min))
        assertEquals(Age.DAYS to 3, s(3 * 24 * 60 * min + 5))
    }

    @Test fun futureRunCountsAsJustNow() {
        assertEquals(Age.JUST_NOW to 0, TriggerRowUi.age(now + 5 * min, now))
    }
}
