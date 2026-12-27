package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticz.sensors.source.Fix
import nl.hnogames.domoticz.sensors.source.FusedLocation
import nl.hnogames.domoticz.sensors.source.PhoneSource
import nl.hnogames.domoticz.sensors.source.RunLocation
import nl.hnogames.domoticz.sensors.source.SensorReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** Made-up positions only; a failure message never shows one. */
class LocationTest {
    private val now = 1_000_000L

    private fun fix(latitude: Double = 10.0, longitude: Double = 20.0, accuracy: Float? = 30f, at: Long = now) =
        Fix(latitude, longitude, accuracy, at)

    private class Fused(var last: Fix? = null, var current: Fix? = null) : FusedLocation {
        var lastAsked = 0
        var currentAsked = 0
        var lastFails = false

        override fun last(): Fix? {
            lastAsked++
            if (lastFails) throw SecurityException()
            return last
        }

        override fun current(): Fix? {
            currentAsked++
            return current
        }
    }

    @Test
    fun onlyAFreshExactAndValidPositionIsUsed() {
        assertTrue(LocationRule.usable(fix(), now))
        assertTrue(LocationRule.usable(fix(at = now - 300_000), now))
        assertFalse(LocationRule.usable(fix(at = now - 300_001), now))
        assertFalse(LocationRule.usable(fix(at = now + 1), now))
        assertTrue(LocationRule.usable(fix(accuracy = 200f), now))
        assertFalse(LocationRule.usable(fix(accuracy = 200.5f), now))
        assertFalse(LocationRule.usable(fix(accuracy = null), now))
        assertFalse(LocationRule.usable(fix(accuracy = Float.NaN), now))
        assertFalse(LocationRule.usable(fix(accuracy = -1f), now))
        assertFalse(LocationRule.usable(fix(latitude = 0.0, longitude = 0.0), now))
        assertTrue(LocationRule.usable(fix(latitude = 0.0), now))
        assertFalse(LocationRule.usable(fix(latitude = 90.5), now))
        assertFalse(LocationRule.usable(fix(longitude = -180.5), now))
        assertFalse(LocationRule.usable(fix(latitude = Double.NaN), now))
        assertFalse(LocationRule.usable(fix(longitude = Double.POSITIVE_INFINITY), now))
    }

    @Test
    fun aPositionIsWrittenWithFiveDecimalsInEveryLanguage() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertTrue(LocationRule.text(fix(10.123456, -20.5)) == "10.12346, -20.50000")
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun coordinatesAreSentAgainAfterAHundredMetres() {
        // a degree of latitude is 111195 m: 0.00089 is 99 m and 0.0009 is 100 m
        fun due(next: String) =
            SendPlan.due(PhoneSensor.COORDINATES, Sent(0, "10.00000, 20.00000", 0), SensorValue(0, next), 3_600_000)
        assertNull(due("10.00089, 20.00000"))
        assertEquals(SendPlan.Due.CHANGED, due("10.00090, 20.00000"))
        assertNull(due("10.00000, 20.00000"))
        assertEquals(SendPlan.Due.CHANGED, due("10.00000, 20.00100"))
        assertNull(due("10.00000, 20.00090"))
        assertTrue(LocationRule.moved("", "10.00000, 20.00000"))
    }

    @Test
    fun aMoveWithinHowExactThePositionIsDoesNotCount() {
        // 0.0012 of a degree of latitude is 133 m
        fun due(accuracy: Float) = SendPlan.due(
            PhoneSensor.COORDINATES, Sent(0, "10.00000, 20.00000", 0),
            SensorValue(0, "10.00120, 20.00000", accuracy), 3_600_000,
        )
        assertNull(due(150f))
        assertEquals(SendPlan.Due.CHANGED, due(130f))
        assertEquals(SendPlan.Due.CHANGED, due(20f))
        val value = SensorEncoder.encode(PhoneSensor.COORDINATES, SensorReading.Place("10.00000, 20.00000", 150f))!!
        assertEquals(150f, value.accuracy, 0f)
    }

    @Test
    fun aLastPositionWhichPassesIsEnough() {
        val fused = Fused(last = fix())
        val location = RunLocation(fused, { now })
        assertEquals(0, fused.lastAsked)
        assertSame(fused.last, location.fix())
        location.fix()
        assertEquals(1, fused.lastAsked)
        assertEquals(0, fused.currentAsked)
    }

    @Test
    fun elseOneIsAskedForOnce() {
        for (last in listOf(null, fix(at = 0), fix(accuracy = 500f))) {
            val fused = Fused(last = last, current = fix())
            var found: Fix? = null
            val location = RunLocation(fused, { now }) { found = it }
            assertSame(fused.current, location.fix())
            location.fix()
            assertEquals(1, fused.currentAsked)
            assertSame(fused.current, found)
        }
        val failing = Fused(current = fix()).apply { lastFails = true }
        assertSame(failing.current, RunLocation(failing, { now }).fix())
    }

    @Test
    fun withoutAUsablePositionThereIsNoReading() {
        val fused = Fused(current = fix(accuracy = 500f))
        val location = RunLocation(fused, { now }) { throw AssertionError() }
        assertNull(location.fix())
        assertNull(location.fix())
        assertEquals(1, fused.currentAsked)
        assertNull(SensorReader(object : PhoneSource by none {}, location = location).read(PhoneSensor.COORDINATES))
    }

    @Test
    fun theSensorSendsTheCoordinatesAsText() {
        val reader = SensorReader(none, location = RunLocation(Fused(last = fix()), { now }))
        val value = reader.read(PhoneSensor.COORDINATES)?.let { SensorEncoder.encode(PhoneSensor.COORDINATES, it) }
        assertTrue(value?.nvalue == 0 && value.svalue == "10.00000, 20.00000")
    }

    private val none = object : PhoneSource {
        override fun battery() = null
        override fun network() = null
        override fun freeBytes() = null
        override fun ringerMode() = null
        override fun interruptionFilter() = null
        override fun powerSaving() = null
        override fun nextAlarm() = null
    }
}
