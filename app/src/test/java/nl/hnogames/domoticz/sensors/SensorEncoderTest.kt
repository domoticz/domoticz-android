package nl.hnogames.domoticz.sensors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.util.Locale

class SensorEncoderTest {
    private fun sent(sensor: PhoneSensor, reading: SensorReading): String? =
        SensorEncoder.encode(sensor, reading)?.let { "${it.nvalue}|${it.svalue}" }

    @Test
    fun everySensorSendsItsOwnForm() {
        val on = SensorReading.Flag(true)
        val off = SensorReading.Flag(false)
        assertEquals("0|83", sent(PhoneSensor.BATTERY_LEVEL, SensorReading.Percent(83)))
        assertEquals("1|", sent(PhoneSensor.CHARGING, on))
        assertEquals("0|", sent(PhoneSensor.CHARGING, off))
        assertEquals("0|Wi-Fi", sent(PhoneSensor.CONNECTION, SensorReading.Text(SensorText.WIFI)))
        assertEquals("0|Wireless", sent(PhoneSensor.CHARGER, SensorReading.Text(SensorText.WIRELESS)))
        assertEquals("0|31.5", sent(PhoneSensor.BATTERY_TEMPERATURE, SensorReading.Decimal(31.5)))
        assertEquals("0|-4.0", sent(PhoneSensor.BATTERY_TEMPERATURE, SensorReading.Decimal(-4.0)))
        assertEquals("0|Over voltage", sent(PhoneSensor.BATTERY_HEALTH, SensorReading.Text(SensorText.OVER_VOLTAGE)))
        assertEquals("0|48.2", sent(PhoneSensor.FREE_STORAGE, SensorReading.Decimal(48.24)))
        assertEquals("0|Vibrate", sent(PhoneSensor.RINGER, SensorReading.Text(SensorText.VIBRATE)))
        assertEquals("1|", sent(PhoneSensor.DO_NOT_DISTURB, on))
        assertEquals("0|", sent(PhoneSensor.POWER_SAVING, off))
        assertEquals("0|2026-12-27 07:00", sent(PhoneSensor.NEXT_ALARM, SensorReading.Alarm(LocalDateTime.of(2026, 12, 27, 7, 0))))
        assertEquals("0|None", sent(PhoneSensor.NEXT_ALARM, SensorReading.Alarm(null)))
    }

    @Test
    fun numbersAreWrittenTheSameInEveryLanguage() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("nl-NL"))
            assertEquals("0|31.5", sent(PhoneSensor.BATTERY_TEMPERATURE, SensorReading.Decimal(31.5)))
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun whatCannotBeSentIsNotSent() {
        assertNull(sent(PhoneSensor.BATTERY_TEMPERATURE, SensorReading.Decimal(Double.NaN)))
        assertNull(sent(PhoneSensor.FREE_STORAGE, SensorReading.Decimal(Double.POSITIVE_INFINITY)))
        assertNull(sent(PhoneSensor.FREE_STORAGE, SensorReading.Decimal(-1.0)))
        assertNull(sent(PhoneSensor.BATTERY_LEVEL, SensorReading.Percent(101)))
        assertNull(sent(PhoneSensor.BATTERY_LEVEL, SensorReading.Percent(-1)))
        assertNull(sent(PhoneSensor.CHARGING, SensorReading.Percent(1)))
        assertNull(sent(PhoneSensor.NEXT_ALARM, SensorReading.Text(SensorText.NONE)))
    }

    @Test
    fun idsAndDefaults() {
        assertEquals(PhoneSensor.values().size, PhoneSensor.values().map { it.id }.distinct().size)
        for (sensor in PhoneSensor.values()) assertEquals(sensor, PhoneSensor.of(sensor.id))
        assertEquals(
            listOf(PhoneSensor.BATTERY_LEVEL, PhoneSensor.CHARGING, PhoneSensor.CONNECTION),
            PhoneSensor.values().filter { it.defaultOn },
        )
        assertEquals(PhoneSensor.values().filter { !it.premium }, PhoneSensor.values().filter { it.defaultOn })
    }
}
