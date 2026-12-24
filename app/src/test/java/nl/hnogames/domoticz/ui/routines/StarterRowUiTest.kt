package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.ui.routines.StarterRowUi.Age
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StarterRowUiTest {
    private val now = 1_000_000_000_000L
    private val min = 60_000L

    @Test fun serverLabelOnlyForMoreThanOneServer() {
        assertFalse(StarterRowUi.showServerLabel(0))
        assertFalse(StarterRowUi.showServerLabel(1))
        assertTrue(StarterRowUi.showServerLabel(2))
        assertNull(StarterRowUi.serverLabel("Home", 1))
        assertEquals("Home", StarterRowUi.serverLabel("Home", 2))
        assertNull(StarterRowUi.serverLabel(" ", 2))
        assertNull(StarterRowUi.serverLabel(null, 3))
    }

    @Test fun buckets() {
        fun s(ago: Long) = StarterRowUi.age(now - ago, now)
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
        assertEquals(Age.JUST_NOW to 0, StarterRowUi.age(now + 5 * min, now))
    }
}
