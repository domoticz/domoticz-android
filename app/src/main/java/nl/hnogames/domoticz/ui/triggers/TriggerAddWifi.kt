package nl.hnogames.domoticz.ui.triggers

import android.annotation.SuppressLint
import android.content.Context
import android.net.wifi.WifiManager
import nl.hnogames.domoticz.containers.WifiInfo
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionGate
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.WifiTransition

/**
 * The pure parts of adding a Wi-Fi trigger: the SSID the worker will match, what the "Choose a network" step offers, the
 * "already added" check, the suggested name and the entry to store. The id of a Wi-Fi entry is the plain SSID (no quotes), as
 * the old screen stored it.
 */
object TriggerAddWifi {
    /** The SSID to store for a chosen or typed [raw] name, or null when it is unusable. Same rule as [WifiTransition] matches with. */
    fun normalize(raw: String?): String? = WifiTransition.normalizeSsid(raw)

    /**
     * What the network step shows. [connected] is the current network (null: unknown or not permitted), [networks] the
     * other scanned ones. [wifiOff] and [needsLocation] say which help to show; "enter a name" is always possible.
     */
    data class Options(val connected: String?, val networks: List<String>, val wifiOff: Boolean, val needsLocation: Boolean)

    /**
     * The step needs Wi-Fi on and the location permission to read any network name. [connectedRaw] and [scanRaw] are what the
     * system gave (quoted, placeholder or null entries included); they are cleaned and de-duplicated here, the connected
     * network is left out of the list, and the rest is sorted ignoring case.
     */
    fun options(wifiOn: Boolean, locationGranted: Boolean, connectedRaw: String?, scanRaw: List<String?>): Options {
        val readable = wifiOn && locationGranted
        val connected = if (readable) normalize(connectedRaw) else null
        val networks = if (!readable) emptyList()
        else scanRaw.mapNotNull(::normalize).distinct().filter { it != connected }.sortedWith(String.CASE_INSENSITIVE_ORDER)
        return Options(connected, networks, !wifiOn, !locationGranted)
    }

    /** Why a typed network name is refused (see [validateTyped]). */
    enum class TypedError { UNUSABLE, CONTROL_CHARACTER, TOO_LONG }

    /** An SSID is at most 32 bytes (UTF-8 as typed). */
    const val MAX_SSID_BYTES = 32

    /**
     * The check of a typed network name: null when it is fine. A scanned name is never checked here (a nearby access point can
     * name itself anything and must still be choosable and shown, see [TriggerDisplayText]); what the user types must be a plain name.
     * Control characters are refused, the name (as it would be stored, without quotes) must fit 32 UTF-8 bytes.
     */
    fun validateTyped(raw: String?): TypedError? {
        if (raw == null) return TypedError.UNUSABLE
        if (raw.any { it.isISOControl() }) return TypedError.CONTROL_CHARACTER
        val ssid = normalize(raw) ?: return TypedError.UNUSABLE
        if (ssid.toByteArray(Charsets.UTF_8).size > MAX_SSID_BYTES) return TypedError.TOO_LONG
        return null
    }

    /**
     * Whether to tell that the system Location switch is off: scan results need it, even with the permission. Only said when
     * Wi-Fi is on and the permission is there (the other helps cover those cases).
     */
    fun showLocationServicesHint(o: Options, locationServicesOn: Boolean): Boolean = !o.wifiOff && !o.needsLocation && !locationServicesOn

    /** The stored row that already has the network [ssid] (cleaned first), if any. */
    fun existing(rows: List<TriggerRow>, ssid: String?): TriggerRow? = TriggerAddQr.existing(rows, normalize(ssid))

    /** The settings screen to open when Wi-Fi is off: the panel from Android 10, the full settings before. */
    fun settingsAction(sdkInt: Int): String =
        if (sdkInt >= 29) "android.settings.panel.action.WIFI" else "android.settings.WIFI_SETTINGS"

    /** The name offered on the last step: the SSID (made safe to show, see [TriggerNameSuggestion]) and the device. Empty when neither is known. */
    fun suggestion(s: AddTriggerState): String = TriggerNameSuggestion.suggest(TriggerKind.WIFI, s.captured, null, s.deviceName)

    /**
     * The entry for [s], enabled only when [turnOn] is set and a device is linked. [password] is the device password from the
     * link chain (null or blank: none).
     */
    fun entry(s: AddTriggerState, serverId: String?, serverName: String?, password: String?, turnOn: Boolean): WifiInfo =
        WifiInfo().apply {
            ssid = s.captured
            name = s.name.trim()
            switchIdx = if (s.hasDevice) s.deviceIdx else 0
            switchName = if (s.hasDevice) s.deviceName else null
            value = if (s.hasDevice) s.value else null
            isSceneOrGroup = s.hasDevice && s.isSceneOrGroup
            switchPassword = if (s.hasDevice) password.orEmpty() else ""
            isEnabled = turnOn && s.enabledOnSave
            this.serverId = serverId
            this.serverName = serverName
        }
}

/** Reads what the system shows about Wi-Fi, once per call: no scan is started (Android 10+ throttles it), only the last results are used. */
object TriggerWifiReader {
    class Snapshot(val wifiOn: Boolean, val locationGranted: Boolean, val connectedRaw: String?, val scanRaw: List<String?>)

    // guarded by PermissionGate
    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun read(context: Context): Snapshot {
        val app = context.applicationContext
        val wifi = app.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val granted = PermissionGate.hasForeground(app, Feature.WIFI_TRIGGER)
        val on = wifi?.isWifiEnabled == true
        if (wifi == null || !on || !granted) return Snapshot(on, granted, null, emptyList())
        val connected = try {
            wifi.connectionInfo?.ssid
        } catch (e: RuntimeException) {
            null
        }
        val scans = try {
            wifi.scanResults.map { it.SSID }
        } catch (e: RuntimeException) {
            emptyList()
        }
        return Snapshot(true, true, connected, scans)
    }
}
