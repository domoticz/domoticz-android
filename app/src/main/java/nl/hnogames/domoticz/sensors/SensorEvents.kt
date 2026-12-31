package nl.hnogames.domoticz.sensors

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.car.app.connection.CarConnection
import androidx.core.content.ContextCompat
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import nl.hnogames.domoticz.billing.EntitlementRepository

/**
 * Changes of the phone which are sent soon after they happen, with the sensors they change. The screen and the lock
 * change too often for the log of Domoticz.
 */
enum class SensorEvent(vararg changed: PhoneSensor) {
    CHARGER(
        PhoneSensor.CHARGING, PhoneSensor.CHARGER, PhoneSensor.BATTERY_STATE, PhoneSensor.BATTERY_POWER,
        PhoneSensor.CHARGE_TIME_LEFT,
    ),
    AUDIO_OUTPUT(PhoneSensor.HEADPHONES),
    RINGER(PhoneSensor.RINGER),
    DO_NOT_DISTURB(PhoneSensor.DO_NOT_DISTURB, PhoneSensor.DO_NOT_DISTURB_MODE),
    POWER_SAVING(PhoneSensor.POWER_SAVING);

    val sensors: List<PhoneSensor> = changed.toList()

    companion object {
        fun sends(state: SensorState?, sensor: PhoneSensor, paused: Boolean): Boolean =
            state != null && state.on && SensorPolicy.sends(sensor, state.chosen(sensor), paused)

        /** The events worth listening for: those of which a sensor is sent. */
        fun wanted(state: SensorState?, paused: Boolean): Set<SensorEvent> {
            if (state == null || !state.on) return emptySet()
            return values().filter { event ->
                event.sensors.any { SensorPolicy.sends(it, state.chosen(it), paused) }
            }.toSet()
        }
    }
}

/** Events which follow each other closely make one run: the first starts the wait. */
class EventBatch(private val later: (Long, () -> Unit) -> Unit, private val run: () -> Unit) {
    private var waiting = false

    fun add() {
        synchronized(this) {
            if (waiting) return
            waiting = true
        }
        later(WAIT_MILLIS) {
            synchronized(this) { waiting = false }
            run()
        }
    }

    companion object {
        const val WAIT_MILLIS = 10_000L
    }
}

/**
 * Android Auto connecting or disconnecting. The first value is how it is when the watching starts: a change only when
 * it differs from what [sent] says the server has, as when the car started the process. [sends] is asked at each
 * change, as premium can end without anything stored changing.
 */
class CarChanges(private val sent: () -> Boolean?, private val sends: () -> Boolean, private val run: () -> Unit) {
    private var last: Int? = null

    fun value(type: Int) {
        val before = last
        last = type
        val changed = if (before != null) before != type
        else sent().let { it != null && it != (type != 0) }
        if (changed && sends()) run()
    }
}

/**
 * Listens while Android keeps the app in memory; nothing here keeps it there. Follows the sensors which are on,
 * through the changes of what is stored.
 */
object SensorEvents {
    private const val TAG = "SensorEvents"
    private val handler = Handler(Looper.getMainLooper())
    private var listening: Set<SensorEvent> = emptySet()
    private var receiver: BroadcastReceiver? = null
    private var audio: AudioDeviceCallback? = null
    private var batch: EventBatch? = null
    private var car: LiveData<Int>? = null
    private var carObserver: Observer<Int>? = null

    /**
     * A Bluetooth device connected or disconnected. The manifest receiver tells this, also to a process which was not
     * running. Its profiles follow a moment later, so the run waits. [done] is run once, when nothing has to be queued
     * any more.
     */
    @JvmStatic
    fun bluetoothChanged(context: Context, done: Runnable) {
        try {
            val state = SensorStore.of(context).state()
            if (SensorEvent.sends(state, PhoneSensor.BLUETOOTH_DEVICES, EntitlementRepository.isPaused())) {
                SensorScheduler.runSoon(context) { done.run() }
                return
            }
        } catch (e: Exception) {
            Log.e(TAG, "Start failed: ${e.javaClass.simpleName}")
        }
        done.run()
    }

    // held here, as the preferences keep their listeners weakly
    private var stored: SharedPreferences.OnSharedPreferenceChangeListener? = null

    /** Called once, when the process starts. Does its work after the start. */
    @JvmStatic
    fun start(context: Context) {
        val app = context.applicationContext
        handler.post {
            if (stored != null) return@post
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> apply(app) }
            stored = listener
            batch = EventBatch({ millis, block -> handler.postDelayed(block, millis) }) {
                SensorScheduler.runNow(app)
            }
            app.getSharedPreferences(SensorStore.FILE, Context.MODE_PRIVATE)
                .registerOnSharedPreferenceChangeListener(listener)
            apply(app)
        }
    }

    /** After a change of premium, which nothing stored tells about. Nothing before [start] has run. */
    fun refresh(context: Context) {
        val app = context.applicationContext
        handler.post { if (stored != null) apply(app) }
    }

    private fun apply(context: Context) {
        // a manifest receiver, so it also follows in a process which listens to nothing else
        CallStateReceiver.sync(context)
        ActivityRegistration.sync(context)
        watchCar(context)
        try {
            val wanted = SensorEvent.wanted(SensorStore.of(context).state(), EntitlementRepository.isPaused())
            if (wanted == listening) return
            stop(context)
            listening = wanted
            listen(context, wanted)
        } catch (e: Exception) {
            Log.e(TAG, "Listening failed: ${e.javaClass.simpleName}")
        }
    }

    /** On the main thread, as observing needs. Not one of [SensorEvent]: a change is sent at once. */
    private fun watchCar(context: Context) {
        try {
            val wanted = sendsCar(context)
            if (wanted == (carObserver != null)) return
            if (!wanted) {
                carObserver?.let { car?.removeObserver(it) }
                car = null
                carObserver = null
                return
            }
            val sent = { SensorStore.of(context).lastSent(PhoneSensor.ANDROID_AUTO)?.let { it.nvalue == 1 } }
            val changes = CarChanges(sent, { sendsCar(context) }) { SensorScheduler.runNow(context) }
            val observer = Observer<Int> { type ->
                try {
                    changes.value(type)
                } catch (e: Exception) {
                    Log.e(TAG, "Car change failed: ${e.javaClass.simpleName}")
                }
            }
            val type = CarConnection(context).type
            type.observeForever(observer)
            car = type
            carObserver = observer
        } catch (e: Exception) {
            Log.e(TAG, "Watching the car failed: ${e.javaClass.simpleName}")
        }
    }

    private fun sendsCar(context: Context): Boolean = SensorEvent.sends(
        SensorStore.of(context).state(), PhoneSensor.ANDROID_AUTO, EntitlementRepository.isPaused(),
    )

    private fun listen(context: Context, events: Set<SensorEvent>) {
        val filter = IntentFilter()
        if (SensorEvent.CHARGER in events) {
            filter.addAction(Intent.ACTION_POWER_CONNECTED)
            filter.addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        if (SensorEvent.RINGER in events) filter.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
        if (SensorEvent.DO_NOT_DISTURB in events) {
            filter.addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
        }
        if (SensorEvent.POWER_SAVING in events) filter.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        if (filter.countActions() > 0) {
            val changes = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    // the last state, repeated on registering, is no change
                    if (!isInitialStickyBroadcast) batch?.add()
                }
            }
            ContextCompat.registerReceiver(context, changes, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            receiver = changes
        }
        if (SensorEvent.AUDIO_OUTPUT in events) {
            val manager = context.getSystemService(AudioManager::class.java) ?: return
            val devices = object : AudioDeviceCallback() {
                // registering reports what is already there
                private var first = true

                override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
                    if (!first) batch?.add()
                    first = false
                }

                override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
                    batch?.add()
                }
            }
            manager.registerAudioDeviceCallback(devices, handler)
            audio = devices
        }
    }

    private fun stop(context: Context) {
        receiver?.let { context.unregisterReceiver(it) }
        receiver = null
        audio?.let { context.getSystemService(AudioManager::class.java)?.unregisterAudioDeviceCallback(it) }
        audio = null
        listening = emptySet()
    }
}
