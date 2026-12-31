package nl.hnogames.domoticz.ui.message

import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class PendingMessageTest {
    private var now = 1_000L
    private val pending = PendingMessage { now }
    private val left = Any()
    private val next = Any()
    private val message = AppMessage("Saved")

    @Test
    fun itIsGivenToTheNextScreenOnce() {
        pending.put(message, left)
        assertNull(pending.take(left, false))
        assertSame(message, pending.take(next, false))
        assertNull(pending.take(next, false))
    }

    @Test
    fun itExpires() {
        pending.put(message, left)
        now += PendingMessage.LIFE_MS
        assertNull(pending.take(next, false))
        now = 1_000L
        assertNull(pending.take(next, false))
    }

    @Test
    fun theAppLockKeepsItUntilItIsAnsweredInTime() {
        pending.put(message, left)
        assertNull(pending.take(next, true))
        now += PendingMessage.LIFE_MS - 1
        assertSame(message, pending.take(next, false))
    }

    @Test
    fun aNewerOneTakesItsPlace() {
        val newer = AppMessage("Removed")
        pending.put(message, left)
        pending.put(newer, left)
        assertSame(newer, pending.take(next, false))
    }
}
