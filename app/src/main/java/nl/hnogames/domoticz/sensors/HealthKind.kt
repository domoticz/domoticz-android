package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticz.sensors.HealthGroup.ACTIVITY
import nl.hnogames.domoticz.sensors.HealthGroup.BODY
import nl.hnogames.domoticz.sensors.HealthGroup.MEDICAL
import nl.hnogames.domoticz.sensors.HealthGroup.SLEEP

/** What can be read from Health Connect. */
enum class HealthKind(val group: HealthGroup) {
    STEPS(ACTIVITY), DISTANCE(ACTIVITY), FLOORS(ACTIVITY), ELEVATION(ACTIVITY), TOTAL_CALORIES(ACTIVITY),
    ACTIVE_CALORIES(ACTIVITY), HYDRATION(ACTIVITY),
    SLEEP_DURATION(SLEEP), DEEP_SLEEP(SLEEP), LIGHT_SLEEP(SLEEP), REM_SLEEP(SLEEP), AWAKE_IN_SLEEP(SLEEP),
    FELL_ASLEEP(SLEEP), WOKE_UP(SLEEP),
    WEIGHT(BODY), LEAN_MASS(BODY), BONE_MASS(BODY), BODY_WATER(BODY), HEIGHT(BODY), BASAL_METABOLIC_RATE(BODY),
    VO2_MAX(BODY), BODY_FAT(BODY), HEART_RATE(BODY), RESTING_HEART_RATE(BODY), HEART_RATE_VARIABILITY(BODY),
    BREATHING_RATE(BODY), OXYGEN_SATURATION(BODY), BODY_TEMPERATURE(BODY),
    SYSTOLIC_PRESSURE(MEDICAL), DIASTOLIC_PRESSURE(MEDICAL), BLOOD_GLUCOSE(MEDICAL);

    /** A value of one moment or night, not a total of today. */
    val lastReading: Boolean get() = group != ACTIVITY
}

/** What a sensor reads from Health Connect. */
val PhoneSensor.health: HealthKind? get() = if (this == PhoneSensor.STEPS_TODAY) HealthKind.STEPS else null
