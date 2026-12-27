package nl.hnogames.domoticz.ui.sensors

import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.SensorValue
import org.junit.Assert.assertEquals
import org.junit.Test

class ReadingCacheTest {
    private val sensor = PhoneSensor.BATTERY_LEVEL
    private val cache = ReadingCache { 0L }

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
