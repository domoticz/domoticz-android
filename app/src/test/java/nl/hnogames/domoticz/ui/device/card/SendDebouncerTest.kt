package nl.hnogames.domoticz.ui.device.card

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SendDebouncerTest {
    /** A clock and a scheduler in one: [advance] moves time and runs what became due, in order. */
    private class Fake : DebounceScheduler {
        var now = 0L
        private class Entry(val at: Long, val task: Runnable)

        private val queue = mutableListOf<Entry>()
        val scheduledCount get() = queue.size

        override fun schedule(delayMs: Long, task: Runnable) {
            queue += Entry(now + delayMs, task)
        }

        override fun cancel(task: Runnable) {
            queue.removeAll { it.task === task }
        }

        fun advance(ms: Long) {
            val end = now + ms
            while (true) {
                val next = queue.filter { it.at <= end }.minByOrNull { it.at } ?: break
                queue.remove(next)
                now = maxOf(now, next.at)
                next.task.run()
            }
            now = end
        }
    }

    private val fake = Fake()
    private val sent = mutableListOf<Int>()
    private val debouncer = SendDebouncer(clock = { fake.now }, scheduler = fake) { sent += it }

    @Test
    fun sendsAfterTheIdleTime() {
        debouncer.submit(40)
        fake.advance(699)
        assertEquals(emptyList<Int>(), sent)
        fake.advance(1)
        assertEquals(listOf(40), sent)
        assertNull(debouncer.pending)
    }

    @Test
    fun everySubmitRestartsTheWait() {
        debouncer.submit(10)
        fake.advance(500)
        debouncer.submit(20)
        fake.advance(500) // 1000 after the first, 500 after the second
        assertEquals(emptyList<Int>(), sent)
        fake.advance(200)
        assertEquals(listOf(20), sent)
    }

    @Test
    fun aBurstSendsOnlyTheLastValue() {
        for (v in listOf(10, 20, 30, 40, 50)) {
            debouncer.submit(v)
            fake.advance(100)
        }
        fake.advance(1000)
        assertEquals(listOf(50), sent)
    }

    @Test
    fun separateBurstsSendSeparately() {
        debouncer.submit(10)
        fake.advance(700)
        debouncer.submit(70)
        fake.advance(700)
        assertEquals(listOf(10, 70), sent)
    }

    @Test
    fun flushSendsNowAndNothingLater() {
        debouncer.submit(33)
        debouncer.flush()
        assertEquals(listOf(33), sent)
        fake.advance(2000)
        assertEquals(listOf(33), sent)
        assertEquals(0, fake.scheduledCount)
    }

    @Test
    fun flushWithNothingPendingDoesNothing() {
        debouncer.flush()
        assertEquals(emptyList<Int>(), sent)
    }

    @Test
    fun cancelDropsTheValue() {
        debouncer.submit(33)
        debouncer.cancel()
        fake.advance(2000)
        assertEquals(emptyList<Int>(), sent)
        assertNull(debouncer.pending)
    }

    @Test
    fun theDelayIsConfigurable() {
        val d = SendDebouncer(clock = { fake.now }, scheduler = fake, delayMs = 100) { sent += it }
        d.submit(5)
        fake.advance(100)
        assertEquals(listOf(5), sent)
    }

    @Test
    fun theDefaultIsSevenHundredMilliseconds() {
        assertEquals(700L, SendDebouncer.DEFAULT_DELAY_MS)
    }

    @Test
    fun submitAfterASendSchedulesAgain() {
        debouncer.submit(1)
        fake.advance(700)
        debouncer.submit(2)
        assertEquals(1, fake.scheduledCount)
        fake.advance(700)
        assertEquals(listOf(1, 2), sent)
    }
}
