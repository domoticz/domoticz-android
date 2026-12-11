package nl.hnogames.domoticz.ui.device.spark

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SparkPolicyTest {
    private val min = 60_000L

    @Test
    fun ttlPerSensor() {
        for (s in listOf("temp", "Percentage")) assertEquals(30 * min, SparkPolicy.ttlMs(s))
        for (s in listOf("counter", "rain", "wind", "uv")) assertEquals(60 * min, SparkPolicy.ttlMs(s))
        assertEquals(6 * 60 * min, SparkPolicy.NEGATIVE_TTL_MS)
    }

    @Test
    fun refetchWhenNothingCachedOrStale() {
        assertTrue(SparkPolicy.shouldRefetch("temp", null, true, true, false))
        assertFalse(SparkPolicy.shouldRefetch("temp", 29 * min, true, true, false))
        assertTrue(SparkPolicy.shouldRefetch("temp", 30 * min, true, true, false))
        assertFalse(SparkPolicy.shouldRefetch("rain", 59 * min, true, true, false))
        assertTrue(SparkPolicy.shouldRefetch("rain", 60 * min, true, true, false))
    }

    @Test
    fun neverWhenHiddenInTheBackgroundOrUnderDataSaver() {
        assertFalse(SparkPolicy.shouldRefetch("temp", null, false, true, false))
        assertFalse(SparkPolicy.shouldRefetch("temp", null, true, false, false))
        assertFalse(SparkPolicy.shouldRefetch("temp", null, true, true, true))
    }

    @Test
    fun negativeNoteWindow() {
        assertFalse(SparkPolicy.negativeActive(null))
        assertTrue(SparkPolicy.negativeActive(5 * 60 * min))
        assertFalse(SparkPolicy.negativeActive(6 * 60 * min))
    }

    @Test
    fun errorNoteWindowIsShort() {
        assertFalse(SparkPolicy.errorActive(null))
        assertTrue(SparkPolicy.errorActive(2 * min))
        assertFalse(SparkPolicy.errorActive(3 * min))
    }
}
