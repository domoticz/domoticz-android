package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticz.sensors.source.EventSource
import nl.hnogames.domoticz.sensors.source.MovementMapping
import nl.hnogames.domoticz.sensors.source.PhoneSource
import nl.hnogames.domoticz.sensors.source.SensorReader
import nl.hnogames.domoticz.sensors.source.SleepGuess
import nl.hnogames.domoticz.sensors.source.SleepSegment
import nl.hnogames.domoticz.sensors.source.Transition
import nl.hnogames.domoticz.ui.sensors.SensorHardware
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivitySensorTest {
    private var stored: String? = null
    private var now = 1_000L
    private var boot = 1
    private val store = SensorStore(moment = { Moment(now, boot = boot) }, prefs = object : SensorPrefs {
        override fun get(key: String) = stored
        override fun put(key: String, value: String): Boolean {
            stored = value
            return true
        }
    })

    private val sensor = PhoneSensor.ACTIVITY

    private fun turn(on: Boolean) {
        store.setOn(true)
        store.setChoice(sensor, on)
    }

    private fun note(value: Long, at: Long) = store.noteEvents(mapOf(sensor to PhoneEvent(value, at)))

    @Test
    fun onlyTheNewestEventCounts() {
        turn(true)
        assertTrue(note(7, 500))
        assertEquals(7L, store.event(sensor))
        assertTrue(!note(3, 400))
        assertEquals(7L, store.event(sensor))
        // the same again changes nothing to send
        assertTrue(!note(7, 600))
        assertTrue(note(3, 700))
        assertEquals(3L, store.event(sensor))
    }

    @Test
    fun turningOffForgetsTheEventAndAnOldOneDoesNotReturn() {
        turn(true)
        note(7, 500)
        now = 2_000
        turn(false)
        assertNull(store.event(sensor))
        assertTrue(!note(7, 1_500))
        turn(true)
        assertTrue(!note(7, 1_500))
        assertNull(store.event(sensor))
        assertTrue(note(3, 2_500))
        // the clock was set back: new events are not held back
        now = 100
        turn(false)
        turn(true)
        assertTrue(note(7, 200))
    }

    @Test
    fun theFeatureOffAndADropForgetToo() {
        turn(true)
        note(7, 500)
        now = 2_000
        store.setOn(false)
        assertNull(store.event(sensor))
        turn(true)
        note(7, 2_500)
        store.dropEvents(listOf(sensor))
        assertNull(store.event(sensor))
    }

    @Test
    fun nothingIsKeptForASensorWhichIsOff() {
        store.setOn(true)
        assertTrue(!note(7, 500))
        assertNull(store.event(sensor))
    }

    private fun told(sensor: PhoneSensor, value: Long, at: Long) = mapOf(sensor to PhoneEvent(value, at))

    @Test
    fun onlyAMoveOfTheThresholdIsWorthARun() {
        val guess = PhoneSensor.SLEEP_CONFIDENCE
        store.setOn(true)
        store.setChoice(guess, true)
        fun note(value: Long, at: Long) = store.noteEvents(told(guess, value, at))
        assertTrue(note(50, 1))
        assertTrue(!note(55, 2))
        assertEquals(55L, store.event(guess))
        // small steps add up
        assertTrue(note(60, 3))
        store.setOptions(guess, SensorOptions(factor = 2))
        assertTrue(!note(75, 4))
        assertTrue(note(80, 5))
    }

    @Test
    fun anEventIsOnlyTakenWhileTheSensorIsSent() {
        fun note(usable: Boolean = true, paused: Boolean = false) =
            ActivityRegistration.note(store, usable, paused, told(sensor, 7, 500))
        // the feature is off
        store.setChoice(sensor, true)
        assertTrue(!note())
        store.setOn(true)
        assertTrue(!note(paused = true))
        assertTrue(!note(usable = false))
        assertNull(store.event(sensor))
        assertTrue(note())
        assertEquals(7L, store.event(sensor))
    }

    @Test
    fun whatIsNotListenedForIsDropped() {
        val guess = PhoneSensor.SLEEP_CONFIDENCE
        val night = PhoneSensor.SLEEP_DURATION
        assertEquals(listOf(sensor, guess, night), ActivityRegistration.unwanted(Wanted()))
        assertEquals(listOf(guess, night), ActivityRegistration.unwanted(Wanted(activity = true)))
        assertEquals(listOf(sensor, guess), ActivityRegistration.unwanted(Wanted(sleep = SleepData.SEGMENTS)))
        assertEquals(listOf(sensor, night), ActivityRegistration.unwanted(Wanted(sleep = SleepData.GUESSES)))
        assertEquals(emptyList<PhoneSensor>(), ActivityRegistration.unwanted(Wanted(true, SleepData.BOTH)))
    }

    @Test
    fun onFootIsNotAskedFor() {
        assertTrue(MovementMapping.ON_FOOT !in ActivityRegistration.ACTIVITIES)
    }

    @Test
    fun aRestartOfThePhoneForgetsTheActivityOnly() {
        val night = PhoneSensor.SLEEP_DURATION
        turn(true)
        store.setChoice(night, true)
        note(7, 500)
        store.noteEvents(told(night, 420, 500))
        ActivityRegistration.dropOld(store)
        assertNull(store.event(sensor))
        assertEquals(420L, store.event(night))
    }

    @Test
    fun anActivityFromBeforeARestartIsNotTold() {
        val night = PhoneSensor.SLEEP_DURATION
        turn(true)
        store.setChoice(night, true)
        now = 10_000
        note(7, 9_000)
        store.noteEvents(told(night, 420, 9_000))
        // no word of the restart yet
        boot = 2
        assertNull(store.event(sensor))
        assertEquals(420L, store.event(night))
        // the clock was set back a little: the old time holds nothing back, and the same activity is worth a run
        now = 9_500
        assertTrue(note(7, 8_000))
        assertEquals(7L, store.event(sensor))
    }

    @Test
    fun aClockCorrectionDropsNoActivityOfThisStart() {
        turn(true)
        note(7, 500)
        now = 1_000_000_000
        assertEquals(7L, store.event(sensor))
        now = 1
        assertEquals(7L, store.event(sensor))
    }

    @Test
    fun aRefusedRegistrationIsKeptAndTold() {
        val sensors = listOf(sensor)
        var done: Boolean? = null
        var logged = 0
        fun told(call: ((Exception?) -> Unit) -> Unit) =
            ActivityRegistration.told(store, sensors, { done = it }, { logged++ }, call)
        told { it(IllegalStateException()) }
        assertEquals(false, done)
        assertEquals(setOf(sensor), store.state()!!.notListening)
        told { it(null) }
        assertEquals(true, done)
        assertEquals(emptySet<PhoneSensor>(), store.state()!!.notListening)
        // a call which throws is a refusal too
        told { throw SecurityException() }
        assertEquals(false, done)
        assertEquals(setOf(sensor), store.state()!!.notListening)
        assertEquals(2, logged)
    }

    @Test
    fun forgettingTheInstallForgetsEvents() {
        turn(true)
        note(7, 500)
        store.forgetInstall()
        assertNull(store.event(sensor))
    }

    @Test
    fun aRefusalIsKeptUntilItWorks() {
        val sleep = listOf(PhoneSensor.SLEEP_CONFIDENCE, PhoneSensor.SLEEP_DURATION)
        store.setNotListening(sleep, true)
        store.setNotListening(listOf(sensor), true)
        assertEquals((sleep + sensor).toSet(), store.state()!!.notListening)
        store.setNotListening(sleep, false)
        assertEquals(setOf(sensor), store.state()!!.notListening)
    }

    private val nothing = object : PhoneSource {
        override fun battery() = null
        override fun network() = null
        override fun freeBytes() = null
        override fun ringerMode() = null
        override fun interruptionFilter() = null
        override fun powerSaving() = null
        override fun nextAlarm() = null
    }

    private fun readerWith(events: EventSource) = SensorReader(nothing, events = events)

    private fun state(vararg chosen: PhoneSensor, on: Boolean = true) =
        SensorState(on, 15, chosen.associateWith { true }, null, null, null, null, 0)

    @Test
    fun onlyWhatASentSensorNeedsIsRegistered() {
        val guesses = PhoneSensor.SLEEP_CONFIDENCE
        val segments = PhoneSensor.SLEEP_DURATION
        fun wanted(state: SensorState?, paused: Boolean = false, usable: Boolean = true) =
            Wanted.of(state, paused, usable)
        assertEquals(Wanted(), wanted(state()))
        assertEquals(Wanted(), wanted(null))
        assertEquals(Wanted(activity = true), wanted(state(sensor)))
        assertEquals(Wanted(sleep = SleepData.GUESSES), wanted(state(guesses)))
        assertEquals(Wanted(sleep = SleepData.SEGMENTS), wanted(state(segments)))
        assertEquals(Wanted(true, SleepData.BOTH), wanted(state(sensor, guesses, segments)))
        assertEquals(Wanted(), wanted(state(sensor, on = false)))
        assertEquals(Wanted(), wanted(state(sensor), paused = true))
        assertEquals(Wanted(), wanted(state(sensor), usable = false))
    }

    private class Client {
        val calls = ArrayList<String?>()
        var done: ((Boolean) -> Unit)? = null
        var noted = false
        var elapsed = 0L
        val registration = Registration<String>(
            { value, answer ->
                calls += value
                done = answer
            },
            { noted }, { noted = it }, { elapsed },
        )

        fun answer(ok: Boolean) = done!!.invoke(ok)
    }

    @Test
    fun nothingIsRegisteredOrRemovedWithoutASensor() {
        val client = Client()
        client.registration.sync(null)
        assertEquals(emptyList<String?>(), client.calls)
    }

    @Test
    fun registeredOnceAndRemovedWhenTheLastGoesOff() {
        val client = Client()
        client.registration.sync("a")
        client.registration.sync("a")
        client.answer(true)
        client.registration.sync("a")
        assertEquals(listOf<String?>("a"), client.calls)
        client.registration.sync(null)
        client.answer(true)
        client.registration.sync(null)
        assertEquals(listOf("a", null), client.calls)
        assertTrue(!client.noted)
    }

    @Test
    fun whatAnEarlierProcessRegisteredIsRemoved() {
        val client = Client().apply { noted = true }
        client.registration.sync(null)
        assertEquals(listOf<String?>(null), client.calls)
    }

    @Test
    fun aChangeWhileACallGoesIsMadeAfterIt() {
        val client = Client()
        client.registration.sync("a")
        client.registration.sync(null)
        client.answer(true)
        assertEquals(listOf("a", null), client.calls)
    }

    @Test
    fun aFailedCallIsMadeAgainOnlyLater() {
        val client = Client()
        client.registration.sync("a")
        client.answer(false)
        client.registration.sync("a")
        assertEquals(listOf<String?>("a"), client.calls)
        client.elapsed = Registration.AGAIN_MS
        client.registration.sync("a")
        client.answer(true)
        assertEquals(listOf<String?>("a", "a"), client.calls)
    }

    @Test
    fun afterARestartOfThePhoneItIsRegisteredAgain() {
        val client = Client()
        client.registration.sync("a")
        client.answer(true)
        client.registration.forget()
        client.registration.sync("a")
        assertEquals(listOf<String?>("a", "a"), client.calls)
    }

    @Test
    fun activitiesAreToldByTheirNewestEntry() {
        fun told(value: Int) = MovementMapping.activity(value.toLong())
            ?.let { SensorEncoder.encode(sensor, it) }?.svalue
        assertEquals("Still", told(MovementMapping.STILL))
        assertEquals("Walking", told(MovementMapping.WALKING))
        assertEquals("Running", told(MovementMapping.RUNNING))
        assertEquals("On foot", told(MovementMapping.ON_FOOT))
        assertEquals("Cycling", told(MovementMapping.ON_BICYCLE))
        assertEquals("In vehicle", told(MovementMapping.IN_VEHICLE))
        assertNull(told(4))

        val transitions = listOf(
            Transition(MovementMapping.WALKING, true, 8_000_000_000),
            Transition(MovementMapping.STILL, false, 9_000_000_000),
            Transition(MovementMapping.RUNNING, true, 7_000_000_000),
        )
        val event = MovementMapping.activityEvent(transitions, now = 100_000, upNanos = 10_000_000_000)
            .getValue(sensor)
        assertEquals(MovementMapping.WALKING.toLong(), event.value)
        assertEquals(98_000L, event.at)
        assertTrue(MovementMapping.activityEvent(emptyList(), 0, 0).isEmpty())
    }

    @Test
    fun sleepEventsBecomeTheNewestGuessAndNight() {
        val events = MovementMapping.sleepEvents(
            listOf(SleepGuess(90, 20), SleepGuess(10, 10), SleepGuess(101, 30)),
            listOf(SleepSegment(true, 7 * 3_600_000L, 50), SleepSegment(false, 60_000, 60)),
        )
        assertEquals(90L, events.getValue(PhoneSensor.SLEEP_CONFIDENCE).value)
        assertEquals(420L, events.getValue(PhoneSensor.SLEEP_DURATION).value)
        assertEquals(50L, events.getValue(PhoneSensor.SLEEP_DURATION).at)
        assertTrue(MovementMapping.sleepEvents(emptyList(), emptyList()).isEmpty())
    }

    @Test
    fun theReaderTellsTheStoredEvent() {
        val events = object : EventSource {
            override fun event(sensor: PhoneSensor) = if (sensor == PhoneSensor.SLEEP_DURATION) 420L else null
        }
        val reader = readerWith(events)
        val duration = PhoneSensor.SLEEP_DURATION
        assertEquals("420", SensorEncoder.encode(duration, reader.read(duration)!!)?.svalue)
        assertNull(reader.read(PhoneSensor.SLEEP_CONFIDENCE))
    }

    @Test
    fun onlyTheEventSensorsNeedPlayServices() {
        assertEquals(
            listOf(PhoneSensor.ACTIVITY, PhoneSensor.SLEEP_CONFIDENCE, PhoneSensor.SLEEP_DURATION),
            PhoneSensor.values().filter { SensorHardware.needsPlayServices(it) },
        )
    }
}
