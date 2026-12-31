package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticz.sensors.HealthGroup.ACTIVITY
import nl.hnogames.domoticz.sensors.HealthGroup.BODY
import nl.hnogames.domoticz.sensors.HealthGroup.MEDICAL
import nl.hnogames.domoticz.sensors.HealthGroup.SLEEP

/** What can be read from Health Connect; [read] ends the name of the permission for it. */
enum class HealthKind(val group: HealthGroup, read: String) {
    STEPS(ACTIVITY, "STEPS"), DISTANCE(ACTIVITY, "DISTANCE"), FLOORS(ACTIVITY, "FLOORS_CLIMBED"),
    ELEVATION(ACTIVITY, "ELEVATION_GAINED"), TOTAL_CALORIES(ACTIVITY, "TOTAL_CALORIES_BURNED"),
    ACTIVE_CALORIES(ACTIVITY, "ACTIVE_CALORIES_BURNED"), HYDRATION(ACTIVITY, "HYDRATION"),
    SLEEP_DURATION(SLEEP, "SLEEP"), DEEP_SLEEP(SLEEP, "SLEEP"), LIGHT_SLEEP(SLEEP, "SLEEP"), REM_SLEEP(SLEEP, "SLEEP"),
    AWAKE_IN_SLEEP(SLEEP, "SLEEP"), FELL_ASLEEP(SLEEP, "SLEEP"), WOKE_UP(SLEEP, "SLEEP"),
    WEIGHT(BODY, "WEIGHT"), LEAN_MASS(BODY, "LEAN_BODY_MASS"), BONE_MASS(BODY, "BONE_MASS"),
    BODY_WATER(BODY, "BODY_WATER_MASS"), HEIGHT(BODY, "HEIGHT"), BASAL_METABOLIC_RATE(BODY, "BASAL_METABOLIC_RATE"),
    VO2_MAX(BODY, "VO2_MAX"), BODY_FAT(BODY, "BODY_FAT"), HEART_RATE(BODY, "HEART_RATE"),
    RESTING_HEART_RATE(BODY, "RESTING_HEART_RATE"), HEART_RATE_VARIABILITY(BODY, "HEART_RATE_VARIABILITY"),
    BREATHING_RATE(BODY, "RESPIRATORY_RATE"), OXYGEN_SATURATION(BODY, "OXYGEN_SATURATION"),
    BODY_TEMPERATURE(BODY, "BODY_TEMPERATURE"),
    SYSTOLIC_PRESSURE(MEDICAL, "BLOOD_PRESSURE"), DIASTOLIC_PRESSURE(MEDICAL, "BLOOD_PRESSURE"),
    BLOOD_GLUCOSE(MEDICAL, "BLOOD_GLUCOSE");

    val permission: String = "android.permission.health.READ_$read"

    /** A value of one moment or night, not a total of today. */
    val lastReading: Boolean get() = group != ACTIVITY
}

/** What a sensor reads from Health Connect. */
val PhoneSensor.health: HealthKind?
    get() = when (this) {
        PhoneSensor.STEPS_TODAY -> HealthKind.STEPS
        PhoneSensor.DISTANCE_TODAY -> HealthKind.DISTANCE
        PhoneSensor.FLOORS_TODAY -> HealthKind.FLOORS
        PhoneSensor.ELEVATION_TODAY -> HealthKind.ELEVATION
        PhoneSensor.TOTAL_CALORIES_TODAY -> HealthKind.TOTAL_CALORIES
        PhoneSensor.ACTIVE_CALORIES_TODAY -> HealthKind.ACTIVE_CALORIES
        PhoneSensor.HYDRATION_TODAY -> HealthKind.HYDRATION
        PhoneSensor.LAST_SLEEP_DURATION -> HealthKind.SLEEP_DURATION
        PhoneSensor.LAST_DEEP_SLEEP -> HealthKind.DEEP_SLEEP
        PhoneSensor.LAST_LIGHT_SLEEP -> HealthKind.LIGHT_SLEEP
        PhoneSensor.LAST_REM_SLEEP -> HealthKind.REM_SLEEP
        PhoneSensor.LAST_AWAKE_TIME -> HealthKind.AWAKE_IN_SLEEP
        PhoneSensor.LAST_FELL_ASLEEP -> HealthKind.FELL_ASLEEP
        PhoneSensor.LAST_WOKE_UP -> HealthKind.WOKE_UP
        PhoneSensor.LAST_WEIGHT -> HealthKind.WEIGHT
        PhoneSensor.LAST_LEAN_MASS -> HealthKind.LEAN_MASS
        PhoneSensor.LAST_BONE_MASS -> HealthKind.BONE_MASS
        PhoneSensor.LAST_BODY_WATER -> HealthKind.BODY_WATER
        PhoneSensor.LAST_HEIGHT -> HealthKind.HEIGHT
        PhoneSensor.LAST_BASAL_METABOLIC_RATE -> HealthKind.BASAL_METABOLIC_RATE
        PhoneSensor.LAST_VO2_MAX -> HealthKind.VO2_MAX
        PhoneSensor.LAST_BODY_FAT -> HealthKind.BODY_FAT
        PhoneSensor.LAST_HEART_RATE -> HealthKind.HEART_RATE
        PhoneSensor.LAST_RESTING_HEART_RATE -> HealthKind.RESTING_HEART_RATE
        PhoneSensor.LAST_HEART_RATE_VARIABILITY -> HealthKind.HEART_RATE_VARIABILITY
        PhoneSensor.LAST_BREATHING_RATE -> HealthKind.BREATHING_RATE
        PhoneSensor.LAST_OXYGEN_SATURATION -> HealthKind.OXYGEN_SATURATION
        PhoneSensor.LAST_BODY_TEMPERATURE -> HealthKind.BODY_TEMPERATURE
        PhoneSensor.LAST_SYSTOLIC_PRESSURE -> HealthKind.SYSTOLIC_PRESSURE
        PhoneSensor.LAST_DIASTOLIC_PRESSURE -> HealthKind.DIASTOLIC_PRESSURE
        PhoneSensor.LAST_BLOOD_GLUCOSE -> HealthKind.BLOOD_GLUCOSE
        else -> null
    }
