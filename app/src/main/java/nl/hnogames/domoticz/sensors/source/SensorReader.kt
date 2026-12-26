package nl.hnogames.domoticz.sensors.source

import android.content.Context
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.SensorReading
import java.time.ZoneId

/** Reads one sensor at a time, so that a phone which fails on one still gives the others. */
class SensorReader(
    private val source: PhoneSource,
    private val system: SystemSource = object : SystemSource {},
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    private fun battery(): BatteryRaw? = source.battery()?.takeIf { it.present }

    private fun traffic(traffic: Traffic): SensorReading? = system.traffic(traffic)?.let(SystemMapping::megabytes)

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
            PhoneSensor.BATTERY_STATE -> battery()?.let(SystemMapping::batteryState)
            PhoneSensor.BATTERY_POWER -> battery()?.let { battery ->
                system.batteryCurrent()?.let { SystemMapping.batteryPower(it, battery.voltage) }
            }
            PhoneSensor.CHARGE_TIME_LEFT -> system.chargeTime()?.let(SystemMapping::chargeTime)
            PhoneSensor.BATTERY_CYCLES -> battery()?.let { SystemMapping.cycles(it.cycles) }
            PhoneSensor.ANDROID_VERSION -> SensorReading.Words.of(system.androidVersion())
            PhoneSensor.SECURITY_PATCH -> SensorReading.Words.of(system.securityPatch())
            PhoneSensor.APP_VERSION -> SensorReading.Words.of(system.appVersion())
            PhoneSensor.APP_DATA_RECEIVED -> traffic(Traffic.APP_RECEIVED)
            PhoneSensor.APP_DATA_SENT -> traffic(Traffic.APP_SENT)
            PhoneSensor.APP_MEMORY -> system.memory()?.let(SystemMapping::memory)
            PhoneSensor.APP_INACTIVE -> system.appInactive()?.let { SensorReading.Flag(it) }
            PhoneSensor.APP_STANDBY_GROUP -> system.standbyBucket()?.let(SystemMapping::standbyGroup)
            PhoneSensor.LAST_RESTART -> system.startedAt()?.let { SystemMapping.startedAt(it, zone()) }
            PhoneSensor.TIME_ZONE -> SensorReading.Words.of(zone().id)
            PhoneSensor.WORK_PROFILE -> system.workProfile()?.let { SensorReading.Flag(it) }
            PhoneSensor.FREE_MEMORY_CARD_STORAGE -> system.cardFreeBytes()?.let(PhoneMapping::freeStorage)
            PhoneSensor.MOBILE_DATA_RECEIVED -> traffic(Traffic.MOBILE_RECEIVED)
            PhoneSensor.MOBILE_DATA_SENT -> traffic(Traffic.MOBILE_SENT)
            PhoneSensor.TOTAL_DATA_RECEIVED -> traffic(Traffic.TOTAL_RECEIVED)
            PhoneSensor.TOTAL_DATA_SENT -> traffic(Traffic.TOTAL_SENT)
        }
    } catch (e: RuntimeException) {
        // some phones refuse a system service
        null
    }

    companion object {
        /** A reader of this phone. */
        fun of(context: Context) = SensorReader(AndroidPhoneSource(context), system = AndroidSystemSource(context))
    }
}
