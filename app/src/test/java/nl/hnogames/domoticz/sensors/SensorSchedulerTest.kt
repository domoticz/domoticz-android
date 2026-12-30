package nl.hnogames.domoticz.sensors

import androidx.work.ExistingWorkPolicy
import androidx.work.WorkInfo.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.concurrent.thread

class SensorSchedulerTest {
    private fun policy(vararg queued: State, force: Boolean = false) =
        SensorScheduler.nowPolicy(queued.toList(), force)

    @Test
    fun aRunIsNotQueuedBehindOneWhichWaits() {
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, policy())
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, policy(State.SUCCEEDED))
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, policy(State.RUNNING))
        assertEquals(null, policy(State.ENQUEUED))
        assertEquals(null, policy(State.RUNNING, State.BLOCKED))
    }

    @Test
    fun aRunSoonDoesNotStopTheOneWhichIsGoing() {
        fun soon(vararg queued: State) = SensorScheduler.soonPolicy(queued.toList())
        // nothing is going: the wait starts again
        assertEquals(ExistingWorkPolicy.REPLACE, soon())
        assertEquals(ExistingWorkPolicy.REPLACE, soon(State.ENQUEUED))
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, soon(State.RUNNING))
        // the one behind it reads the newest state
        assertEquals(null, soon(State.RUNNING, State.BLOCKED))
    }

    @Test
    fun aCallerIsToldOnlyAfterTheRunIsQueuedAlsoWhenThatFails() {
        val waiting = ArrayList<Runnable>()
        val order = ArrayList<String>()
        SensorScheduler.inQueue({ waiting.add(it) }, { order.add("done") }) { order.add("queued") }
        assertEquals(emptyList<String>(), order)
        waiting.removeAt(0).run()
        assertEquals(listOf("queued", "done"), order)
        order.clear()
        assertThrows(IllegalStateException::class.java) {
            SensorScheduler.inQueue({ it.run() }, { order.add("done") }) { throw IllegalStateException() }
        }
        assertEquals(listOf("done"), order)
    }

    private fun <T> over(value: T) = CompletableFuture.completedFuture(value)

    @Test(timeout = 10_000)
    fun aStuckDatabaseDoesNotHoldTheCaller() {
        fun join(queued: Future<List<State>>, enqueue: () -> Future<*>) = SensorScheduler.join(
            queued, { it }, SensorScheduler::soonPolicy, { enqueue() }, { 10 }, SensorScheduler.Unread(), false,
        )
        // the read times out: the run is queued all the same, and its result is not waited for
        var appended = false
        join(CompletableFuture()) { CompletableFuture<Unit>().also { appended = true } }
        assertTrue(appended)
        assertThrows(TimeoutException::class.java) { join(over(emptyList())) { CompletableFuture<Unit>() } }
        var enqueued = false
        join(over(emptyList())) { over(Unit).also { enqueued = true } }
        assertTrue(enqueued)
    }

    @Test(timeout = 10_000)
    fun aRunWhoseReadTimesOutIsAppendedOnceAndAForcedOneIsNotLost() {
        val unread = SensorScheduler.Unread()
        val policies = ArrayList<ExistingWorkPolicy>()
        val kept = ArrayList<CompletableFuture<Unit>>()
        fun join(force: Boolean = false) = SensorScheduler.join(
            CompletableFuture<List<State>>(), { it }, { SensorScheduler.nowPolicy(it, force) },
            { policies.add(it); CompletableFuture<Unit>().also(kept::add) }, { 0 }, unread, force,
        )
        join()
        join()
        assertEquals(listOf(ExistingWorkPolicy.APPEND_OR_REPLACE), policies)
        // a forced one is not left to one which is not
        join(force = true)
        join(force = true)
        join()
        assertEquals(List(2) { ExistingWorkPolicy.APPEND_OR_REPLACE }, policies)
        // once that is kept, the next one is queued again
        kept.forEach { it.complete(Unit) }
        join()
        assertEquals(3, policies.size)
    }

    @Test
    fun allWaitsShareOneDeadline() {
        var now = 7_000_000_000L
        val left = SensorScheduler.timeLeft(5_000) { now }
        assertEquals(5_000L, left())
        now += 3_000_000_000L
        assertEquals(2_000L, left())
        now += 3_000_000_000L
        assertEquals(0L, left())
    }

    @Test(timeout = 10_000)
    fun aRunWhoseReadFailsIsAppendedAlsoAForcedOne() {
        val policies = ArrayList<ExistingWorkPolicy>()
        val failed = CompletableFuture<List<State>>().apply { completeExceptionally(IllegalStateException()) }
        SensorScheduler.join(
            failed, { it }, { SensorScheduler.nowPolicy(it, true) }, { policies.add(it); over(Unit) },
            { 10 }, SensorScheduler.Unread(), true,
        )
        assertEquals(listOf(ExistingWorkPolicy.APPEND_OR_REPLACE), policies)
    }

    @Test(timeout = 10_000)
    fun anAppendedRunIsWaitedForSoThatTheCallerIsNotStoppedBeforeItIsSaved() {
        val saving = CompletableFuture<Unit>()
        val returned = CountDownLatch(1)
        val caller = thread {
            SensorScheduler.join(
                CompletableFuture<List<State>>(), { it }, SensorScheduler::soonPolicy, { saving },
                { 0 }, SensorScheduler.Unread(), false, { 8_000 },
            )
            returned.countDown()
        }
        assertFalse(returned.await(200, TimeUnit.MILLISECONDS))
        saving.complete(Unit)
        caller.join()
        assertEquals(0L, returned.count)
    }

    @Test
    fun theWaitForATurnCountsAgainstTheDeadlines() {
        var now = 7_000_000_000L
        val waiting = ArrayList<Runnable>()
        var seen: Pair<Long, Long>? = null
        SensorScheduler.inQueueBounded({ waiting.add(it) }, {}, { now }) { left, appendLeft ->
            seen = left() to appendLeft()
        }
        now += 3_000_000_000L
        waiting.removeAt(0).run()
        assertEquals(2_000L to 4_000L, seen)
    }

    @Test
    fun aForcedRunIsNotLost() {
        assertEquals(ExistingWorkPolicy.REPLACE, policy(State.ENQUEUED, force = true))
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, policy(State.RUNNING, State.BLOCKED, force = true))
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, policy(force = true))
    }
}
