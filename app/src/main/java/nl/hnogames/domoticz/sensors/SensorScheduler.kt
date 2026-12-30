package nl.hnogames.domoticz.sensors

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkInfo
import androidx.work.WorkManager
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * The periodic run, the run asked for now and the chain of runs while charging. WorkManager keeps them over a restart
 * and an update.
 */
object SensorScheduler {
    const val PERIODIC_NAME = "phone_sensors"
    const val ONCE_NAME = "phone_sensors_now"
    const val FASTER_NAME = "phone_sensors_charging"
    const val RETRY_NAME = "phone_sensors_retry"
    const val SOON_NAME = "phone_sensors_soon"
    const val KEY_RETRY = "retry"
    const val KEY_FORCE = "force"
    const val KEY_FASTER = "faster"
    const val KEY_SOON = "soon"
    private const val FASTER_MINUTES = 5L
    private const val RETRY_MINUTES = 5L
    private const val SOON_SECONDS = 10L
    /** For all which queueing takes, the wait for its turn too: a broadcast may be held 10 seconds. */
    private const val QUEUE_MS = 5_000L
    /** On top of [QUEUE_MS], for saving a run which is appended without knowing what is queued. */
    private const val APPEND_MS = 2_000L
    private const val TAG = "SensorScheduler"

    private fun constraints() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Schedules as the store says: nothing while the feature is off. Unreadable data changes nothing. */
    fun apply(context: Context) {
        val state = SensorStore.of(context).state() ?: return
        try {
            val work = WorkManager.getInstance(context.applicationContext)
            if (!state.on) {
                work.cancelUniqueWork(PERIODIC_NAME)
                work.cancelUniqueWork(ONCE_NAME)
                work.cancelUniqueWork(FASTER_NAME)
                work.cancelUniqueWork(RETRY_NAME)
                work.cancelUniqueWork(SOON_NAME)
                return
            }
            val request = PeriodicWorkRequest.Builder(
                SensorWorker::class.java, state.intervalMinutes.toLong(), TimeUnit.MINUTES,
            ).setConstraints(constraints()).build()
            work.enqueueUniquePeriodicWork(PERIODIC_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
            if (goesFaster(state)) {
                // no delay for the first one, so that plugging in is noticed soon; a chain which is there is left
                work.enqueueUniqueWork(FASTER_NAME, ExistingWorkPolicy.KEEP, fasterRequest(0))
            } else {
                work.cancelUniqueWork(FASTER_NAME)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Scheduling failed: ${e.javaClass.simpleName}")
        }
    }

    /** Whether the chain of runs while charging should be there. */
    fun goesFaster(state: SensorState?): Boolean = state != null && state.on && state.faster

    private fun fasterRequest(delayMinutes: Long) = OneTimeWorkRequest.Builder(SensorWorker::class.java)
        .setConstraints(
            Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresCharging(true).build(),
        )
        .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
        .setInputData(Data.Builder().putBoolean(KEY_FASTER, true).build())
        .build()

    /** The next run of the chain, appended to the one which is going. */
    fun nextFaster(context: Context) {
        try {
            if (!goesFaster(SensorStore.of(context).state())) return
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(FASTER_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, fasterRequest(FASTER_MINUTES))
        } catch (e: Exception) {
            Log.e(TAG, "Scheduling failed: ${e.javaClass.simpleName}")
        }
    }

    /** One run some minutes after a lost connection. One which already waits is left. */
    fun retryLater(context: Context) {
        try {
            val request = OneTimeWorkRequest.Builder(SensorWorker::class.java)
                .setConstraints(constraints())
                .setInitialDelay(RETRY_MINUTES, TimeUnit.MINUTES)
                .setInputData(Data.Builder().putBoolean(KEY_RETRY, true).build())
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(RETRY_NAME, ExistingWorkPolicy.KEEP, request)
        } catch (e: Exception) {
            Log.e(TAG, "Scheduling failed: ${e.javaClass.simpleName}")
        }
    }

    /** Asks for runs one after the other, so that two never both find nothing queued. */
    private val queue = Executors.newSingleThreadExecutor()

    /** [done] follows [work] on [queue], also when that fails. */
    internal fun inQueue(queue: Executor, done: () -> Unit, work: () -> Unit) {
        queue.execute {
            try {
                work()
            } finally {
                done()
            }
        }
    }

    /** What is left of [total] milliseconds, counted from now and for all waits together; never below 0. */
    internal fun timeLeft(total: Long, nanos: () -> Long = System::nanoTime): () -> Long {
        val end = nanos() + TimeUnit.MILLISECONDS.toNanos(total)
        return { TimeUnit.NANOSECONDS.toMillis(end - nanos()).coerceAtLeast(0) }
    }

    /** As [inQueue], with both deadlines counted from this call, so that the wait for a turn counts too. */
    internal fun inQueueBounded(
        queue: Executor, done: () -> Unit, nanos: () -> Long = System::nanoTime,
        work: (left: () -> Long, appendLeft: () -> Long) -> Unit,
    ) {
        val left = timeLeft(QUEUE_MS, nanos)
        val appendLeft = timeLeft(QUEUE_MS + APPEND_MS, nanos)
        inQueue(queue, done) { work(left, appendLeft) }
    }

    /**
     * The runs of one name which were queued without knowing what is queued. While such a one is not kept yet, another
     * like it is left out, so that they do not pile up behind a stuck database. A forced one is not left out for one
     * which is not forced.
     */
    internal class Unread {
        private var last: Future<*>? = null
        private var forced = false

        /** The run which was queued, or the one it was left to. */
        fun enqueue(force: Boolean, enqueue: () -> Future<*>): Future<*> {
            last?.let { if (!it.isDone && (forced || !force)) return it }
            forced = force
            return enqueue().also { last = it }
        }
    }

    /** Only used on [queue]. */
    private val unread = HashMap<String, Unread>()

    /**
     * Enqueues as [policy] says for the [queued] ones. Each wait is at most what is [left] in milliseconds, so that a
     * stuck database does not hold the caller: then this throws. When what is queued cannot be read, in that time or
     * at all, the run is appended all the same, through [unread], so that it is not lost. It is waited for at most
     * [appendLeft]: Android may stop the caller's process once it is told that this is over.
     */
    internal fun <T> join(
        queued: Future<out List<T>>, state: (T) -> WorkInfo.State,
        policy: (List<WorkInfo.State>) -> ExistingWorkPolicy?, enqueue: (ExistingWorkPolicy) -> Future<*>,
        left: () -> Long, unread: Unread, force: Boolean, appendLeft: () -> Long = left,
    ) {
        fun append() {
            val kept = unread.enqueue(force) { enqueue(ExistingWorkPolicy.APPEND_OR_REPLACE) }
            try {
                kept.get(appendLeft(), TimeUnit.MILLISECONDS)
            } catch (e: TimeoutException) {
                // it stays queued and may still be saved
            }
        }
        val states = try {
            queued.get(left(), TimeUnit.MILLISECONDS).map(state)
        } catch (e: TimeoutException) {
            return append()
        } catch (e: ExecutionException) {
            return append()
        }
        policy(states)?.let { enqueue(it).get(left(), TimeUnit.MILLISECONDS) }
    }

    /**
     * How a run asked for now joins the [queued] ones, or null to leave it to one which waits: without a network they
     * would pile up and all go at once. A forced run is not left out.
     */
    fun nowPolicy(queued: List<WorkInfo.State>, force: Boolean): ExistingWorkPolicy? {
        val waiting = WorkInfo.State.ENQUEUED in queued || WorkInfo.State.BLOCKED in queued
        return when {
            !waiting -> ExistingWorkPolicy.APPEND_OR_REPLACE
            !force -> null
            // replacing would also stop the one which is going
            WorkInfo.State.RUNNING in queued -> ExistingWorkPolicy.APPEND_OR_REPLACE
            else -> ExistingWorkPolicy.REPLACE
        }
    }

    /**
     * How a run in a few seconds joins the [queued] ones, or null to leave it to the one which waits behind the one
     * which is going. Replacing starts the wait again, but would stop one which is sending or creating.
     */
    fun soonPolicy(queued: List<WorkInfo.State>): ExistingWorkPolicy? = when {
        WorkInfo.State.RUNNING !in queued -> ExistingWorkPolicy.REPLACE
        // it reads the phone when it starts, and waits again from the end of this one
        WorkInfo.State.ENQUEUED in queued || WorkInfo.State.BLOCKED in queued -> null
        else -> ExistingWorkPolicy.APPEND_OR_REPLACE
    }

    /**
     * A run in a few seconds, for a change which takes a moment to settle. Another one in that time starts the wait
     * again. [done] as at [runNow].
     */
    fun runSoon(context: Context, done: () -> Unit = {}) {
        try {
            val request = OneTimeWorkRequest.Builder(SensorWorker::class.java)
                .setConstraints(constraints())
                .setInitialDelay(SOON_SECONDS, TimeUnit.SECONDS)
                .setInputData(Data.Builder().putBoolean(KEY_SOON, true).build())
                .build()
            enqueue(context, SOON_NAME, request, ::soonPolicy, done)
        } catch (e: Exception) {
            Log.e(TAG, "Scheduling failed: ${e.javaClass.simpleName}")
            done()
        }
    }

    private fun enqueue(
        context: Context, name: String, request: OneTimeWorkRequest,
        policy: (List<WorkInfo.State>) -> ExistingWorkPolicy?, done: () -> Unit = {}, force: Boolean = false,
    ) {
        val work = WorkManager.getInstance(context.applicationContext)
        inQueueBounded(queue, done) { left, appendLeft ->
            try {
                join(
                    work.getWorkInfosForUniqueWork(name), { it.state }, policy,
                    { work.enqueueUniqueWork(name, it, request).result },
                    left, unread.getOrPut(name) { Unread() }, force, appendLeft,
                )
            } catch (e: Exception) {
                Log.e(TAG, "Scheduling failed: ${e.javaClass.simpleName}")
            }
        }
    }

    /**
     * A run as soon as there is a network; after the one which is going, if any. It is queued on another thread:
     * [done] is told when that is over, for a caller which Android may stop before.
     */
    fun runNow(context: Context, force: Boolean = false, done: () -> Unit = {}) {
        try {
            val request = OneTimeWorkRequest.Builder(SensorWorker::class.java)
                .setConstraints(constraints())
                .setInputData(Data.Builder().putBoolean(KEY_FORCE, force).build())
                .build()
            enqueue(context, ONCE_NAME, request, { nowPolicy(it, force) }, done, force)
        } catch (e: Exception) {
            Log.e(TAG, "Scheduling failed: ${e.javaClass.simpleName}")
            done()
        }
    }
}
