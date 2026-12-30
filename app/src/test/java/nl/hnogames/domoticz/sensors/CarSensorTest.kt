package nl.hnogames.domoticz.sensors

import androidx.car.app.hardware.common.CarValue
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.sensors.source.CarFeed
import nl.hnogames.domoticz.sensors.source.CarMapping
import nl.hnogames.domoticz.sensors.source.CarPolling
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarSensorTest {
    private fun <T> value(value: T?, status: Int = CarValue.STATUS_SUCCESS) = CarValue(value, 0, status)

    @Test
    fun onlyAGoodValueCountsAndNothingBecomesZero() {
        val bad = listOf(CarValue.STATUS_UNKNOWN, CarValue.STATUS_UNIMPLEMENTED, CarValue.STATUS_UNAVAILABLE)
        bad.forEach {
            assertNull(CarMapping.percent(value(50f, it)))
            assertNull(CarMapping.rangeKm(value(50f, it)))
            assertNull(CarMapping.odometerKm(value(50f, it)))
            assertNull(CarMapping.flag(value(true, it)))
        }
        for (wrong in listOf(null, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertNull(CarMapping.percent(value(wrong)))
            assertNull(CarMapping.rangeKm(value(wrong)))
            assertNull(CarMapping.odometerKm(value(wrong)))
        }
        assertNull(CarMapping.percent(value(101f)))
        assertNull(CarMapping.flag(value<Boolean>(null)))
    }

    @Test
    fun theRangeComesInMetresAndTheOdometerInKilometres() {
        assertEquals(312L, CarMapping.rangeKm(value(312_400f)))
        assertEquals(45_678L, CarMapping.odometerKm(value(45_678.4f)))
        val unknown = value(0f, CarValue.STATUS_UNIMPLEMENTED)
        // an electric car: no fuel
        assertEquals(
            mapOf(
                PhoneSensor.CAR_BATTERY_LEVEL to 64L, PhoneSensor.CAR_RANGE to 210L, PhoneSensor.CAR_LOW_ENERGY to 0L,
            ),
            CarMapping.energy(unknown, value(63.6f), value(210_000f), value(false)),
        )
        assertEquals(emptyMap<PhoneSensor, Long>(), CarMapping.mileage(unknown))
    }

    @Test
    fun theKeptNumbersAreSentAsTheDeviceTakesThem() {
        fun sent(sensor: PhoneSensor, kept: Long) =
            SensorEncoder.encode(sensor, CarMapping.reading(sensor, kept)!!)!!.let { it.nvalue to it.svalue }
        assertEquals(0 to "64", sent(PhoneSensor.CAR_BATTERY_LEVEL, 64))
        assertEquals(0 to "210", sent(PhoneSensor.CAR_RANGE, 210))
        assertEquals(1 to "", sent(PhoneSensor.CAR_LOW_ENERGY, 1))
        PhoneSensor.values().filter { it.car }.forEach { assertTrue(CarMapping.reading(it, 1) != null) }
    }

    @Test
    fun anOldValueOfTheCarIsNotSentAgain() {
        val last = Sent(0, "210", 0)
        val same = SensorValue(0, "210")
        val later = SendPlan.HEARTBEAT_MS * 10
        PhoneSensor.values().filter { it.car }.forEach {
            assertNull(SendPlan.due(it, last, same, later))
            assertNull(SendPlan.forced(it, true))
        }
        assertEquals(SendPlan.Due.HEARTBEAT, SendPlan.due(PhoneSensor.BATTERY_LEVEL, last, same, later))
        assertEquals(SendPlan.Due.HEARTBEAT, SendPlan.forced(PhoneSensor.BATTERY_LEVEL, true))
        assertEquals(SendPlan.Due.CHANGED, SendPlan.due(PhoneSensor.CAR_RANGE, last, SensorValue(0, "200"), later))
    }

    @Test
    fun onlyWhatIsSentAndAllowedIsAskedFor() {
        val sends = { sensor: PhoneSensor -> sensor != PhoneSensor.CAR_RANGE }
        assertEquals(
            setOf(PhoneSensor.CAR_ODOMETER),
            CarMapping.wanted(sends) { it == Feature.SENSOR_CAR_MILEAGE },
        )
        assertEquals(
            setOf(PhoneSensor.CAR_FUEL_LEVEL, PhoneSensor.CAR_BATTERY_LEVEL, PhoneSensor.CAR_LOW_ENERGY),
            CarMapping.wanted(sends) { it == Feature.SENSOR_CAR_FUEL },
        )
        assertEquals(emptySet<PhoneSensor>(), CarMapping.wanted({ false }) { true })
    }

    /** A car which answers when the test says so. */
    private class Feed(vararg sensors: PhoneSensor, val fails: Boolean = false) {
        var added = 0
        var removed = 0
        lateinit var answer: (Map<PhoneSensor, Long>) -> Unit
        val feed = CarFeed(
            sensors.toSet(),
            add = {
                added++
                answer = it
                if (fails) throw SecurityException()
            },
            remove = { removed++ },
        )
    }

    private val energy = Feed(PhoneSensor.CAR_BATTERY_LEVEL)
    private val mileage = Feed(PhoneSensor.CAR_ODOMETER)
    private val noted = ArrayList<Map<PhoneSensor, Long>>()
    private var wanted = setOf(PhoneSensor.CAR_BATTERY_LEVEL, PhoneSensor.CAR_ODOMETER)

    private fun polling(level: () -> Int = { 3 }, feeds: List<Feed> = listOf(energy, mileage)) =
        CarPolling(feeds.map { it.feed }, level, { wanted }, { noted.add(it) })

    @Test
    fun aListenerIsRemovedAfterAUsableAnswerAndAddedAgainTheNextTime() {
        val polling = polling()
        assertTrue(polling.ask())
        energy.answer(emptyMap())
        assertEquals(0, energy.removed)
        energy.answer(mapOf(PhoneSensor.CAR_BATTERY_LEVEL to 60L, PhoneSensor.CAR_RANGE to 200L))
        assertEquals(1, energy.removed)
        // a second answer on its way is not taken
        energy.answer(mapOf(PhoneSensor.CAR_BATTERY_LEVEL to 61L))
        assertEquals(listOf(mapOf(PhoneSensor.CAR_BATTERY_LEVEL to 60L)), noted)
        // the one which did not answer is removed before it is asked again
        polling.ask()
        assertEquals(2, energy.added)
        assertEquals(2, mileage.added)
        assertEquals(1, mileage.removed)
    }

    @Test
    fun aListenerStaysUntilAllWhatIsWantedOfItHasArrived() {
        val both = Feed(PhoneSensor.CAR_BATTERY_LEVEL, PhoneSensor.CAR_RANGE)
        wanted = setOf(PhoneSensor.CAR_BATTERY_LEVEL, PhoneSensor.CAR_RANGE)
        val polling = polling(feeds = listOf(both))
        polling.ask()
        both.answer(mapOf(PhoneSensor.CAR_BATTERY_LEVEL to 60L))
        assertEquals(0, both.removed)
        both.answer(mapOf(PhoneSensor.CAR_BATTERY_LEVEL to 60L, PhoneSensor.CAR_RANGE to 200L))
        assertEquals(1, both.removed)
        assertEquals(
            listOf(mapOf(PhoneSensor.CAR_BATTERY_LEVEL to 60L), mapOf(PhoneSensor.CAR_RANGE to 200L)), noted,
        )
        // what has not arrived by the next time is asked anew, and nothing stays behind at the end
        polling.ask()
        both.answer(mapOf(PhoneSensor.CAR_RANGE to 190L))
        polling.ask()
        assertEquals(2, both.removed)
        polling.end()
        assertEquals(3, both.added)
        assertEquals(3, both.removed)
    }

    @Test
    fun theEndOfTheSessionRemovesEveryListener() {
        val polling = polling()
        polling.ask()
        polling.end()
        assertEquals(1, energy.removed)
        assertEquals(1, mileage.removed)
        mileage.answer(mapOf(PhoneSensor.CAR_ODOMETER to 5L))
        assertFalse(polling.ask())
        assertEquals(1, mileage.added)
        assertTrue(noted.isEmpty())
    }

    @Test
    fun anOlderCarAndOneWhichNothingIsWantedOfAreNotAsked() {
        assertFalse(polling({ 2 }).ask())
        assertEquals(0, energy.added + mileage.added)
        wanted = emptySet()
        assertTrue(polling({ throw AssertionError() }).ask())
        assertEquals(0, energy.added + mileage.added)
    }

    @Test
    fun whatTheCarThrowsStopsNothing() {
        val refused = Feed(PhoneSensor.CAR_BATTERY_LEVEL, fails = true)
        val polling = polling(feeds = listOf(refused, mileage))
        assertTrue(polling.ask())
        assertEquals(1, mileage.added)
        polling.end()
        assertEquals(1, refused.removed)
        assertTrue(polling({ throw IllegalStateException() }).ask())
    }
}
