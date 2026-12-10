package nl.hnogames.domoticz.ui.device.spark

import java.util.concurrent.Executor

/** What a sparkline is of: one server, one device idx and a graph sensor string. */
data class SparkRequestKey(val serverKey: String, val idx: Int, val sensor: String)

/** [ageMs] is how long ago [series] was fetched, in phone clock time. */
data class SparkResult(val series: List<SparkPoint>, val ageMs: Long)

fun interface Clock {
    fun now(): Long
}

/** The answer of one graph call; [onResult] is called once, on any thread. */
sealed class FetchOutcome {
    data class Rows(val rows: List<RawPoint>) : FetchOutcome()

    /** The server had no rows ("No Data found") or the call failed. */
    data class Failed(val noData: Boolean) : FetchOutcome()
}

fun interface Fetcher {
    fun fetch(key: SparkRequestKey, onResult: (FetchOutcome) -> Unit)
}

/** The persistent side. Called on the repository's I/O executor, never on the main thread. */
interface SparkStore {
    /** The saved series with its age, however old; null when there is none. */
    fun get(key: SparkRequestKey): SparkResult?
    fun put(key: SparkRequestKey, series: List<SparkPoint>)

    /** Notes that a fetch failed or had no data. */
    fun putNegative(key: SparkRequestKey)

    /** Age of the negative note, null when there is none. */
    fun negativeAgeMs(key: SparkRequestKey): Long?
}

/** What the repository asks of the app at the moment it would start a request. */
interface SparkEnvironment {
    fun isForeground(): Boolean
    fun isDataSaver(): Boolean
}

/**
 * Loads sparklines: memory LRU, then the [SparkStore], then the [Fetcher]. At most [maxInFlight] fetches run at
 * once, requests for the same key share one fetch, and a request is dropped by [cancel] while it waits. Stale data
 * is delivered first and refreshed when the card is visible, the app is in the foreground and Data Saver is off.
 *
 * Callbacks go through [main]; the store is only touched through [io].
 */
class SparkRepository(
    private val clock: Clock,
    private val fetcher: Fetcher,
    private val store: SparkStore,
    private val env: SparkEnvironment,
    private val io: Executor,
    private val main: Executor,
    private val maxInFlight: Int = 2,
    memoryEntries: Int = 200,
) {
    private class Mem(val series: List<SparkPoint>, val savedAt: Long)

    private class Waiter(val owner: Any, val cb: (SparkResult) -> Unit)

    private class Job(val key: SparkRequestKey) {
        val waiters = ArrayList<Waiter>()
        var started = false
    }

    private val lock = Any()
    private val memory = object : LinkedHashMap<SparkRequestKey, Mem>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<SparkRequestKey, Mem>?) = size > memoryEntries
    }
    private val jobs = LinkedHashMap<SparkRequestKey, Job>()
    private val queue = ArrayList<Job>()
    private var inFlight = 0

    /** The series in memory, without any I/O; null when it was not loaded. */
    fun peek(key: SparkRequestKey): SparkResult? = synchronized(lock) {
        memory[key]?.let { SparkResult(it.series, maxOf(0L, clock.now() - it.savedAt)) }
    }

    /**
     * Delivers what is known for [key] (possibly stale) to [cb] and, when [SparkPolicy.shouldRefetch] says so for a
     * visible card, fetches a fresh series and delivers that too. [cb] is not called when nothing is known and
     * nothing is fetched.
     */
    fun request(owner: Any, key: SparkRequestKey, cb: (SparkResult) -> Unit) {
        val mem = peek(key)
        if (mem != null) {
            main.execute { cb(mem) }
            io.execute { startIfNeeded(owner, key, mem.ageMs, cb) }
            return
        }
        io.execute {
            val saved = try {
                store.get(key)
            } catch (e: Exception) {
                null
            }
            if (saved != null) {
                synchronized(lock) { memory[key] = Mem(saved.series, clock.now() - saved.ageMs) }
                main.execute { cb(saved) }
            }
            startIfNeeded(owner, key, saved?.ageMs, cb)
        }
    }

    private fun startIfNeeded(owner: Any, key: SparkRequestKey, ageMs: Long?, cb: (SparkResult) -> Unit) {
        if (!SparkPolicy.shouldRefetch(key.sensor, ageMs, true, env.isForeground(), env.isDataSaver())) return
        val negative = try {
            store.negativeAgeMs(key)
        } catch (e: Exception) {
            null
        }
        if (SparkPolicy.negativeActive(negative)) return
        val toStart = ArrayList<Job>()
        synchronized(lock) {
            val job = jobs.getOrPut(key) { Job(key).also { queue.add(it) } }
            job.waiters.add(Waiter(owner, cb))
            pump(toStart)
        }
        toStart.forEach { fetch(it) }
    }

    /** Moves queued jobs to running while there is room; the caller starts the returned jobs outside the lock. */
    private fun pump(out: MutableList<Job>) {
        while (inFlight < maxInFlight && queue.isNotEmpty()) {
            val job = queue.removeAt(0)
            if (job.waiters.isEmpty()) {
                jobs.remove(job.key)
                continue
            }
            // the app may have gone to the background, or Data Saver on, while the job waited
            if (!env.isForeground() || env.isDataSaver()) {
                jobs.remove(job.key)
                continue
            }
            job.started = true
            inFlight++
            out.add(job)
        }
    }

    private fun fetch(job: Job) {
        try {
            fetcher.fetch(job.key) { outcome -> finish(job, outcome) }
        } catch (e: Exception) {
            finish(job, FetchOutcome.Failed(false))
        }
    }

    private fun finish(job: Job, outcome: FetchOutcome) {
        io.execute {
            var series: List<SparkPoint>? = null
            if (outcome is FetchOutcome.Rows) {
                val parsed = SparkMath.downsample(SparkMath.parse(outcome.rows, job.key.sensor))
                if (parsed.isNotEmpty()) series = parsed
            }
            try {
                if (series != null) store.put(job.key, series) else store.putNegative(job.key)
            } catch (e: Exception) {
                // a store that fails only costs the next start a fetch
            }
            val waiters: List<Waiter>
            val toStart = ArrayList<Job>()
            synchronized(lock) {
                if (series != null) memory[job.key] = Mem(series, clock.now())
                waiters = ArrayList(job.waiters)
                jobs.remove(job.key)
                inFlight--
                pump(toStart)
            }
            if (series != null) {
                val result = SparkResult(series, 0L)
                waiters.forEach { w -> main.execute { w.cb(result) } }
            }
            toStart.forEach { fetch(it) }
        }
    }

    /** Drops the work [owner] queued. A fetch that already runs finishes (its result is cached) but is not delivered. */
    fun cancel(owner: Any) {
        synchronized(lock) {
            val it = jobs.values.iterator()
            while (it.hasNext()) {
                val job = it.next()
                job.waiters.removeAll { w -> w.owner === owner }
                if (job.waiters.isEmpty() && !job.started) {
                    queue.remove(job)
                    it.remove()
                }
            }
        }
    }

    fun cancelAll() {
        synchronized(lock) {
            queue.clear()
            jobs.values.removeAll { !it.started }
            jobs.values.forEach { it.waiters.clear() }
        }
    }
}
