package nl.hnogames.domoticz.ui.sensors

import android.content.pm.PackageManager
import nl.hnogames.domoticz.sensors.PhoneSensor
import org.junit.Assert.assertEquals
import org.junit.Test

class SensorHardwareTest {
    @Test
    fun eachSensorNamesTheHardwareItNeeds() {
        val needed = mapOf(
            PhoneSensor.NFC to PackageManager.FEATURE_NFC,
            PhoneSensor.BLUETOOTH to PackageManager.FEATURE_BLUETOOTH,
            PhoneSensor.BLUETOOTH_DEVICES to PackageManager.FEATURE_BLUETOOTH,
            PhoneSensor.BEACON_SCANNING to PackageManager.FEATURE_BLUETOOTH_LE,
            PhoneSensor.NETWORK_TYPE to PackageManager.FEATURE_TELEPHONY,
            PhoneSensor.SIM_2_OPERATOR to PackageManager.FEATURE_TELEPHONY,
            PhoneSensor.CALL_STATE to PackageManager.FEATURE_TELEPHONY,
            PhoneSensor.WIFI_ON to PackageManager.FEATURE_WIFI,
            PhoneSensor.WIFI_SPEED to PackageManager.FEATURE_WIFI,
            PhoneSensor.WIFI_FREQUENCY to PackageManager.FEATURE_WIFI,
            PhoneSensor.WIFI_SIGNAL to PackageManager.FEATURE_WIFI,
            PhoneSensor.MOBILE_OPERATOR to PackageManager.FEATURE_TELEPHONY,
            PhoneSensor.MOBILE_DATA to PackageManager.FEATURE_TELEPHONY,
            PhoneSensor.DATA_ROAMING to PackageManager.FEATURE_TELEPHONY,
            PhoneSensor.MOBILE_SIGNAL to PackageManager.FEATURE_TELEPHONY,
            PhoneSensor.LIGHT to PackageManager.FEATURE_SENSOR_LIGHT,
            PhoneSensor.AIR_PRESSURE to PackageManager.FEATURE_SENSOR_BAROMETER,
            PhoneSensor.PROXIMITY to PackageManager.FEATURE_SENSOR_PROXIMITY,
            PhoneSensor.FOLD_STATE to "android.hardware.sensor.hinge_angle",
            PhoneSensor.STEPS to PackageManager.FEATURE_SENSOR_STEP_COUNTER,
        )
        for (sensor in PhoneSensor.values()) assertEquals(sensor.name, needed[sensor], SensorHardware.feature(sensor))
    }
}
