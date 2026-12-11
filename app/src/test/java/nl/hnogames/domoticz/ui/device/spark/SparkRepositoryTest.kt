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
        var reads = 0
        override fun get(key: SparkRequestKey): SparkResult? {
            reads++
            return read(key)
        }

        private fun read(key: SparkRequestKey) = series[key]?.let { SparkResult(it.first, clock.now() - it.second) }
        override fun put(key: SparkRequestKey, series: List<SparkPoint>) {
            this.series[key] = series to clock.now()
        }

        override fun putNegative(key: SparkRequestKey) {
            negative[key] = clock.now()
        }

        override fun negativeAgeMs(key: SparkRequestKey): Long? {
            reads++
            return negative[key]?.let { clock.now() - it }
        }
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
    fun noDataIsPersistedForSixHours() {
        repo.request(this, key(2)) {}
        fetcher.answer(outcome = FetchOutcome.Failed(true))
        assertTrue(store.negative.containsKey(key(2)))
        repo.request(this, key(2)) {}
        assertEquals(1, fetcher.started.size)
        clock.t += 5 * 60 * min
        repo.request(this, key(2)) {}
        assertEquals(1, fetcher.started.size)
        clock.t += 60 * min + 1
        repo.request(this, key(2)) {}
        assertEquals(2, fetcher.started.size)
    }

    @Test
    fun anErrorIsNotPersistedAndStopsThatCardForThreeMinutes() {
        repo.request(this, key(1)) {}
        fetcher.answer(outcome = FetchOutcome.Failed(false))
        assertTrue(store.negative.isEmpty())
        repo.request(this, key(1)) {}
        assertEquals(1, fetcher.started.size)
        clock.t += 3 * min + 1
        repo.request(this, key(1)) {}
        assertEquals(2, fetcher.started.size)
    }

    @Test
    fun aKnownNoDataCostsNoStoreReads() {
        repo.request(this, key(1)) {}
        fetcher.answer(outcome = FetchOutcome.Failed(true))
        store.reads = 0
        repeat(5) { repo.request(this, key(1)) {} }
        assertEquals(0, store.reads)
        assertEquals(1, fetcher.started.size)
    }

    @Test
    fun noDataFromTheStoreIsNotReadTwiceEither() {
        store.putNegative(key(1))
        repo.request(this, key(1)) {}
        val first = store.reads
        repeat(5) { repo.request(this, key(1)) {} }
        assertEquals(first, store.reads)
        assertTrue(fetcher.started.isEmpty())
    }

    @Test
    fun threeErrorsInARowPauseAllFetchesForFiveMinutes() {
        for (i in 1..3) {
            repo.request(this, key(i)) {}
            fetcher.answer(outcome = FetchOutcome.Failed(false))
        }
        repo.request(this, key(4)) {}
        assertEquals(3, fetcher.started.size)
        clock.t += 5 * min + 1
        repo.request(this, key(4)) {}
        assertEquals(4, fetcher.started.size)
    }

    @Test
    fun aSuccessOrNoDataResetsTheErrorCount() {
        for (i in 1..2) {
            repo.request(this, key(i)) {}
            fetcher.answer(outcome = FetchOutcome.Failed(false))
        }
        repo.request(this, key(3)) {}
        fetcher.answer()
        for (i in 4..5) {
            repo.request(this, key(i)) {}
            fetcher.answer(outcome = FetchOutcome.Failed(false))
        }
        repo.request(this, key(6)) {}
        assertEquals(6, fetcher.started.size)
    }

    @Test
    fun queuedJobsAreDroppedWhenTheBreakerOpens() {
        for (i in 1..5) repo.request(this, key(i)) {}
        fetcher.answer(outcome = FetchOutcome.Failed(false))
        fetcher.answer(outcome = FetchOutcome.Failed(false))
        fetcher.answer(outcome = FetchOutcome.Failed(false))
        assertEquals(4, fetcher.started.size)
        fetcher.answer(outcome = FetchOutcome.Failed(false))
        assertEquals(4, fetcher.started.size)
        assertTrue(fetcher.pending.isEmpty())
    }

    private fun twoClockRepo(wall: FakeClock, mono: FakeClock) =
        SparkRepository(wall, fetcher, store, env, direct, direct, monotonic = mono)

    private fun failServer(r: SparkRepository, server: String, count: Int = 3) {
        for (i in 1..count) {
            r.request(this, SparkRequestKey(server, i, "temp")) {}
            fetcher.answer(outcome = FetchOutcome.Failed(false))
        }
    }

    @Test
    fun aSuccessOnOneServerDoesNotResetTheErrorsOfAnother() {
        val b = { i: Int -> SparkRequestKey("srvB", i, "temp") }
        for (i in 1..2) {
            repo.request(this, b(i)) {}
            fetcher.answer(outcome = FetchOutcome.Failed(false))
        }
        repo.request(this, SparkRequestKey("srvA", 1, "temp")) {}
        fetcher.answer()
        repo.request(this, b(3)) {}
        fetcher.answer(outcome = FetchOutcome.Failed(false))
        val before = fetcher.started.size
        repo.request(this, b(4)) {}
        assertEquals(before, fetcher.started.size)
    }

    @Test
    fun dataSaverTurningOnDuringTheStoreReadStartsNoJob() {
        val flipping = object : SparkStore by store {
            override fun negativeAgeMs(key: SparkRequestKey): Long? {
                env.dataSaver = true
                return null
            }
        }
        val r = SparkRepository(clock, fetcher, flipping, env, direct, direct)
        r.request(this, key(1)) {}
        assertTrue(fetcher.started.isEmpty())
    }

    @Test
    fun errorsOfOneServerDoNotPauseAnother() {
        failServer(repo, "srvA")
        repo.request(this, SparkRequestKey("srvA", 9, "temp")) {}
        assertEquals(3, fetcher.started.size)
        val b = SparkRequestKey("srvB", 1, "temp")
        repo.request(this, b) {}
        assertEquals(b, fetcher.started.last())
        assertEquals(4, fetcher.started.size)
    }

    @Test
    fun errorsAreCountedPerServer() {
        for (i in 1..2) {
            repo.request(this, SparkRequestKey("srvA", i, "temp")) {}
            fetcher.answer(outcome = FetchOutcome.Failed(false))
            repo.request(this, SparkRequestKey("srvB", i, "temp")) {}
            fetcher.answer(outcome = FetchOutcome.Failed(false))
        }
        repo.request(this, SparkRequestKey("srvA", 3, "temp")) {}
        assertEquals(5, fetcher.started.size)
    }

    @Test
    fun aWallClockJumpNeitherEndsNorExtendsTheBreaker() {
        val wall = FakeClock()
        val mono = FakeClock(5_000L)
        val r = twoClockRepo(wall, mono)
        failServer(r, "srv")
        wall.t += 60 * min
        r.request(this, key(9)) {}
        assertEquals(3, fetcher.started.size)
        wall.t -= 120 * min
        mono.t += 5 * min + 1
        r.request(this, key(9)) {}
        assertEquals(4, fetcher.started.size)
    }

    @Test
    fun aMonotonicClockSetBackCannotExtendThePauseBeyondFiveMinutes() {
        val wall = FakeClock()
        val mono = FakeClock(100 * min)
        val r = twoClockRepo(wall, mono)
        failServer(r, "srv")
        mono.t -= 60 * min
        r.request(this, key(9)) {}
        assertEquals(3, fetcher.started.size)
        mono.t += 5 * min + 1
        r.request(this, key(9)) {}
        assertEquals(4, fetcher.started.size)
    }

    @Test
    fun anErrorNoteExpiresOnTheMonotonicClockOnly() {
        val wall = FakeClock()
        val mono = FakeClock(5_000L)
        val r = twoClockRepo(wall, mono)
        r.request(this, key(1)) {}
        fetcher.answer(outcome = FetchOutcome.Failed(false))
        wall.t += 60 * min
        r.request(this, key(1)) {}
        assertEquals(1, fetcher.started.size)
        mono.t += SparkPolicy.ERROR_TTL_MS + 1
        r.request(this, key(1)) {}
        assertEquals(2, fetcher.started.size)
    }

    @Test
    fun cancelAllDropsQueuedJobsAndTheDeliveryOfRunningOnes() {
        val got = ArrayList<Int>()
        for (i in 1..4) repo.request(this, key(i)) { got.add(i) }
        repo.cancelAll()
        fetcher.answer()
        fetcher.answer()
        assertEquals(2, fetcher.started.size)
        assertTrue(got.isEmpty())
        // the answered fetches were cached, and a request after cancelAll works again
        assertEquals(2, repo.peek(key(1))!!.series.size)
        repo.request(this, key(3)) { got.add(3) }
        assertEquals(3, fetcher.started.size)
        fetcher.answer()
        assertEquals(listOf(3), got)
    }

    @Test
    fun aDroppedOutcomeStoresNothingAndFreesTheSlot() {
        val got = ArrayList<SparkResult>()
        for (i in 1..3) repo.request(this, key(i)) { got.add(it) }
        fetcher.answer(outcome = FetchOutcome.Dropped)
        assertTrue(store.negative.isEmpty())
        assertTrue(store.series.isEmpty())
        assertTrue(got.isEmpty())
        assertEquals(3, fetcher.started.size)
        fetcher.answer()
        repo.request(this, key(1)) {}
        assertEquals(4, fetcher.started.size)
    }

    @Test
    fun aFetchThatAnswersTwiceFinishesOnce() {
        for (i in 1..4) repo.request(this, key(i)) {}
        val first = fetcher.pending[0].second
        first(rows())
        first(rows())
        assertEquals(listOf(key(1), key(2), key(3)), fetcher.started)
    }

    @Test
    fun serverKeysDoNotShareMemoryOrJobs() {
        val a = SparkRequestKey("srvA", 1, "temp")
        val b = SparkRequestKey("srvB", 1, "temp")
        repo.request(this, a) {}
        repo.request(this, b) {}
        assertEquals(listOf(a, b), fetcher.started)
        fetcher.answer(0)
        assertEquals(2, repo.peek(a)!!.series.size)
        assertNull(repo.peek(b))
        assertNull(store.series[b])
    }

    @Test
    fun aCancelBetweenTheRequestAndItsIoWorkIsNotLost() {
        val deferred = ArrayList<Runnable>()
        val slow = SparkRepository(clock, fetcher, store, env, { deferred.add(it) }, direct)
        val owner = Any()
        var called = false
        slow.request(owner, key(1)) { called = true }
        slow.cancel(owner)
        while (deferred.isNotEmpty()) deferred.removeAt(0).run()
        assertTrue(fetcher.started.isEmpty())
        assertTrue(!called)
        // a request after the cancel works again
        slow.request(owner, key(1)) { called = true }
        while (deferred.isNotEmpty()) deferred.removeAt(0).run()
        assertEquals(1, fetcher.started.size)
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
