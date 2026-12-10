package nl.hnogames.domoticz.ui.device.spark

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executor

class SparkRepositoryTest {
    private val min = 60_000L

    private class FakeClock(var t: Long = 1_000_000_000L) : Clock {
        override fun now() = t
    }

    private class FakeFetcher : Fetcher {
        val pending = ArrayList<Pair<SparkRequestKey, (FetchOutcome) -> Unit>>()
        val started = ArrayList<SparkRequestKey>()
        var inFlight = 0
        var maxInFlight = 0
        override fun fetch(key: SparkRequestKey, onResult: (FetchOutcome) -> Unit) {
            started.add(key)
            inFlight++
            maxInFlight = maxOf(maxInFlight, inFlight)
            pending.add(key to { o -> inFlight--; onResult(o) })
        }

        fun answer(index: Int = 0, outcome: FetchOutcome = rows()) {
            pending.removeAt(index).second(outcome)
        }
    }

    private class FakeStore(val clock: Clock) : SparkStore {
        val series = HashMap<SparkRequestKey, Pair<List<SparkPoint>, Long>>()
        val negative = HashMap<SparkRequestKey, Long>()
        override fun get(key: SparkRequestKey) = series[key]?.let { SparkResult(it.first, clock.now() - it.second) }
        override fun put(key: SparkRequestKey, series: List<SparkPoint>) {
            this.series[key] = series to clock.now()
        }

        override fun putNegative(key: SparkRequestKey) {
            negative[key] = clock.now()
        }

        override fun negativeAgeMs(key: SparkRequestKey) = negative[key]?.let { clock.now() - it }
    }

    private class Env(var foreground: Boolean = true, var dataSaver: Boolean = false) : SparkEnvironment {
        override fun isForeground() = foreground
        override fun isDataSaver() = dataSaver
    }

    private val direct = Executor { it.run() }
    private val clock = FakeClock()
    private val fetcher = FakeFetcher()
    private val store = FakeStore(clock)
    private val env = Env()
    private val repo = SparkRepository(clock, fetcher, store, env, direct, direct)

    private fun key(idx: Int, sensor: String = "temp") = SparkRequestKey("srv", idx, sensor)

    companion object {
        fun rows() = FetchOutcome.Rows(
            listOf(
                RawPoint("2024-05-01 10:00", mapOf("te" to "10", "v" to "10", "mm" to "10")),
                RawPoint("2024-05-01 10:30", mapOf("te" to "12", "v" to "12", "mm" to "12")),
            )
        )
    }

    @Test
    fun atMostTwoFetchesRunAndTheQueueDrainsInOrder() {
        val got = ArrayList<Int>()
        for (i in 1..5) repo.request(this, key(i)) { got.add(i) }
        assertEquals(listOf(key(1), key(2)), fetcher.started)
        fetcher.answer()
        assertEquals(listOf(key(1), key(2), key(3)), fetcher.started)
        while (fetcher.pending.isNotEmpty()) fetcher.answer()
        assertEquals(5, fetcher.started.size)
        assertEquals(2, fetcher.maxInFlight)
        assertEquals(listOf(1, 2, 3, 4, 5), got.sorted())
    }

    @Test
    fun duplicatesShareOneFetchAndAllGetTheResult() {
        val a = ArrayList<SparkResult>()
        val b = ArrayList<SparkResult>()
        repo.request("a", key(1)) { a.add(it) }
        repo.request("b", key(1)) { b.add(it) }
        assertEquals(1, fetcher.started.size)
        fetcher.answer()
        assertEquals(1, a.size)
        assertEquals(1, b.size)
        assertEquals(2, a[0].series.size)
    }

    @Test
    fun errorAndNoDataWriteTheNegativeCacheAndStopFurtherFetches() {
        repo.request(this, key(1)) {}
        fetcher.answer(outcome = FetchOutcome.Failed(false))
        repo.request(this, key(2)) {}
        fetcher.answer(outcome = FetchOutcome.Failed(true))
        assertTrue(store.negative.containsKey(key(1)))
        assertTrue(store.negative.containsKey(key(2)))
        repo.request(this, key(1)) {}
        assertEquals(2, fetcher.started.size)
        clock.t += 6 * 60 * min
        repo.request(this, key(1)) {}
        assertEquals(3, fetcher.started.size)
    }

    @Test
    fun anEmptyParseIsNegativeToo() {
        repo.request(this, key(1)) {}
        fetcher.answer(outcome = FetchOutcome.Rows(listOf(RawPoint("2024-05-01 10:00", mapOf("zz" to "1")))))
        assertTrue(store.negative.containsKey(key(1)))
        assertNull(store.series[key(1)])
    }

    @Test
    fun staleDataIsServedThenRefreshedWhenVisible() {
        store.put(key(1), listOf(SparkPoint(0, 1f)))
        clock.t += 45 * min
        val got = ArrayList<SparkResult>()
        repo.request(this, key(1)) { got.add(it) }
        assertEquals(1, got.size)
        assertEquals(45 * min, got[0].ageMs)
        assertEquals(1, fetcher.started.size)
        fetcher.answer()
        assertEquals(2, got.size)
        assertEquals(0L, got[1].ageMs)
        assertEquals(2, got[1].series.size)
    }

    @Test
    fun freshDataIsServedWithoutFetching() {
        store.put(key(1), listOf(SparkPoint(0, 1f)))
        clock.t += 10 * min
        val got = ArrayList<SparkResult>()
        repo.request(this, key(1)) { got.add(it) }
        assertEquals(1, got.size)
        assertTrue(fetcher.started.isEmpty())
        // and from memory the second time
        store.series.clear()
        repo.request(this, key(1)) { got.add(it) }
        assertEquals(2, got.size)
        assertEquals(10 * min, got[1].ageMs)
    }

    @Test
    fun noFetchInTheBackgroundOrUnderDataSaverButCachedDataIsServed() {
        store.put(key(1), listOf(SparkPoint(0, 1f)))
        clock.t += 90 * min
        env.foreground = false
        val got = ArrayList<SparkResult>()
        repo.request(this, key(1)) { got.add(it) }
        repo.request(this, key(2)) { got.add(it) }
        assertEquals(1, got.size)
        assertTrue(fetcher.started.isEmpty())
        env.foreground = true
        env.dataSaver = true
        repo.request(this, key(2)) { got.add(it) }
        assertTrue(fetcher.started.isEmpty())
    }

    @Test
    fun aQueuedJobIsDroppedWhenTheAppLeavesTheForeground() {
        for (i in 1..3) repo.request(this, key(i)) {}
        env.foreground = false
        fetcher.answer()
        fetcher.answer()
        assertEquals(2, fetcher.started.size)
    }

    @Test
    fun cancelDropsQueuedWorkOfThatOwnerOnly() {
        val ownerA = Any()
        val ownerB = Any()
        repo.request(ownerA, key(1)) {}
        repo.request(ownerA, key(2)) {}
        repo.request(ownerA, key(3)) {}
        repo.request(ownerB, key(4)) {}
        repo.cancel(ownerA)
        fetcher.answer()
        fetcher.answer()
        assertEquals(listOf(key(1), key(2), key(4)), fetcher.started)
    }

    @Test
    fun cancelledOwnerGetsNoResultButTheDataIsCached() {
        val owner = Any()
        var called = false
        repo.request(owner, key(1)) { called = true }
        repo.cancel(owner)
        fetcher.answer()
        assertTrue(!called)
        assertEquals(2, store.series[key(1)]!!.first.size)
        assertEquals(2, repo.peek(key(1))!!.series.size)
    }

    @Test
    fun memoryHoldsAboutTwoHundredEntries() {
        val small = SparkRepository(clock, fetcher, store, env, direct, direct, memoryEntries = 3)
        for (i in 1..4) {
            small.request(this, key(i)) {}
            fetcher.answer()
        }
        assertNull(small.peek(key(1)))
        assertEquals(2, small.peek(key(4))!!.series.size)
    }
}
