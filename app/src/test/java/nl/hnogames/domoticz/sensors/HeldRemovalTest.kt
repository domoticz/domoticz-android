package nl.hnogames.domoticz.sensors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HeldRemovalTest {
    private val log = ArrayList<String>()
    private var time = 0L
    private val done = RemovalResult(1, 0, RemovalEnd.DONE)

    /** Runs keep going for the first [busy] tries. */
    private fun run(busy: Int = 0, wasOn: Boolean = true, remove: () -> RemovalResult = { done }): Held {
        var left = busy
        return HeldRemoval.run(
            turnOff = {
                log += "off"
                wasOn
            },
            turnOn = { log += "on" },
            exclusive = { block ->
                if (left-- > 0) {
                    false
                } else {
                    log += "held"
                    block()
                    log += "released"
                    true
                }
            },
            remove = {
                log += "remove"
                remove()
            },
            clock = { time },
            sleep = { time += it },
            waitMillis = 2_000,
        )
    }

    @Test
    fun turnsOffFirstAndRemovesWhileRunsAreHeldBack() {
        val held = run(busy = 2)
        assertEquals(listOf("off", "held", "remove", "released"), log)
        assertEquals(done, held.result)
        assertEquals(true, held.off)
    }

    @Test
    fun aRunWhichKeepsGoingLeavesEverythingAsItWas() {
        val held = run(busy = 100)
        assertEquals(listOf("off", "on"), log)
        assertNull(held.result)
        assertEquals(false, held.off)
    }

    @Test
    fun whatWasOffStaysOff() {
        val held = run(busy = 100, wasOn = false)
        assertEquals(listOf("off"), log)
        assertEquals(false, held.off)
    }

    @Test
    fun aFailureIsAResult() {
        val held = run { throw IllegalStateException() }
        assertEquals(RemovalEnd.FAILED, held.result?.end)
        assertEquals(true, held.off)
    }
}
