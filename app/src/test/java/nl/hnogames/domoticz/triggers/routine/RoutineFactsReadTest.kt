package nl.hnogames.domoticz.triggers.routine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime

class RoutineFactsReadTest {
    private val readAt = Instant.parse("2027-01-01T12:00:00Z")
    private val temp = SensorKey(7, "Temp")
    private val needed = FactsNeeded(true, listOf(temp))

    /** The server's clock is ahead of the phone's zone. */
    private val sun = SunAnswer("08:51", "16:31", "2027-01-01 21:00:00")

    private fun devices(vararg rows: String) = SensorAnswer(rows.map { JSONObject(it) }, SensorValues.Units())

    private fun read(row: String, key: SensorKey = temp) =
        RoutineFactsRead.facts(needed, sun, devices(row), readAt).sensors[key]

    @Test fun theAgeOfASensorIsMeasuredOnTheServersClock() {
        val reading = read("""{"idx":"7","Name":"Room","Temp":19.5,"LastUpdate":"2027-01-01 20:30:00"}""")
        assertEquals(SensorReading(19.5, readAt.minusSeconds(1800), "Room", "°C"), reading)
    }

    @Test fun aTimedOutDeviceHasNoValue_andAMissingOneNoReading() {
        val row = """{"idx":"7","Name":"Room","Temp":19.5,"HaveTimeout":true,"LastUpdate":"2027-01-01 20:30:00"}"""
        assertNull(read(row)!!.value)
        assertEquals("Room", read(row)!!.name)
        assertNull(read("""{"idx":"8","Temp":1}"""))
    }

    @Test fun theSunAnswerIsKeptWithTheServersTime() {
        val times = RoutineFactsRead.facts(needed, sun, null, readAt).sun!!
        assertEquals(8 * 60 + 51, times.times.sunrise)
        assertEquals(16 * 60 + 31, times.times.sunset)
        assertEquals(LocalDateTime.parse("2027-01-01T21:00:00"), times.serverTime)
        val polar = RoutineFactsRead.facts(needed, sun.copy(sunrise = "00:00"), null, readAt).sun!!
        assertNull(polar.times.sunrise)
    }

    @Test fun withoutTheServersTimeNothingCounts() {
        val answer = devices("""{"idx":"7","Name":"Room","Temp":19.5,"LastUpdate":"2027-01-01 20:30:00"}""")
        for (time in listOf(null, "", "21:00", "2027-02-30 10:00:00")) {
            assertEquals(CheckFacts(), RoutineFactsRead.facts(needed, sun.copy(serverTime = time), answer, readAt))
        }
    }

    @Test fun oneRequestForAllSensors_andTheResultWaitsForBothAnswers() {
        val asked = mutableListOf<List<Int>>()
        var sunDone: (SunAnswer?) -> Unit = {}
        var devicesDone: (SensorAnswer?) -> Unit = {}
        val source = object : FactsSource {
            override fun sun(done: (SunAnswer?) -> Unit) { sunDone = done }
            override fun devices(idx: List<Int>, done: (SensorAnswer?) -> Unit) {
                asked += idx
                devicesDone = done
            }
        }
        var result: CheckFacts? = null
        val both = FactsNeeded(false, listOf(temp, SensorKey(7, "Humidity"), SensorKey(9, "Temp")))
        RoutineFactsRead.read(both, source, { readAt.toEpochMilli() }) { result = it }
        devicesDone(null)
        assertNull(result)
        sunDone(sun)
        assertEquals(CheckFacts(), result)
        assertEquals(listOf(listOf(7, 9)), asked)
    }
}
