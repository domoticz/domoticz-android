package nl.hnogames.domoticz.sensors.source

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import android.os.Looper
import android.os.SystemClock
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

/**
 * Some phones take the request for a profile and never answer it, and its listener stays bound. After two in a row
 * it is left out for some hours. An answer, or Bluetooth seen off, clears that.
 */
class SilentProfiles(private val elapsed: () -> Long) {
    private val misses = HashMap<Int, Int>()
    private val missedAt = HashMap<Int, Long>()

    @Synchronized
    fun ask(profile: Int): Boolean =
        (misses[profile] ?: 0) < MOST_MISSES || elapsed() - (missedAt[profile] ?: 0) >= AGAIN_MS

    @Synchronized
    fun missed(profile: Int) {
        misses[profile] = (misses[profile] ?: 0) + 1
        missedAt[profile] = elapsed()
    }

    @Synchronized
    fun answered(profile: Int) {
        misses.remove(profile)
    }

    @Synchronized
    fun forget() = misses.clear()

    companion object {
        private const val MOST_MISSES = 2
        const val AGAIN_MS = 6 * 60 * 60 * 1000L
    }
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
        if (!adapter.isEnabled) {
            SILENT.forget()
            return 0
        }

        val wanted = mutableListOf(BluetoothProfile.HEADSET, BluetoothProfile.A2DP)
        if (Build.VERSION.SDK_INT >= 29) wanted += BluetoothProfile.HEARING_AID
        if (Build.VERSION.SDK_INT >= 33 && adapter.isLeAudioSupported == BluetoothStatusCodes.FEATURE_SUPPORTED) {
            wanted += BluetoothProfile.LE_AUDIO
        }
        // the two which every phone answers are always asked: without them there is no number
        wanted.removeAll { it !in ALWAYS && !SILENT.ask(it) }
        val answers = ConcurrentHashMap<Int, List<String>>()
        val latch = CountDownLatch(wanted.size)
        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                try {
                    SILENT.answered(profile)
                    answers[profile] = proxy.connectedDevices.map { it.address }
                } catch (e: RuntimeException) {
                    // the permission was just withdrawn, or the service is going; this is the main thread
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
        asked.filter { it !in ALWAYS && it !in answers.keys }.forEach(SILENT::missed)
        val needed = asked.filter { it in ALWAYS }.toSet()
        val gatt = manager.getConnectedDevices(BluetoothProfile.GATT).map { it.address }
        return BluetoothCount.of(needed, HashMap(answers), gatt)
    }

    private companion object {
        const val WAIT_MS = 2_000L
        val ALWAYS = setOf(BluetoothProfile.HEADSET, BluetoothProfile.A2DP)
        val SILENT = SilentProfiles(SystemClock::elapsedRealtime)
    }
}
