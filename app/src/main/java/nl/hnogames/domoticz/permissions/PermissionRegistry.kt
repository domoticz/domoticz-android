package nl.hnogames.domoticz.permissions

import nl.hnogames.domoticz.R

/** Pure description of the permissions every [Feature] needs, per Android version. */
object PermissionRegistry {
    const val FINE = "android.permission.ACCESS_FINE_LOCATION"
    const val COARSE = "android.permission.ACCESS_COARSE_LOCATION"
    const val BACKGROUND = "android.permission.ACCESS_BACKGROUND_LOCATION"
    const val BT_SCAN = "android.permission.BLUETOOTH_SCAN"
    const val BT_CONNECT = "android.permission.BLUETOOTH_CONNECT"
    const val PHONE_STATE = "android.permission.READ_PHONE_STATE"
    const val ACTIVITY = "android.permission.ACTIVITY_RECOGNITION"
    const val CAMERA = "android.permission.CAMERA"
    const val AUDIO = "android.permission.RECORD_AUDIO"
    const val NOTIFICATIONS = "android.permission.POST_NOTIFICATIONS"
    const val LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"
    const val CAR_FUEL = "com.google.android.gms.permission.CAR_FUEL"
    const val CAR_MILEAGE = "com.google.android.gms.permission.CAR_MILEAGE"

    /** Defined by Google's car components, not by Android: a phone without them does not know these. */
    private val MAY_NOT_EXIST = setOf(CAR_FUEL, CAR_MILEAGE)

    private const val API_Q = 29
    private const val API_S = 31
    private const val API_TIRAMISU = 33
    private const val API_LOCAL_NETWORK = 37

    private val LOCATION = listOf(FINE, COARSE)

    @JvmStatic
    fun specFor(feature: Feature, sdkInt: Int): PermissionSpec {
        val bg = if (sdkInt >= API_Q) BACKGROUND else null
        val notifications = if (sdkInt >= API_TIRAMISU) listOf(NOTIFICATIONS) else emptyList()
        return when (feature) {
            Feature.GEOFENCE -> PermissionSpec(
                feature, LOCATION, bg, true, true, emptyList(),
                R.drawable.my_location_24px, R.string.perm_geofence_title,
                R.string.perm_geofence_why, R.string.perm_geofence_denied, R.string.perm_geofence_disclosure
            )
            Feature.WIFI_TRIGGER -> PermissionSpec(
                feature, LOCATION, bg, true, true, emptyList(),
                R.drawable.network_wifi_24px, R.string.perm_wifi_title,
                R.string.perm_wifi_why, R.string.perm_wifi_denied, R.string.perm_wifi_disclosure
            )
            Feature.LOCAL_SSID -> PermissionSpec(
                feature, LOCATION, bg, false, true, emptyList(),
                R.drawable.network_wifi_24px, R.string.perm_local_ssid_title,
                R.string.perm_local_ssid_why, R.string.perm_local_ssid_denied, R.string.perm_local_ssid_disclosure
            )
            Feature.BLUETOOTH_TRIGGER -> PermissionSpec(
                feature, if (sdkInt >= API_S) listOf(BT_CONNECT) else emptyList(), null, false, false, emptyList(),
                R.drawable.bluetooth_24px, R.string.perm_bluetooth_title,
                R.string.perm_bluetooth_why, R.string.perm_bluetooth_denied, 0
            )
            Feature.BEACON -> PermissionSpec(
                feature,
                if (sdkInt >= API_S) listOf(BT_SCAN) + LOCATION else LOCATION,
                bg, false, true, notifications,
                R.drawable.bluetooth_24px, R.string.perm_beacon_title,
                R.string.perm_beacon_why, R.string.perm_beacon_denied, R.string.perm_beacon_disclosure
            )
            Feature.QR_SCAN -> PermissionSpec(
                feature, listOf(CAMERA), null, false, false, emptyList(),
                R.drawable.qr_code_scanner_24px, R.string.perm_camera_title,
                R.string.perm_camera_why, R.string.perm_camera_denied, 0
            )
            Feature.SPEECH -> PermissionSpec(
                feature, listOf(AUDIO), null, false, false, emptyList(),
                R.drawable.mic_24px, R.string.perm_audio_title,
                R.string.perm_audio_why, R.string.perm_audio_denied, 0
            )
            Feature.NOTIFICATIONS -> PermissionSpec(
                feature, notifications, null, false, false, emptyList(),
                R.drawable.notification_important_24px, R.string.perm_notifications_title,
                R.string.perm_notifications_why, R.string.perm_notifications_denied, 0
            )
            Feature.LOCAL_NETWORK -> PermissionSpec(
                feature, if (sdkInt >= API_LOCAL_NETWORK) listOf(LOCAL_NETWORK) else emptyList(),
                null, false, false, emptyList(),
                R.drawable.settings_input_component_24px, R.string.perm_local_network_title,
                R.string.perm_local_network_why, R.string.perm_local_network_denied, 0
            )
            Feature.SENSOR_LOCATION -> PermissionSpec(
                feature, LOCATION, bg, true, true, emptyList(),
                R.drawable.my_location_24px, R.string.perm_sensor_location_title,
                R.string.perm_sensor_location_why, R.string.perm_sensor_location_denied,
                R.string.perm_sensor_location_disclosure
            )
            Feature.SENSOR_BLUETOOTH -> PermissionSpec(
                feature, if (sdkInt >= API_S) listOf(BT_CONNECT) else emptyList(), null, false, false, emptyList(),
                R.drawable.bluetooth_24px, R.string.perm_sensor_bluetooth_title,
                R.string.perm_sensor_bluetooth_why, R.string.perm_sensor_bluetooth_denied, 0
            )
            // never below Android 10: there the permission would also give the IMEI to the app
            Feature.SENSOR_PHONE -> PermissionSpec(
                feature, if (sdkInt >= API_Q) listOf(PHONE_STATE) else emptyList(), null, false, false, emptyList(),
                R.drawable.wifi_tethering_24px, R.string.perm_sensor_phone_title,
                R.string.perm_sensor_phone_why, R.string.perm_sensor_phone_denied, 0
            )
            // from Android 13 READ_BASIC_PHONE_STATE does, which is given without a question
            Feature.SENSOR_NETWORK_TYPE -> PermissionSpec(
                feature, if (sdkInt in API_Q until API_TIRAMISU) listOf(PHONE_STATE) else emptyList(), null, false,
                false, emptyList(), R.drawable.wifi_tethering_24px, R.string.perm_sensor_network_type_title,
                R.string.perm_sensor_network_type_why, R.string.perm_sensor_network_type_denied, 0
            )
            // the sensors which use it are only there from Android 10, where the permission began
            Feature.SENSOR_ACTIVITY -> PermissionSpec(
                feature, if (sdkInt >= API_Q) listOf(ACTIVITY) else emptyList(), null, false, false, emptyList(),
                R.drawable.watch_24px, R.string.perm_sensor_activity_title,
                R.string.perm_sensor_activity_why, R.string.perm_sensor_activity_denied, 0
            )
            Feature.SENSOR_CAR_FUEL -> PermissionSpec(
                feature, listOf(CAR_FUEL), null, false, false, emptyList(),
                R.drawable.battery_charging_90_24px, R.string.perm_sensor_car_fuel_title,
                R.string.perm_sensor_car_fuel_why, R.string.perm_sensor_car_fuel_denied, 0
            )
            Feature.SENSOR_CAR_MILEAGE -> PermissionSpec(
                feature, listOf(CAR_MILEAGE), null, false, false, emptyList(),
                R.drawable.dashboard_24px, R.string.perm_sensor_car_mileage_title,
                R.string.perm_sensor_car_mileage_why, R.string.perm_sensor_car_mileage_denied, 0
            )
        }
    }

    /** Whether this phone knows every permission of [spec]; [exists] is only asked about those it may not know. */
    @JvmStatic
    fun available(spec: PermissionSpec, exists: (String) -> Boolean): Boolean =
        spec.foreground.all { it !in MAY_NOT_EXIST || exists(it) }

    /**
     * Evaluates a spec. [permanentlyDenied] must only return true for a denied permission that was asked
     * before and for which the system no longer shows the dialog.
     */
    @JvmStatic
    fun evaluate(
        spec: PermissionSpec,
        isGranted: (String) -> Boolean,
        permanentlyDenied: (String) -> Boolean
    ): FeatureStatus {
        if (spec.needsNothing) return FeatureStatus.NOT_APPLICABLE

        val missing = spec.requiredForeground.filter { !isGranted(it) }
        if (missing.isNotEmpty()) {
            val approximateOnly = spec.requiresPrecise && FINE in missing && isGranted(COARSE)
            return when {
                approximateOnly -> FeatureStatus.PARTIAL
                missing.any { permanentlyDenied(it) } -> FeatureStatus.PERMANENTLY_DENIED
                else -> FeatureStatus.ASKABLE
            }
        }
        val bg = spec.background
        if (bg != null && spec.backgroundRequired && !isGranted(bg)) return FeatureStatus.PARTIAL
        return FeatureStatus.GRANTED
    }

    /** True when the (optional or required) background permission applies and is not granted. */
    @JvmStatic
    fun backgroundMissing(spec: PermissionSpec, isGranted: (String) -> Boolean): Boolean =
        spec.background != null && !isGranted(spec.background)
}
