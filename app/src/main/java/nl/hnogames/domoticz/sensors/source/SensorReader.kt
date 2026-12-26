package nl.hnogames.domoticz.sensors.source

import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.SensorReading
import java.time.ZoneId

/** Reads one sensor at a time, so that a phone which fails on one still gives the others. */
class SensorReader(private val source: PhoneSource, private val zone: () -> ZoneId = ZoneId::systemDefault) {
    private fun battery(): BatteryRaw? = source.battery()?.takeIf { it.present }

    /** Null when the sensor cannot be read now. */
    fun read(sensor: PhoneSensor): SensorReading? = try {
        when (sensor) {
            PhoneSensor.BATTERY_LEVEL -> battery()?.let(PhoneMapping::level)
            PhoneSensor.CHARGING -> battery()?.let(PhoneMapping::charging)
            PhoneSensor.CONNECTION -> source.network()?.let(PhoneMapping::connection)
            PhoneSensor.CHARGER -> battery()?.let(PhoneMapping::charger)
            PhoneSensor.BATTERY_TEMPERATURE -> battery()?.let(PhoneMapping::temperature)
            PhoneSensor.BATTERY_HEALTH -> battery()?.let(PhoneMapping::health)
            PhoneSensor.FREE_STORAGE -> source.freeBytes()?.let(PhoneMapping::freeStorage)
            PhoneSensor.RINGER -> source.ringerMode()?.let(PhoneMapping::ringer)
            PhoneSensor.DO_NOT_DISTURB -> source.interruptionFilter()?.let(PhoneMapping::doNotDisturb)
            PhoneSensor.POWER_SAVING -> source.powerSaving()?.let { SensorReading.Flag(it) }
            PhoneSensor.NEXT_ALARM -> source.nextAlarm()?.let { PhoneMapping.alarm(it, zone()) }
        }
    } catch (e: RuntimeException) {
        // some phones refuse a system service
        null
    }
}
