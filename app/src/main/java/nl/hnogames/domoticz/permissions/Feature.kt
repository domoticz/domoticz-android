package nl.hnogames.domoticz.permissions

/** App features that need runtime permissions. */
enum class Feature {
    GEOFENCE,
    WIFI_TRIGGER,
    LOCAL_SSID,
    BLUETOOTH_TRIGGER,
    BEACON,
    QR_SCAN,
    SPEECH,
    NOTIFICATIONS,
    LOCAL_NETWORK,
    /** The phone sensors which tell where the phone is. */
    SENSOR_LOCATION,
    /** The phone sensor which counts the connected Bluetooth devices. */
    SENSOR_BLUETOOTH,
    /** Phone sensors which need the phone permission. */
    SENSOR_PHONE,
    /** The mobile network type sensor: a question up to Android 12 only. */
    SENSOR_NETWORK_TYPE,
    /** Phone sensors about movement and sleep, which need the physical activity permission. */
    SENSOR_ACTIVITY,
    /** Car sensors about fuel, battery and range: a permission which only comes with Android Auto. */
    SENSOR_CAR_FUEL,
    /** The car odometer sensor, as [SENSOR_CAR_FUEL]. */
    SENSOR_CAR_MILEAGE
}

/** Result of evaluating a [Feature] against the granted permissions. */
enum class FeatureStatus {
    /** Everything required is granted (an optional background grant may still be missing). */
    GRANTED,

    /** Approximate location only, or foreground granted while required background access is missing. */
    PARTIAL,

    /** Not granted, the system dialog can (still) be shown. */
    ASKABLE,

    /** Denied and the system will not show the dialog again; only app settings can fix it. */
    PERMANENTLY_DENIED,

    /** The feature needs no permission on this Android version. */
    NOT_APPLICABLE;

    val isUsable: Boolean get() = this == GRANTED || this == NOT_APPLICABLE
}
