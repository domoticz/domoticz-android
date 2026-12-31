package nl.hnogames.domoticz.sensors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class OverdueTest {
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour
    private val start = 100 * day

    private var stored: String? = null
    private var moment = Moment(start, 10 * hour, 3)
    private val store = SensorStore(object : SensorPrefs {
        override fun get(key: String) = stored
        override fun put(key: String, value: String): Boolean {
            stored = value
            return true
        }
    }) { moment }

    /** [time] passes; the clock is also set [jump] further. */
    private fun pass(time: Long, jump: Long = 0) {
        moment = moment.copy(wall = moment.wall + time + jump, up = moment.up + time)
    }

    private fun overdue(paused: Boolean = false) = SensorPolicy.overdue(store.state()!!, paused, moment)

    private fun good() {
        store.setOn(true)
        store.setResult(SensorResult.OK, moment.wall)
    }

    @Test
    fun aRunWhichBreaksIsToldAsFailed() {
        good()
        assertThrows(IllegalStateException::class.java) {
            store.keepingBreak({ moment.wall }, { false }) { error("broke") }
        }
        assertEquals(SensorResult.FAILED, store.state()!!.lastResult)

        good()
        assertThrows(IllegalStateException::class.java) {
            store.keepingBreak({ moment.wall }, { true }) { error("stopped") }
        }
        assertEquals(SensorResult.OK, store.state()!!.lastResult)
        assertTrue(java.io.File("src/main/java/nl/hnogames/domoticz/sensors/SensorWorker.kt").readText()
            .contains("store.keepingBreak("))
    }

    @Test
    fun table() {
        val cases = listOf<Triple<String, Boolean, () -> Unit>>(
            Triple("an hour is not late", false) { pass(hour) },
            Triple("more than that is", true) { pass(hour + 1) },
            Triple("after a day with nothing to send", false) {
                pass(day)
                store.heard(moment.wall)
                pass(15 * minute)
            },
            Triple("a shorter interval", false) {
                store.setInterval(60)
                pass(2 * hour)
                store.setInterval(15)
            },
            Triple("the same interval again hides nothing", true) {
                pass(2 * hour)
                store.setInterval(15)
            },
            Triple("turned off and on", false) {
                pass(day)
                store.setOn(false)
                store.setOn(true)
            },
            Triple("another server", false) {
                pass(day)
                store.setServer("other", "Other")
            },
            Triple("the clock jumped forward", false) { pass(15 * minute, jump = day) },
            Triple("the clock was set back", true) { pass(2 * hour, jump = -day) },
            Triple("after a restart the clock counts", true) {
                pass(2 * hour)
                moment = moment.copy(up = 2 * hour, boot = 4)
            },
            Triple("a phone which was off over night missed nothing yet", false) {
                pass(10 * hour)
                moment = moment.copy(up = minute, boot = 4)
            },
            Triple("after a restart with the clock far back", true) {
                moment = Moment(start - day, 2 * hour, 4)
            },
            Triple("shortly after a restart", false) { moment = Moment(start + 5 * minute, minute, 4) },
        )
        for ((name, expected, change) in cases) {
            stored = null
            moment = Moment(start, 10 * hour, 3)
            good()
            change()
            assertEquals(name, expected, overdue())
        }
    }

    @Test
    fun dataOfAnEarlierVersionGoesByTheLastValueSent() {
        val sent = """"servers":[{"id":"h","name":"Home","devices":{"charging":{"name":"a","sent":{"n":1,"s":"","t":$start}}}}]"""
        stored = """{"on":true,$sent}"""
        pass(2 * hour)
        assertEquals(true, overdue())
        stored = """{"on":true}"""
        assertEquals(false, overdue())
    }

    @Test
    fun runsWhichHappenButFailAreNoSilence() {
        good()
        repeat(20) {
            pass(15 * minute)
            store.runStarted(false)
            store.setResult(SensorResult.NO_CONNECTION, moment.wall)
        }
        assertEquals(false, overdue())
        assertEquals(0L, store.state()!!.stopped)
    }

    @Test
    fun aSilenceSeenBeforeARestartIsKept() {
        good()
        pass(2 * day)
        // the app's process starts
        store.noteSilence(false)
        moment = Moment(moment.wall + 10 * hour, 2 * hour, 4)
        store.runStarted(false)
        assertEquals(2 * day, store.state()!!.stopped)
    }

    @Test
    fun aNightWithThePhoneOffIsNoWarning() {
        good()
        pass(15 * minute)
        store.noteSilence(false)
        moment = Moment(moment.wall + 10 * hour, minute, 4)
        store.noteSilence(false)
        store.runStarted(false)
        assertEquals(0L, store.state()!!.stopped)
    }

    @Test
    fun onlyWhileSomethingIsSent() {
        good()
        PhoneSensor.values().forEach { store.setChoice(it, it == PhoneSensor.CHARGER) }
        pass(day)
        assertEquals(true, overdue())
        assertEquals(false, overdue(paused = true))
    }
}
