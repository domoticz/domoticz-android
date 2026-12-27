package nl.hnogames.domoticz.sensors.source

import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.car.app.connection.CarConnection
import androidx.lifecycle.Observer
import nl.hnogames.domoticz.app.AppController
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionGate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** The radios of this phone. None of this needs a permission the app does not have. */
class AndroidNetworkSource(context: Context) : NetworkSource {
    private val context = context.applicationContext

    private inline fun <reified T : Any> service(): T? = context.getSystemService(T::class.java)

    private fun telephony(): TelephonyManager? =
        if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) service() else null

    // isEnabled needs no permission for an app which targets Android 12 or newer
    @Suppress("MissingPermission")
    override fun bluetoothOn(): Boolean? = service<BluetoothManager>()?.adapter?.isEnabled

    override fun bluetoothDevices(): Int? = AndroidBluetoothDevices(context).count()

    override fun beaconScanning(): Boolean? {
        val app = context as? AppController ?: return null
        // the field is only set once scanning was asked for in this process
        return NetworkMapping.scans(app.beaconManager?.isBound(app) == true, bluetoothOn())
    }

    override fun wifiOn(): Boolean? = service<WifiManager>()?.isWifiEnabled

    // the only way without location access; the name and access point in it are not read
    @Suppress("DEPRECATION")
    override fun wifi(): WifiRaw? =
        service<WifiManager>()?.connectionInfo?.let { WifiRaw(it.linkSpeed, it.frequency, it.rssi) }

    override fun addresses(): List<HostAddress>? {
        val manager = service<ConnectivityManager>() ?: return null
        val properties = manager.getLinkProperties(manager.activeNetwork ?: return null) ?: return null
        return properties.linkAddresses.map { HostAddress(it.address, it.flags) }
    }

    // READ_BASIC_PHONE_STATE from Android 13, else the phone permission
    @Suppress("MissingPermission")
    override fun dataNetworkType(): Int? {
        if (Build.VERSION.SDK_INT < 29 || !PermissionGate.isUsable(context, Feature.SENSOR_NETWORK_TYPE)) return null
        return try {
            telephony()?.dataNetworkType
        } catch (e: SecurityException) {
            null
        }
    }

    @Suppress("MissingPermission")
    override fun secondSimOperator(): String? {
        if (Build.VERSION.SDK_INT < 29 || !PermissionGate.isUsable(context, Feature.SENSOR_PHONE)) return null
        if (telephony() == null) return null
        val subscriptions = service<SubscriptionManager>() ?: return null
        return try {
            val second = subscriptions.getActiveSubscriptionInfoForSimSlotIndex(1) ?: return ""
            // a SIM without a name is not the same as no SIM
            second.carrierName?.toString()?.takeIf { it.isNotBlank() }
        } catch (e: SecurityException) {
            null
        }
    }

    @Suppress("MissingPermission", "DEPRECATION")
    override fun callState(): Int? {
        if (Build.VERSION.SDK_INT < 29 || !PermissionGate.isUsable(context, Feature.SENSOR_PHONE)) return null
        return try {
            telephony()?.callState
        } catch (e: SecurityException) {
            null
        }
    }

    override fun operatorName(): String? = telephony()?.networkOperatorName

    @Suppress("MissingPermission")
    override fun mobileDataOn(): Boolean? = telephony()?.isDataEnabled

    @Suppress("MissingPermission")
    override fun dataRoamingOn(): Boolean? =
        if (Build.VERSION.SDK_INT >= 29) telephony()?.isDataRoamingEnabled else null

    override fun mobileSignals(): List<Int>? =
        if (Build.VERSION.SDK_INT >= 29) telephony()?.signalStrength?.cellSignalStrengths?.map { it.dbm } else null

    /**
     * The library only tells this to an observer, on the main thread. It is removed again, also without an answer.
     * Null when called on the main thread, which cannot wait for itself.
     */
    override fun carConnection(): Int? {
        if (Looper.myLooper() == Looper.getMainLooper()) return null
        val main = Handler(Looper.getMainLooper())
        val answer = AtomicReference<Int?>()
        val latch = CountDownLatch(1)
        val observer = Observer<Int> {
            answer.set(it)
            latch.countDown()
        }
        val type = AtomicReference<androidx.lifecycle.LiveData<Int>?>()
        main.post {
            try {
                val data = CarConnection(context).type
                type.set(data)
                data.observeForever(observer)
            } catch (e: RuntimeException) {
                latch.countDown()
            }
        }
        try {
            latch.await(WAIT_MS, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        } finally {
            // runs after the observer was added
            main.post { type.get()?.removeObserver(observer) }
        }
        return answer.get()
    }

    private companion object {
        const val WAIT_MS = 2_000L
    }
}
