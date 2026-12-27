package nl.hnogames.domoticz.sensors

import androidx.work.ExistingWorkPolicy
import androidx.work.WorkInfo.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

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

    @Test
    fun aForcedRunIsNotLost() {
        assertEquals(ExistingWorkPolicy.REPLACE, policy(State.ENQUEUED, force = true))
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, policy(State.RUNNING, State.BLOCKED, force = true))
        assertEquals(ExistingWorkPolicy.APPEND_OR_REPLACE, policy(force = true))
    }
}
