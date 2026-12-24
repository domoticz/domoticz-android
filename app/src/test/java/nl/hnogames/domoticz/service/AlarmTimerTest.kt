package nl.hnogames.domoticz.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmTimerTest {
    private val posted = LinkedHashMap<Runnable, Long>()
    private val timer = AlarmTimer({ task, delay -> posted[task] = delay }, { posted.remove(it) })
    private var plays = 0
    private var stops = 0

    private fun alarm(seconds: Int = 60, sounding: Boolean = false) =
        timer.start(seconds, sounding, { plays++ }, { stops++ })

    @Test
    fun aHeldAlarmIsStoppedWhenItsTimerDidNotComeInTime() {
        val hold = AlarmHold()
        var stopped = 0
        hold.await(hold.expect(), 10) { stopped++ }
        assertEquals(1, stopped)

        // already stopped, before anyone waits for it
        val alarm = hold.expect()
        hold.settled()
        hold.await(alarm, 60_000) { stopped++ }
        assertEquals(1, stopped)
    }

    @Test
    fun stopsAfterItsDurationWithoutWaiting() {
        alarm(60)
        assertEquals(1, plays)
        assertEquals(0, stops)
        assertEquals(listOf(60_000L), posted.values.toList())
        posted.keys.single().run()
        assertEquals(1, stops)
    }

    @Test
    fun secondAlarmNeitherOverlapsNorExtends() {
        alarm()
        val first = posted.keys.single()
        alarm(sounding = true)
        assertEquals(1, plays)
        assertEquals(first, posted.keys.single())
    }

    @Test
    fun anOlderTimerDoesNotCutTheNextAlarmShort() {
        alarm()
        val first = posted.keys.single()
        alarm()
        assertEquals(1, posted.size)
        assertTrue(first !in posted)
    }

    @Test
    fun cancelRemovesTheStop() {
        alarm()
        timer.cancel()
        assertTrue(posted.isEmpty())
    }

    @Test
    fun noDurationNoTimer() {
        alarm(0)
        assertEquals(1, plays)
        assertTrue(posted.isEmpty())
    }
}
