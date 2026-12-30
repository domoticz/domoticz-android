package nl.hnogames.domoticz.sensors.source

import androidx.car.app.hardware.common.CarValue
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.SensorReading
import kotlin.math.roundToLong

/**
 * What the car told to the numbers which are kept for the sensors, and those to readings. Only a value which the car
 * says is good counts: anything else is no value, never 0.
 */
object CarMapping {
    /** A percentage in whole percents. */
    fun percent(value: CarValue<Float>): Long? =
        number(value)?.takeIf { it <= 100 }?.roundToLong()

    /** The range, which the car library gives in metres, in whole kilometres. */
    fun rangeKm(metres: CarValue<Float>): Long? = number(metres)?.let { (it / 1000).roundToLong() }

    /** The odometer, which the car library gives in kilometres whatever the car shows, in whole kilometres. */
    fun odometerKm(kilometres: CarValue<Float>): Long? = number(kilometres)?.roundToLong()

    fun flag(value: CarValue<Boolean>): Long? =
        value.value?.takeIf { value.status == CarValue.STATUS_SUCCESS }?.let { if (it) 1L else 0L }

    private fun number(value: CarValue<Float>): Double? =
        value.value?.takeIf { value.status == CarValue.STATUS_SUCCESS }?.toDouble()?.takeIf { it.isFinite() && it >= 0 }

    fun energy(
        fuel: CarValue<Float>, battery: CarValue<Float>, rangeMetres: CarValue<Float>, low: CarValue<Boolean>,
    ): Map<PhoneSensor, Long> = listOfNotNull(
        percent(fuel)?.let { PhoneSensor.CAR_FUEL_LEVEL to it },
        percent(battery)?.let { PhoneSensor.CAR_BATTERY_LEVEL to it },
        rangeKm(rangeMetres)?.let { PhoneSensor.CAR_RANGE to it },
        flag(low)?.let { PhoneSensor.CAR_LOW_ENERGY to it },
    ).toMap()

    fun mileage(odometerKilometres: CarValue<Float>): Map<PhoneSensor, Long> =
        odometerKm(odometerKilometres)?.let { mapOf(PhoneSensor.CAR_ODOMETER to it) }.orEmpty()

    /** The reading of the kept number of a car sensor. */
    fun reading(sensor: PhoneSensor, kept: Long): SensorReading? = when (sensor) {
        PhoneSensor.CAR_FUEL_LEVEL, PhoneSensor.CAR_BATTERY_LEVEL -> SensorReading.Percent(kept.toInt())
        PhoneSensor.CAR_RANGE, PhoneSensor.CAR_ODOMETER -> SensorReading.Whole(kept)
        PhoneSensor.CAR_LOW_ENERGY -> SensorReading.Flag(kept == 1L)
        else -> null
    }

    /** The car sensors which there is something to ask the car for: those which are sent and have their permission. */
    fun wanted(sends: (PhoneSensor) -> Boolean, usable: (Feature) -> Boolean): Set<PhoneSensor> =
        PhoneSensor.values().filter { sensor -> sensor.car && sends(sensor) && sensor.feature?.let(usable) == true }
            .toSet()
}
