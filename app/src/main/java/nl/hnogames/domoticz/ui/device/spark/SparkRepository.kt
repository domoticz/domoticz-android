package nl.hnogames.domoticz.ui.device.spark

import java.util.WeakHashMap
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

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

    /** The server had no rows ("No Data found", [noData] true) or the call failed (an error: offline, timeout). */
    data class Failed(val noData: Boolean) : FetchOutcome()

    /** The fetcher chose not to ask (for example the active server is not the one of the job): nothing is stored. */
    object Dropped : FetchOutcome()
}

fun interface Fetcher {
    fun fetch(key: SparkRequestKey, onResult: (FetchOutcome) -> Unit)
}

/** The persistent side. Called on the repository's I/O executor, never on the main thread. */
interface SparkStore {
    /** The saved series with its age, however old; null when there is none. */
    fun get(key: SparkRequestKey): SparkResult?
    fun put(key: SparkRequestKey, series: List<SparkPoint>)

    /** Notes that a fetch had no data ("No Data found"). Errors are not stored, see [SparkRepository]. */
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
 * A fetch with no data is remembered for [SparkPolicy.NEGATIVE_TTL_MS] in the store and in memory. A fetch that failed
 * (offline, timeout) is remembered for [SparkPolicy.ERROR_TTL_MS], in memory only. After
 * [SparkPolicy.BREAKER_ERRORS] errors in a row all fetching pauses for [SparkPolicy.BREAKER_PAUSE_MS], so an unreachable
 * server is not hit by every card of a scrolling list.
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

    private class Neg(val at: Long, val noData: Boolean)

    private class Waiter(val owner: Any, val cb: (SparkResult) -> Unit)

    private class Job(val key: SparkRequestKey) {
        val waiters = ArrayList<Waiter>()
        var started = false
    }

    private val lock = Any()
    private val memory = object : LinkedHashMap<SparkRequestKey, Mem>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<SparkRequestKey, Mem>?) = size > memoryEntries
    }
    private val negatives = object : LinkedHashMap<SparkRequestKey, Neg>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<SparkRequestKey, Neg>?) = size > NEGATIVE_ENTRIES
    }
    private val jobs = LinkedHashMap<SparkRequestKey, Job>()
    private val queue = ArrayList<Job>()
    private var inFlight = 0
    private var consecutiveErrors = 0
    private var pausedUntil = 0L

    // A cancel bumps the generation of its owner; a request that started before it (and is still on the io thread)
    // sees another generation under the lock and adds no waiter.
    private val ownerGen = WeakHashMap<Any, Int>()
    private var allGen = 0

    /** The series in memory, without any I/O; null when it was not loaded. */
    fun peek(key: SparkRequestKey): SparkResult? = synchronized(lock) {
        memory[key]?.let { SparkResult(it.series, maxOf(0L, clock.now() - it.savedAt)) }
    }

    private class Ticket(val owner: Any, val owned: Int, val all: Int)

    private fun ticket(owner: Any): Ticket = synchronized(lock) { Ticket(owner, ownerGen[owner] ?: 0, allGen) }

    private fun valid(t: Ticket): Boolean = synchronized(lock) { (ownerGen[t.owner] ?: 0) == t.owned && allGen == t.all }

    /** The unexpired negative note in memory, or null. Caller holds no lock. */
    private fun activeNegative(key: SparkRequestKey): Neg? = synchronized(lock) {
        val n = negatives[key] ?: return null
        val age = maxOf(0L, clock.now() - n.at)
        val active = if (n.noData) SparkPolicy.negativeActive(age) else SparkPolicy.errorActive(age)
        if (!active) negatives.remove(key)
        if (active) n else null
    }

    /**
     * Delivers what is known for [key] (possibly stale) to [cb] and, when [SparkPolicy.shouldRefetch] says so for a
     * visible card, fetches a fresh series and delivers that too. [cb] is not called when nothing is known and
     * nothing is fetched.
     */
    fun request(owner: Any, key: SparkRequestKey, cb: (SparkResult) -> Unit) {
        val ticket = ticket(owner)
        val mem = peek(key)
        if (mem != null) {
            main.execute { if (valid(ticket)) cb(mem) }
            io.execute { startIfNeeded(ticket, key, mem.ageMs, cb) }
            return
        }
        // a known "no data" costs no Room read at all
        if (activeNegative(key)?.noData == true) return
        io.execute {
            val saved = try {
                store.get(key)
            } catch (e: Exception) {
                null
            }
            if (saved != null) {
                synchronized(lock) { memory[key] = Mem(saved.series, clock.now() - saved.ageMs) }
                main.execute { if (valid(ticket)) cb(saved) }
            }
            startIfNeeded(ticket, key, saved?.ageMs, cb)
        }
    }

    private fun startIfNeeded(ticket: Ticket, key: SparkRequestKey, ageMs: Long?, cb: (SparkResult) -> Unit) {
        if (!SparkPolicy.shouldRefetch(key.sensor, ageMs, true, env.isForeground(), env.isDataSaver())) return
        if (breakerOpen()) return
        if (activeNegative(key) != null) return
        val negative = try {
            store.negativeAgeMs(key)
        } catch (e: Exception) {
            null
        }
        if (SparkPolicy.negativeActive(negative)) {
            synchronized(lock) { negatives[key] = Neg(clock.now() - negative!!, true) }
            return
        }
        val toStart = ArrayList<Job>()
        synchronized(lock) {
            if ((ownerGen[ticket.owner] ?: 0) != ticket.owned || allGen != ticket.all) return
            val job = jobs.getOrPut(key) { Job(key).also { queue.add(it) } }
            if (job.waiters.none { it.owner === ticket.owner }) job.waiters.add(Waiter(ticket.owner, cb))
            pump(toStart)
        }
        toStart.forEach { fetch(it) }
    }

    private fun breakerOpen(): Boolean = synchronized(lock) { clock.now() < pausedUntil }

    /** Moves queued jobs to running while there is room; the caller starts the returned jobs outside the lock. */
    private fun pump(out: MutableList<Job>) {
        while (inFlight < maxInFlight && queue.isNotEmpty()) {
            val job = queue.removeAt(0)
            if (job.waiters.isEmpty()) {
                jobs.remove(job.key)
                continue
            }
            // the app may have gone to the background, or Data Saver on, or the breaker opened, while the job waited
            if (!env.isForeground() || env.isDataSaver() || clock.now() < pausedUntil) {
                jobs.remove(job.key)
                continue
            }
            job.started = true
            inFlight++
            out.add(job)
        }
    }

    private fun fetch(job: Job) {
        val done = AtomicBoolean(false)
        val once = { outcome: FetchOutcome -> if (done.compareAndSet(false, true)) finish(job, outcome) }
        try {
            fetcher.fetch(job.key, once)
        } catch (e: Exception) {
            once(FetchOutcome.Failed(false))
        }
    }

    private fun finish(job: Job, outcome: FetchOutcome) {
        io.execute {
            if (outcome is FetchOutcome.Dropped) {
                val toStart = ArrayList<Job>()
                synchronized(lock) {
                    jobs.remove(job.key)
                    inFlight--
                    pump(toStart)
                }
                toStart.forEach { fetch(it) }
                return@execute
            }
            var series: List<SparkPoint>? = null
            if (outcome is FetchOutcome.Rows) {
                val parsed = SparkMath.downsample(SparkMath.parse(outcome.rows, job.key.sensor))
                if (parsed.isNotEmpty()) series = parsed
            }
            val isError = series == null && outcome is FetchOutcome.Failed && !outcome.noData
            try {
                if (series != null) store.put(job.key, series) else if (!isError) store.putNegative(job.key)
            } catch (e: Exception) {
                // a store that fails only costs the next start a fetch
            }
            val waiters: List<Waiter>
            val toStart = ArrayList<Job>()
            synchronized(lock) {
                val now = clock.now()
                if (series != null) memory[job.key] = Mem(series, now)
                if (series != null) negatives.remove(job.key) else negatives[job.key] = Neg(now, !isError)
                if (isError) {
                    if (++consecutiveErrors >= SparkPolicy.BREAKER_ERRORS) {
                        consecutiveErrors = 0
                        pausedUntil = now + SparkPolicy.BREAKER_PAUSE_MS
                    }
                } else {
                    consecutiveErrors = 0
                }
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
            ownerGen[owner] = (ownerGen[owner] ?: 0) + 1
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
            allGen++
            queue.clear()
            jobs.values.removeAll { !it.started }
            jobs.values.forEach { it.waiters.clear() }
        }
    }

    private companion object {
        const val NEGATIVE_ENTRIES = 500
    }
}
