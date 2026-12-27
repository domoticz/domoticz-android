package nl.hnogames.domoticz.ui.sensors

import android.content.pm.PackageManager
import nl.hnogames.domoticz.sensors.PhoneSensor

/** What a phone needs to have for a sensor to be listed. */
object SensorHardware {
    /** Such a sensor is not listed on a phone without Play services. */
    fun needsPlayServices(sensor: PhoneSensor): Boolean = sensor.fromEvent

    fun feature(sensor: PhoneSensor): String? = when (sensor) {
        PhoneSensor.NFC -> PackageManager.FEATURE_NFC
        PhoneSensor.BLUETOOTH, PhoneSensor.BLUETOOTH_DEVICES -> PackageManager.FEATURE_BLUETOOTH
        PhoneSensor.BEACON_SCANNING -> PackageManager.FEATURE_BLUETOOTH_LE
        PhoneSensor.WIFI_ON, PhoneSensor.WIFI_SPEED, PhoneSensor.WIFI_FREQUENCY, PhoneSensor.WIFI_SIGNAL ->
            PackageManager.FEATURE_WIFI
        PhoneSensor.MOBILE_OPERATOR, PhoneSensor.MOBILE_DATA, PhoneSensor.DATA_ROAMING, PhoneSensor.MOBILE_SIGNAL,
        PhoneSensor.NETWORK_TYPE, PhoneSensor.SIM_2_OPERATOR,
        PhoneSensor.CALL_STATE ->
            PackageManager.FEATURE_TELEPHONY
        PhoneSensor.LIGHT -> PackageManager.FEATURE_SENSOR_LIGHT
        PhoneSensor.AIR_PRESSURE -> PackageManager.FEATURE_SENSOR_BAROMETER
        PhoneSensor.PROXIMITY -> PackageManager.FEATURE_SENSOR_PROXIMITY
        // only constants: the feature itself is as old as the sensor's minApi
        PhoneSensor.FOLD_STATE -> "android.hardware.sensor.hinge_angle"
        PhoneSensor.STEPS -> PackageManager.FEATURE_SENSOR_STEP_COUNTER
        else -> null
    }
}
