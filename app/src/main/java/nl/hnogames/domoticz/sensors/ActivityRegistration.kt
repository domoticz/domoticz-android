package nl.hnogames.domoticz.sensors

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionRequest
import com.google.android.gms.location.SleepSegmentRequest
import nl.hnogames.domoticz.billing.EntitlementRepository
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionGate
import nl.hnogames.domoticz.sensors.source.MovementMapping
import nl.hnogames.domoticz.service.ActivityReceiver
import nl.hnogames.domoticz.utils.PlayServices
import java.util.concurrent.CancellationException

/** Which sleep events are asked for. */
enum class SleepData { BOTH, SEGMENTS, GUESSES }

/** What to listen for: the activity, and which sleep events, or none. */
data class Wanted(val activity: Boolean = false, val sleep: SleepData? = null) {
    companion object {
        /** [usable]: the permission and Play services are there. */
        fun of(state: SensorState?, paused: Boolean, usable: Boolean): Wanted {
            fun sent(sensor: PhoneSensor) = usable && SensorEvent.sends(state, sensor, paused)
            val guesses = sent(PhoneSensor.SLEEP_CONFIDENCE)
            val segments = sent(PhoneSensor.SLEEP_DURATION)
            val sleep = when {
                guesses && segments -> SleepData.BOTH
                segments -> SleepData.SEGMENTS
                guesses -> SleepData.GUESSES
                else -> null
            }
            return Wanted(sent(PhoneSensor.ACTIVITY), sleep)
        }
    }
}

/**
 * One registration with Play services. [call] registers [T], or removes what is there for null. [noted] says whether
 * something may still be registered, also from an earlier process. A call which failed is only made again after a
 * while. Main thread only.
 */
class Registration<T : Any>(
    private val call: (T?, (Boolean) -> Unit) -> Unit,
    private val noted: () -> Boolean,
    private val note: (Boolean) -> Unit,
    private val elapsed: () -> Long,
) {
    private var applied: T? = null
    private var wanted: T? = null
    private var busy = false
    private var failed: Any? = null
    private var failedAt = 0L

    /** Android dropped what was registered, as at a restart of the phone. */
    fun forget() {
        applied = null
        failed = null
    }

    fun sync(next: T?) {
        wanted = next
        if (busy) return
        if (next == null) {
            if (!noted()) {
                applied = null
                return
            }
        } else if (next == applied) {
            return
        }
        val asked: Any = next ?: REMOVE
        if (asked == failed && elapsed() - failedAt < AGAIN_MS) return
        busy = true
        // noted before the call, so that it is removed even when the process ends before the answer
        if (next != null) note(true)
        val done = { ok: Boolean ->
            busy = false
            if (ok) {
                applied = next
                failed = null
                if (next == null) note(false)
            } else {
                applied = null
                failed = asked
                failedAt = elapsed()
            }
            if (wanted != next) sync(wanted)
        }
        try {
            call(next, done)
        } catch (e: RuntimeException) {
            done(false)
        }
    }

    companion object {
        const val AGAIN_MS = 15 * 60 * 1000L
        private const val REMOVE = "remove"
    }
}

/** Keeps what is registered with Play services in line with the movement and sleep sensors. */
object ActivityRegistration {
    const val ACTION_ACTIVITY = "nl.hnogames.domoticz.sensors.ACTIVITY"
    const val ACTION_SLEEP = "nl.hnogames.domoticz.sensors.SLEEP"

    private const val TAG = "ActivityRegistration"
    private const val PREFS = "activity_registration"
    private const val REQUEST_ACTIVITY = 1
    private const val REQUEST_SLEEP = 2
    /** Not ON_FOOT: walking and running say more. */
    internal val ACTIVITIES = listOf(
        MovementMapping.STILL, MovementMapping.WALKING, MovementMapping.RUNNING, MovementMapping.ON_BICYCLE,
        MovementMapping.IN_VEHICLE,
    )

    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private var activity: Registration<Boolean>? = null
    private var sleep: Registration<SleepData>? = null

    /** The permission, an Android version which has it, and Play services. */
    fun isUsable(context: Context): Boolean = Build.VERSION.SDK_INT >= 29 &&
        PermissionGate.isUsable(context, Feature.SENSOR_ACTIVITY) && PlayServices.isAvailable(context)

    @JvmStatic
    fun sync(context: Context) {
        val app = context.applicationContext
        handler.post { apply(app) }
    }

    /**
     * After a restart of the phone or an update of the app: what was registered is registered again. [restarted] is
     * true for the first of these only.
     */
    @JvmStatic
    fun again(context: Context, restarted: Boolean) {
        val app = context.applicationContext
        if (restarted) dropOld(SensorStore.of(app))
        handler.post {
            activity?.forget()
            sleep?.forget()
            apply(app)
        }
    }

    /** The activity from before the phone was off says nothing about now. */
    internal fun dropOld(store: SensorStore) = store.dropEvents(listOf(PhoneSensor.ACTIVITY))

    /** The event sensors of which [wanted] listens for nothing. */
    internal fun unwanted(wanted: Wanted): List<PhoneSensor> {
        val unwanted = ArrayList<PhoneSensor>()
        if (!wanted.activity) unwanted += PhoneSensor.ACTIVITY
        if (wanted.sleep == null || wanted.sleep == SleepData.SEGMENTS) unwanted += PhoneSensor.SLEEP_CONFIDENCE
        if (wanted.sleep == null || wanted.sleep == SleepData.GUESSES) unwanted += PhoneSensor.SLEEP_DURATION
        return unwanted
    }

    private fun apply(context: Context) {
        try {
            val store = SensorStore.of(context)
            val state = store.state() ?: return
            val wanted = Wanted.of(state, EntitlementRepository.isPaused(), isUsable(context))
            // what is not listened for does not come back later
            store.dropEvents(unwanted(wanted))
            val notes = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            fun <T : Any> registration(key: String, call: (T?, (Boolean) -> Unit) -> Unit) = Registration(
                call, { notes.getBoolean(key, false) }, { notes.edit().putBoolean(key, it).apply() },
                SystemClock::elapsedRealtime,
            )
            val activities = activity
                ?: registration<Boolean>("activity") { on, done ->
                    told(store, listOf(PhoneSensor.ACTIVITY), done) { listenToActivity(context, on != null, it) }
                }
                    .also { activity = it }
            val nights = sleep
                ?: registration<SleepData>("sleep") { data, done ->
                    val sensors = listOf(PhoneSensor.SLEEP_CONFIDENCE, PhoneSensor.SLEEP_DURATION)
                    told(store, sensors, done) { listenToSleep(context, data, it) }
                }
                    .also { sleep = it }
            activities.sync(true.takeIf { wanted.activity })
            nights.sync(wanted.sleep)
        } catch (e: Exception) {
            Log.e(TAG, "Registration failed: ${e.javaClass.simpleName}")
        }
    }

    /** Makes [call], and keeps for the pages whether it failed. */
    internal fun told(
        store: SensorStore, sensors: List<PhoneSensor>, done: (Boolean) -> Unit,
        log: (Exception) -> Unit = { Log.e(TAG, "Listening failed: ${it.javaClass.simpleName}") },
        call: ((Exception?) -> Unit) -> Unit,
    ) {
        val answer = { failure: Exception? ->
            if (failure != null) log(failure)
            store.setNotListening(sensors, failure != null)
            done(failure == null)
        }
        try {
            call(answer)
        } catch (e: RuntimeException) {
            answer(e)
        }
    }

    // mutable, as Play services adds the events to the intent; it is explicit
    private fun intent(context: Context, action: String, code: Int): PendingIntent = PendingIntent.getBroadcast(
        context, code, Intent(context, ActivityReceiver::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0),
    )

    @SuppressLint("MissingPermission")
    private fun listenToActivity(context: Context, on: Boolean, done: (Exception?) -> Unit) {
        val client = ActivityRecognition.getClient(context)
        val intent = intent(context, ACTION_ACTIVITY, REQUEST_ACTIVITY)
        val task = if (on) {
            val transitions = ACTIVITIES.map {
                ActivityTransition.Builder().setActivityType(it)
                    .setActivityTransition(ActivityTransition.ACTIVITY_TRANSITION_ENTER).build()
            }
            client.requestActivityTransitionUpdates(ActivityTransitionRequest(transitions), intent)
        } else {
            client.removeActivityTransitionUpdates(intent)
        }
        // a cancelled task has no exception of its own
        task.addOnCompleteListener {
            done(if (it.isSuccessful) null else it.exception ?: CancellationException())
        }
    }

    @SuppressLint("MissingPermission")
    private fun listenToSleep(context: Context, data: SleepData?, done: (Exception?) -> Unit) {
        val client = ActivityRecognition.getClient(context)
        val intent = intent(context, ACTION_SLEEP, REQUEST_SLEEP)
        val task = if (data == null) {
            client.removeSleepSegmentUpdates(intent)
        } else {
            val type = when (data) {
                SleepData.BOTH -> SleepSegmentRequest.SEGMENT_AND_CLASSIFY_EVENTS
                SleepData.SEGMENTS -> SleepSegmentRequest.SEGMENT_EVENTS_ONLY
                SleepData.GUESSES -> SleepSegmentRequest.CLASSIFY_EVENTS_ONLY
            }
            client.requestSleepSegmentUpdates(intent, SleepSegmentRequest(type))
        }
        // a cancelled task has no exception of its own
        task.addOnCompleteListener {
            done(if (it.isSuccessful) null else it.exception ?: CancellationException())
        }
    }

    /** What the receiver got. True when a run should send it now. */
    fun received(context: Context, events: Map<PhoneSensor, PhoneEvent>): Boolean {
        if (events.isEmpty()) return false
        return note(SensorStore.of(context), isUsable(context), EntitlementRepository.isPaused(), events)
    }

    /** Only for a sensor which is sent now. */
    internal fun note(
        store: SensorStore, usable: Boolean, paused: Boolean, events: Map<PhoneSensor, PhoneEvent>,
    ): Boolean {
        if (!usable) return false
        val state = store.state() ?: return false
        val sent = events.filterKeys { SensorEvent.sends(state, it, paused) }
        return sent.isNotEmpty() && store.noteEvents(sent)
    }
}
