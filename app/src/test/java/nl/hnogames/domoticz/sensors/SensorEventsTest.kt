package nl.hnogames.domoticz.sensors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SensorEventsTest {
    private fun state(vararg chosen: PhoneSensor, on: Boolean = true, faster: Boolean = false) = SensorState(
        on, 15, PhoneSensor.values().associateWith { it in chosen }, null, null, null, null, 0, faster = faster,
    )

    @Test
    fun eachEventStartsItsSensors() {
        assertEquals(
            mapOf(
                SensorEvent.CHARGER to listOf(
                    "charging", "charger", "battery_state", "battery_power", "charge_time_left",
                ),
                SensorEvent.AUDIO_OUTPUT to listOf("headphones"),
                SensorEvent.RINGER to listOf("ringer"),
                SensorEvent.DO_NOT_DISTURB to listOf("do_not_disturb", "do_not_disturb_mode"),
                SensorEvent.POWER_SAVING to listOf("power_saving"),
            ),
            SensorEvent.values().associateWith { event -> event.sensors.map { it.id } },
        )
    }

    @Test
    fun onlySensorsWhichAreOnAreListenedFor() {
        val state = state(PhoneSensor.CHARGING, PhoneSensor.RINGER, PhoneSensor.SCREEN_ON, PhoneSensor.PHONE_LOCKED)
        assertEquals(setOf(SensorEvent.CHARGER, SensorEvent.RINGER), SensorEvent.wanted(state, false))
        // a premium sensor which is paused is not listened for
        assertEquals(setOf(SensorEvent.CHARGER), SensorEvent.wanted(state, true))
        assertTrue(SensorEvent.wanted(state(PhoneSensor.CHARGING, on = false), false).isEmpty())
        assertTrue(SensorEvent.wanted(null, false).isEmpty())
    }

    @Test
    fun eventsCloseTogetherMakeOneRun() {
        val waiting = ArrayList<Pair<Long, () -> Unit>>()
        var runs = 0
        val batch = EventBatch({ millis, block -> waiting += millis to block }) { runs++ }
        batch.add()
        batch.add()
        batch.add()
        assertEquals(listOf(10_000L), waiting.map { it.first })
        assertEquals(0, runs)
        waiting.removeAt(0).second()
        assertEquals(1, runs)
        batch.add()
        waiting.removeAt(0).second()
        assertEquals(2, runs)
    }

    @Test
    fun eachChangeOfAndroidAutoMakesOneRun() {
        var sends = true
        var runs = 0
        val changes = CarChanges({ null }, { sends }) { runs++ }
        // how it is when the watching starts
        changes.value(0)
        assertEquals(0, runs)
        changes.value(2)
        changes.value(2)
        assertEquals(1, runs)
        changes.value(0)
        assertEquals(2, runs)
        // the sensor was switched off, or premium ended
        sends = false
        changes.value(2)
        assertEquals(2, runs)
    }

    @Test
    fun theFirstValueRunsOnlyWhenTheServerHasSomethingElse() {
        fun runsAtStart(sent: Boolean?, type: Int): Int {
            var runs = 0
            CarChanges({ sent }, { true }) { runs++ }.value(type)
            return runs
        }
        // the car screen started the process
        assertEquals(1, runsAtStart(false, 2))
        assertEquals(1, runsAtStart(true, 0))
        // a normal start of the app
        assertEquals(0, runsAtStart(false, 0))
        assertEquals(0, runsAtStart(true, 2))
        assertEquals(0, runsAtStart(null, 2))
    }

    @Test
    fun theCarIsWatchedAndLetGo() {
        val events = File("src/main/java/nl/hnogames/domoticz/sensors/SensorEvents.kt").readText()
        val apply = events.substringAfter("private fun apply(context: Context) {").substringBefore("private fun watchCar")
        assertTrue(apply.contains("watchCar(context)"))
        val watch = events.substringAfter("private fun watchCar(context: Context) {")
            .substringBefore("private fun sendsCar")
        assertTrue(watch.contains("carObserver?.let { car?.removeObserver(it) }"))
        assertTrue(watch.contains("type.observeForever(observer)"))
        assertTrue(watch.contains("lastSent(PhoneSensor.ANDROID_AUTO)"))
    }

    @Test
    fun theChainWhileChargingStopsWithTheFeatureOrTheOption() {
        assertTrue(SensorScheduler.goesFaster(state(faster = true)))
        assertFalse(SensorScheduler.goesFaster(state()))
        assertFalse(SensorScheduler.goesFaster(state(on = false, faster = true)))
        assertFalse(SensorScheduler.goesFaster(null))
    }
}
