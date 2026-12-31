package nl.hnogames.domoticz.security

import org.junit.Assert.assertEquals
import org.junit.Test

class PasswordTriesTest {

    private class Memory : PasswordTries.Store {
        override var count = 0
        override var failedAt = 0L
        override fun save(count: Int, failedAt: Long) {
            this.count = count
            this.failedAt = failedAt
        }
    }

    private var now = 1_000_000L
    private val store = Memory()
    private val tries = PasswordTries(store) { now }

    private fun wrong(times: Int) = repeat(times) { tries.wrong() }

    @Test
    fun fiveAreFreeAndThenTheWaitDoublesUpToAQuarter() {
        wrong(4)
        assertEquals(0L, tries.waitMs())
        val waits = (1..8).map {
            tries.wrong()
            val wait = tries.waitMs()
            now += wait
            assertEquals(0L, tries.waitMs())
            wait / 1000
        }
        assertEquals(listOf(30L, 60L, 120L, 240L, 480L, 900L, 900L, 900L), waits)
    }

    @Test
    fun closingTheAppDoesNotEndTheWait() {
        wrong(5)
        now += 10_000
        assertEquals(20_000L, PasswordTries(store) { now }.waitMs())
    }

    @Test
    fun aRestartOfThePhoneStartsTheWaitAgain() {
        wrong(5)
        now = 5_000
        assertEquals(30_000L, tries.waitMs())
        now += 30_000
        assertEquals(0L, tries.waitMs())
    }

    @Test
    fun openingTheLockStartsAnew() {
        wrong(7)
        tries.reset()
        assertEquals(0L, tries.waitMs())
        wrong(4)
        assertEquals(0L, tries.waitMs())
    }
}
