package nl.hnogames.domoticz.sensors.source

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import android.os.Looper
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionGate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Counts devices over the answers of the profiles. The addresses only tell one device from another, in memory: nothing
 * else of them is kept.
 */
object BluetoothCount {
    /** Null when a profile of [needed] gave no answer: the number would be too low. */
    fun of(needed: Set<Int>, answers: Map<Int, Collection<String>>, gatt: Collection<String>): Int? =
        if (!answers.keys.containsAll(needed)) null else (answers.values.flatten() + gatt).toSet().size
}

/** Asks Android which devices are connected. Blocks, and gives null on the main thread and without the permission. */
class AndroidBluetoothDevices(context: Context) {
    private val context = context.applicationContext

    @SuppressLint("MissingPermission")
    fun count(): Int? {
        if (!PermissionGate.isUsable(context, Feature.SENSOR_BLUETOOTH)) return null
        // the profiles answer on the main thread
        if (Looper.myLooper() == Looper.getMainLooper()) return null
        val manager = context.getSystemService(BluetoothManager::class.java) ?: return null
        val adapter = manager.adapter ?: return null
        if (!adapter.isEnabled) return 0

        val wanted = mutableListOf(BluetoothProfile.HEADSET, BluetoothProfile.A2DP)
        if (Build.VERSION.SDK_INT >= 29) wanted += BluetoothProfile.HEARING_AID
        if (Build.VERSION.SDK_INT >= 33 && adapter.isLeAudioSupported == BluetoothStatusCodes.FEATURE_SUPPORTED) {
            wanted += BluetoothProfile.LE_AUDIO
        }
        val answers = ConcurrentHashMap<Int, List<String>>()
        val latch = CountDownLatch(wanted.size)
        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                try {
                    answers[profile] = proxy.connectedDevices.map { it.address }
                } catch (e: SecurityException) {
                    // the permission was just withdrawn
                } finally {
                    adapter.closeProfileProxy(profile, proxy)
                    latch.countDown()
                }
            }

            override fun onServiceDisconnected(profile: Int) {}
        }
        val asked = wanted.filter { profile ->
            adapter.getProfileProxy(context, listener, profile).also { if (!it) latch.countDown() }
        }
        try {
            latch.await(WAIT_MS, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            return null
        }
        // some phones take the request for hearing aids or LE audio and never answer it
        val needed = asked.filter { it == BluetoothProfile.HEADSET || it == BluetoothProfile.A2DP }.toSet()
        val gatt = manager.getConnectedDevices(BluetoothProfile.GATT).map { it.address }
        return BluetoothCount.of(needed, HashMap(answers), gatt)
    }

    private companion object {
        const val WAIT_MS = 2_000L
    }
}
