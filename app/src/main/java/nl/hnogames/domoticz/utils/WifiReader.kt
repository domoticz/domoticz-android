package nl.hnogames.domoticz.utils

import android.annotation.SuppressLint
import android.content.Context
import android.net.wifi.WifiManager
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionGate

/** Reads what the system shows about Wi-Fi, once per call: no scan is started (Android 10+ throttles it), only the last results are used. */
object WifiReader {
    class Snapshot(val wifiOn: Boolean, val locationGranted: Boolean, val connectedRaw: String?, val scanRaw: List<String?>)

    /** Names are only read when the foreground permissions of [feature] are granted. */
    // guarded by PermissionGate
    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun read(context: Context, feature: Feature): Snapshot {
        val app = context.applicationContext
        val wifi = app.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val granted = PermissionGate.hasForeground(app, feature)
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
