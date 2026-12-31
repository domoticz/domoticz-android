package nl.hnogames.domoticz.ui.sensors

import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.SensorValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReadingCacheTest {
    private val sensor = PhoneSensor.BATTERY_LEVEL
    private val cache = ReadingCache { 0L }

    @Test
    fun aHealthSensorWhichIsNotOpenIsNeverReadAndHasNoValue() {
        val health = PhoneSensor.STEPS_TODAY
        // nothing is open until the page said so
        assertEquals(listOf(sensor), cache.stale(listOf(sensor, health)))
        assertNull(cache.get(health)!!.value)
        cache.openHealth(setOf(health))
        assertNull(cache.get(health))
        assertEquals(listOf(health), cache.stale(listOf(health)))
        cache.put(health, SensorValue(0, "4200"), cache.round())
        assertEquals("4200", cache.get(health)!!.value!!.svalue)
        cache.openHealth(emptySet())
        assertNull(cache.get(health)!!.value)
        // an answer which arrives after that is not shown either
        cache.put(health, SensorValue(0, "4300"), cache.round())
        assertNull(cache.get(health)!!.value)
        assertEquals(emptyList<PhoneSensor>(), cache.stale(listOf(health)))
    }

    @Test
    fun aReadWhichStartedBeforeTheAnswersExpiredIsDropped() {
        cache.put(sensor, SensorValue(0, "1"), cache.round())
        val round = cache.round()
        cache.expire()
        cache.put(sensor, SensorValue(0, "2"), round)
        assertEquals("1", cache.get(sensor)!!.value!!.svalue)
        assertEquals(listOf(sensor), cache.stale(listOf(sensor)))
        cache.put(sensor, SensorValue(0, "3"), cache.round())
        assertEquals(emptyList<PhoneSensor>(), cache.stale(listOf(sensor)))
    }
}
