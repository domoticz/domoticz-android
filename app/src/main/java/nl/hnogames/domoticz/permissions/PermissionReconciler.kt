package nl.hnogames.domoticz.permissions

import nl.hnogames.domoticz.sensors.ActivityRegistration
import nl.hnogames.domoticz.billing.EntitlementRepository
import android.content.Context
import androidx.annotation.StringRes
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.routines.KindSwitchRules
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.SensorState
import nl.hnogames.domoticz.sensors.SensorStore
import nl.hnogames.domoticz.service.WifiReceiverManager
import nl.hnogames.domoticz.utils.GeoUtils
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerMatch

/**
 * Keeps features and permissions in line. A feature whose switch is on but whose permission was revoked is
 * "paused": the switch stays on, the feature does not run, and it resumes by itself once the permission is
 * granted again (see [onResume]).
 */
object PermissionReconciler {
    private const val STATE_PREFS = "permission_reconciler_state"
    private var noticeShown = false

    /** Whether the user switched the feature on (or, for [Feature.LOCAL_NETWORK], a LAN server is configured). */
    @JvmStatic
    fun isEnabled(context: Context, feature: Feature): Boolean {
        val prefs = SharedPrefUtil(context)
        return when (feature) {
            Feature.GEOFENCE -> prefs.isGeofenceEnabled
            Feature.WIFI_TRIGGER -> prefs.isWifiEnabled
            Feature.BLUETOOTH_TRIGGER -> prefs.isBluetoothEnabled
            Feature.BEACON -> prefs.isBeaconEnabled
            Feature.QR_SCAN -> prefs.isQRCodeEnabled
            Feature.SPEECH -> prefs.isSpeechEnabled
            Feature.NOTIFICATIONS -> prefs.isNotificationsEnabled
            Feature.LOCAL_SSID -> runCatching {
                val servers = StaticHelper.getServerUtil(context).getEnabledServerList()
                servers.any {
                    it.getIsLocalServerAddressDifferent() && !it.getLocalServerSsid().isNullOrEmpty()
                } || (!EntitlementRepository.isPaused() && sensorsUseHomeWifi(SensorStore.of(context).state(), servers))
            }.getOrDefault(false)
            Feature.LOCAL_NETWORK -> LocalNetwork.isNeeded(context)
            Feature.SENSOR_LOCATION, Feature.SENSOR_BLUETOOTH, Feature.SENSOR_PHONE, Feature.SENSOR_NETWORK_TYPE,
            Feature.SENSOR_ACTIVITY, Feature.SENSOR_CAR_FUEL, Feature.SENSOR_CAR_MILEAGE ->
                anySensorNeeds(feature, SensorStore.of(context).state())
        }
    }

    /** Features that are switched on but cannot run because a permission is missing. */
    @JvmStatic
    fun pausedFeatures(context: Context): List<Feature> =
        Feature.values().filter {
            !restsWithPremium(it, EntitlementRepository.isPaused()) && isEnabled(context, it) &&
                !PermissionGate.isUsable(context, it) && PermissionGate.isAvailable(context, it)
        }

    /** What is missing for [feature], for "Paused - needs ...". */
    @JvmStatic
    @StringRes
    fun missingLabel(context: Context, feature: Feature): Int {
        val spec = PermissionGate.spec(feature)
        val missing = spec.requiredForeground.filter { !PermissionGate.isGranted(context, it) }
        return missingLabelOf(missing, PermissionGate.isGranted(context, PermissionRegistry.COARSE))
    }

    internal fun missingLabelOf(missing: List<String>, coarseGranted: Boolean): Int {
        return when {
            missing.isEmpty() -> R.string.perm_need_background
            PermissionRegistry.FINE in missing && coarseGranted -> R.string.perm_need_precise
            PermissionRegistry.FINE in missing || PermissionRegistry.COARSE in missing -> R.string.perm_need_location
            PermissionRegistry.BT_SCAN in missing || PermissionRegistry.BT_CONNECT in missing -> R.string.perm_need_nearby
            PermissionRegistry.PHONE_STATE in missing -> R.string.perm_need_phone
            PermissionRegistry.ACTIVITY in missing -> R.string.perm_need_activity
            PermissionRegistry.CAMERA in missing -> R.string.perm_need_camera
            PermissionRegistry.AUDIO in missing -> R.string.perm_need_microphone
            PermissionRegistry.NOTIFICATIONS in missing -> R.string.perm_need_notifications
            PermissionRegistry.CAR_FUEL in missing -> R.string.perm_need_car_fuel
            PermissionRegistry.CAR_MILEAGE in missing -> R.string.perm_need_car_mileage
            else -> R.string.perm_need_local_network
        }
    }

    @JvmStatic
    @StringRes
    fun nameOf(feature: Feature): Int = when (feature) {
        Feature.GEOFENCE -> R.string.perm_name_geofence
        Feature.WIFI_TRIGGER -> R.string.perm_name_wifi
        Feature.LOCAL_SSID -> R.string.perm_name_local_ssid
        Feature.BLUETOOTH_TRIGGER -> R.string.perm_name_bluetooth
        Feature.BEACON -> R.string.perm_name_beacon
        Feature.QR_SCAN -> R.string.perm_name_qr
        Feature.SPEECH -> R.string.perm_name_speech
        Feature.NOTIFICATIONS -> R.string.perm_name_notifications
        Feature.LOCAL_NETWORK -> R.string.perm_name_local_network
        Feature.SENSOR_LOCATION -> R.string.perm_name_sensor_location
        Feature.SENSOR_BLUETOOTH -> R.string.perm_name_sensor_bluetooth
        Feature.SENSOR_PHONE -> R.string.perm_name_sensor_phone
        Feature.SENSOR_NETWORK_TYPE -> R.string.perm_name_sensor_network_type
        Feature.SENSOR_ACTIVITY -> R.string.perm_name_sensor_activity
        Feature.SENSOR_CAR_FUEL -> R.string.perm_name_sensor_car_fuel
        Feature.SENSOR_CAR_MILEAGE -> R.string.perm_name_sensor_car_mileage
    }

    /**
     * Call when an activity is resumed (the user may have changed permissions in the system settings).
     * Features that became usable again are restarted: geofences are registered again, the Wi-Fi starter is
     * scheduled again. Beacon scanning restarts from the lifecycle callback of the application class.
     */
    @JvmStatic
    fun onResume(context: Context) {
        ActivityRegistration.sync(context)
        // Persisted, because revoking a permission kills the process: the last state must survive a cold start
        val state = context.applicationContext.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
        for (feature in arrayOf(Feature.GEOFENCE, Feature.WIFI_TRIGGER)) {
            val key = "usable_${feature.name}"
            val usable = PermissionGate.isUsable(context, feature)
            val was = if (state.contains(key)) state.getBoolean(key, false) else null
            if (was != usable) state.edit().putBoolean(key, usable).apply()
            // Unknown (first run after install/update): only seed the state, nothing to restart
            if (!shouldRestart(was, usable, isEnabled(context, feature) && !EntitlementRepository.isPaused())) continue
            when (feature) {
                Feature.GEOFENCE -> GeoUtils(context.applicationContext, null).AddGeofences()
                Feature.WIFI_TRIGGER -> {
                    WifiReceiverManager.schedule(context.applicationContext)
                }
                else -> Unit
            }
        }
    }

    /**
     * The non-intrusive notice for paused features, at most once per app session.
     * @return the text for a snackbar, or null when nothing is paused or it was shown already
     */
    @JvmStatic
    fun consumePausedNotice(context: Context): String? {
        if (noticeShown) return null
        val paused = pausedFeatures(context)
        if (paused.isEmpty()) return null
        noticeShown = true
        return if (paused.size == 1) {
            context.getString(
                R.string.perm_paused_notice_one,
                context.getString(nameOf(paused[0])),
                context.getString(missingLabel(context, paused[0]))
            )
        } else {
            context.getString(R.string.perm_paused_notice_many, paused.size)
        }
    }
}

/**
 * While premium has ended the kinds of routines do not run and the sensors with a permission of their own, which are
 * all premium, send nothing. So a missing permission of theirs is nothing to tell.
 */
internal fun restsWithPremium(feature: Feature, paused: Boolean): Boolean =
    paused && (isSensorFeature(feature) || StarterKind.values().any { KindSwitchRules.featureOf(it) == feature })

/** Whether only phone sensors use [feature]. */
internal fun isSensorFeature(feature: Feature): Boolean = PhoneSensor.values().any { it.feature == feature }

/** Whether sensors are sent and one of the chosen ones needs [feature]. */
internal fun anySensorNeeds(
    feature: Feature,
    state: SensorState?,
    featureOf: (PhoneSensor) -> Feature? = { it.feature },
): Boolean = state != null && state.on && PhoneSensor.values().any { featureOf(it) == feature && state.chosen(it) }

/**
 * Whether the home Wi-Fi names of the sensors' server decide if a position may go there: the only address they use is
 * over http, and a location sensor is on.
 */
internal fun sensorsUseHomeWifi(state: SensorState?, servers: List<ServerInfo>): Boolean {
    if (state == null || !state.on || PhoneSensor.values().none { it.location && state.chosen(it) }) return false
    val server = state.server?.let { ServerMatch.find(servers, it.id, it.name) } ?: return false
    if (server.isLocalServerAddressDifferent || server.localServerSsid.isNullOrEmpty()) return false
    val local = server.useOnlyLocal
    if (if (local) server.localServerSecure else server.remoteServerSecure) return false
    val host = LocalNetwork.hostOf(if (local) server.localServerUrl else server.remoteServerUrl) ?: return false
    return !LocalNetwork.isPublicLiteral(host)
}

/** Restart only on a false -> true transition of an enabled feature; an unknown previous state just seeds. */
internal fun shouldRestart(was: Boolean?, usable: Boolean, enabled: Boolean): Boolean =
    was == false && usable && enabled
