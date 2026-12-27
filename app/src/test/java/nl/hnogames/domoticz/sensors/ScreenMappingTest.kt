package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticz.sensors.source.AlarmRaw
import nl.hnogames.domoticz.sensors.source.BatteryRaw
import nl.hnogames.domoticz.sensors.source.DisplayRaw
import nl.hnogames.domoticz.sensors.source.NetworkRaw
import nl.hnogames.domoticz.sensors.source.PhoneSource
import nl.hnogames.domoticz.sensors.source.ScreenMapping
import nl.hnogames.domoticz.sensors.source.SensorReader
import nl.hnogames.domoticz.sensors.source.VolumeRaw
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScreenMappingTest {
    private val phone = object : PhoneSource {
        override fun battery(): BatteryRaw? = null
        override fun network(): NetworkRaw? = null
        override fun freeBytes(): Long? = null
        override fun ringerMode(): Int? = null
        override fun interruptionFilter(): Int? = null
        override fun powerSaving(): Boolean? = null
        override fun nextAlarm(): AlarmRaw? = null
    }

    private fun sent(sensor: PhoneSensor, reader: SensorReader) =
        reader.read(sensor)?.let { SensorEncoder.encode(sensor, it) }?.let { "${it.nvalue}|${it.svalue}" }

    @Test
    fun eachSensorSendsItsForm() {
        val reader = SensorReader(phone, FakeSystem(), FakeScreen(), FakeAudio())
        val expected = mapOf(
            PhoneSensor.DOZE to "0|",
            PhoneSensor.UNRESTRICTED_BATTERY to "1|",
            PhoneSensor.SCREEN_ON to "1|",
            PhoneSensor.PHONE_LOCKED to "0|",
            PhoneSensor.LOCK_SCREEN_SHOWING to "0|",
            PhoneSensor.SCREEN_LOCK_SET to "1|",
            PhoneSensor.LOCK_SCREEN_SECURED to "1|",
            PhoneSensor.SCREEN_BRIGHTNESS to "0|87",
            PhoneSensor.SCREEN_TIMEOUT to "0|30",
            PhoneSensor.SCREEN_ORIENTATION to "0|Landscape",
            PhoneSensor.SCREEN_ROTATION to "0|90",
            PhoneSensor.ACCENT_COLOUR to "0|#12AB34",
            PhoneSensor.NFC to "1|",
            PhoneSensor.AUDIO_MODE to "0|In communication",
            PhoneSensor.HEADPHONES to "1|",
            PhoneSensor.MICROPHONE_MUTED to "0|",
            PhoneSensor.MUSIC_PLAYING to "1|",
            PhoneSensor.SPEAKERPHONE to "0|",
        ) + PhoneSensor.values().filter { it.id.endsWith("_volume") }.associateWith { "0|33" }
        expected.forEach { (sensor, value) -> assertEquals(sensor.name, value, sent(sensor, reader)) }
        assertEquals(27, expected.size)
    }

    @Test
    fun theLoudspeakerIsOnlyOnDuringACall() {
        fun on(mode: Int, speaker: Boolean?) =
            ScreenMapping.speakerphone(mode) { speaker }?.let { (it as SensorReading.Flag).on }
        // MODE_NORMAL, IN_CALL, IN_COMMUNICATION: a tablet sends all sound to its speaker
        assertEquals(false, on(0, true))
        assertEquals(false, on(0, null))
        assertEquals(true, on(2, true))
        assertEquals(false, on(3, false))
        assertNull(on(3, null))
    }

    @Test
    fun brightnessIsAShareOfThePhonesOwnBrightest() {
        fun percent(raw: Int, max: Int?, min: Int? = null) =
            (ScreenMapping.brightness(raw, max, min) as SensorReading.Percent?)?.value
        assertEquals(0, percent(0, 255))
        assertEquals(100, percent(255, 255))
        assertEquals(100, percent(4095, 4095))
        // the slider is not linear: a twelfth of the light is halfway up
        assertEquals(50, percent(100, 1200))
        // what the slider shows at about 60% is a seventh of the raw value
        assertEquals(61, percent(35, 255, 1))
        assertEquals(0, percent(10, 255, 10))
        assertEquals(0, percent(5, 255, 10))
        assertNull(percent(2048, 255))
        assertNull(percent(100, null))
    }

    @Test
    fun whatMakesNoSenseIsNotSent() {
        val reader = SensorReader(phone)
        for (sensor in listOf(PhoneSensor.SCREEN_ON, PhoneSensor.HEADPHONES, PhoneSensor.ALARM_VOLUME)) {
            assertNull(sensor.name, reader.read(sensor))
        }
        assertNull(ScreenMapping.brightness(-1, 255))
        assertNull(ScreenMapping.brightness(256, 255))
        assertNull(ScreenMapping.timeout(-1))
        assertNull(ScreenMapping.orientation(DisplayRaw(0, 0, 0)))
        assertNull(ScreenMapping.rotation(DisplayRaw(1, 2, 4)))
        assertNull(ScreenMapping.audioMode(99))
        assertNull(ScreenMapping.volume(VolumeRaw(0, 0)))
        assertNull(ScreenMapping.volume(VolumeRaw(4, 3)))
    }
}
