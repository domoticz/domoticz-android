package nl.hnogames.domoticz.sensors

import com.google.gson.JsonObject
import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.engine.FakeRoutinePrefs
import nl.hnogames.domoticz.routines.engine.RoutineEntry
import nl.hnogames.domoticz.routines.engine.RoutineFixtures
import nl.hnogames.domoticz.routines.engine.RoutineJson
import nl.hnogames.domoticz.routines.engine.RoutineRegistrations
import nl.hnogames.domoticz.routines.engine.RoutineStarter
import nl.hnogames.domoticz.routines.engine.RoutineStore
import nl.hnogames.domoticz.sensors.source.Fix
import nl.hnogames.domoticz.sensors.source.HomeAnswer
import nl.hnogames.domoticz.sensors.source.HomeAnswers
import nl.hnogames.domoticz.sensors.source.RunHome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeRuleTest {
    private val home = Position(10.0, 20.0)

    /** A thousandth of a degree north is about 111 m. */
    private fun fix(north: Double, accuracy: Float = 10f) = Fix(10.0 + north, 20.0, accuracy, 0)

    private fun atHome(north: Double, accuracy: Float = 10f) =
        HomeRule.atHome(fix(north, accuracy), home).let { it.on to it.unsure }

    @Test
    fun homeIsSureCloseByAndAwayIsSureFarOff() {
        assertEquals(true to false, atHome(0.0013))
        assertEquals(false to false, atHome(0.0030))
    }

    @Test
    fun inBetweenIsNotSureAndTheFirstValueIsDecidedAt200Metres() {
        assertEquals(true to true, atHome(0.0017))
        assertEquals(false to true, atHome(0.0020))
        // 289 m, but it can be 239
        assertEquals(false to true, atHome(0.0026, accuracy = 50f))
    }

    @Test
    fun whatWasSentBeforeStandsInForAnUnsureValue() {
        val unsure = SensorEncoder.encode(PhoneSensor.AT_HOME, HomeRule.atHome(fix(0.0017), home))!!
        assertEquals(1, SendPlan.settled(unsure, null).nvalue)
        val before = Sent(0, "", 5)
        assertEquals(0, SendPlan.settled(unsure, before).nvalue)
        assertNull(SendPlan.due(PhoneSensor.AT_HOME, before, SendPlan.settled(unsure, before), 10))
    }

    @Test
    fun aDomoticzWithoutALocationHasNoHome() {
        assertNull(HomeRule.position(0.0, 0.0))
        assertEquals(10.0, HomeRule.position(10.0, 20.0)!!.latitude, 0.0)
    }

    @Test
    fun theNearestPlaceWhichThePhoneIsInCounts() {
        val wide = NamedPlace("Town", 10.002, 20.0, 1000)
        val near = NamedPlace("Work", 10.0005, 20.0, 100)
        val closeButSmall = NamedPlace("Shed", 10.0003, 20.0, 10)
        val places = listOf(wide, near, closeButSmall)
        assertEquals("Work", PlaceRule.current(places, fix(0.0))!!.name)
        assertEquals("Town", PlaceRule.current(places, fix(0.004))!!.name)
        assertNull(PlaceRule.current(places, fix(0.05)))
    }

    @Test
    fun thePlacesAreThoseOfTheRoutinesWithTheirNames() {
        val prefs = FakeRoutinePrefs()
        fun place(source: String, name: String?, radius: Int?) = RoutineStarter(
            StarterKind.GEOFENCE, source, StarterEvent.ENTER, name = name,
            data = JsonObject().apply {
                addProperty("latitude", "10.0")
                addProperty("longitude", "20.0")
                radius?.let { addProperty("radius", it.toString()) }
            },
        )
        val routine = RoutineFixtures.routine("r1")
            .copy(starters = listOf(place("1", "Work", 300), place("2", null, 100), place("3", "Gym", null)), enabled = true)
        prefs.map[RoutineStore.KEY] = RoutineJson.write(listOf(RoutineEntry.Ready(routine)))
        val found = RoutineRegistrations.namedPlaces(RoutineStore(prefs).list())!!
        assertEquals(listOf("Work" to 300, "Gym" to 400), found.map { it.name to it.radius })
    }

    @Test
    fun homeIsAskedOnceADayAndAFailureLeavesWhatWasKnown() {
        val answers = HomeAnswers()
        var now = 0L
        var asked = 0
        var fails = false
        fun run(server: String = "a") = RunHome(
            server,
            ask = {
                asked++
                if (fails) throw DeviceException(DeviceFailure.NO_CONNECTION)
                Position(10.0, 20.0)
            },
            cached = { HomeAnswer(Position(1.0, 2.0)) },
            elapsed = { now },
            answers = answers,
        ).home()
        assertEquals(10.0, run()!!.home!!.latitude, 0.0)
        now += HomeAnswers.KEEP_MS - 1
        run()
        assertEquals(1, asked)
        run("b")
        assertEquals(2, asked)
        now += 1
        fails = true
        assertEquals(1.0, run()!!.home!!.latitude, 0.0)
        // a failure is not kept as an answer
        run()
        assertEquals(4, asked)
    }

    @Test
    fun noLocationInDomoticzIsAskedAgainAfterAnHour() {
        val answers = HomeAnswers()
        var now = 0L
        var set: Position? = null
        fun run() = RunHome("a", ask = { set }, cached = { null }, elapsed = { now }, answers = answers).home()
        assertEquals(null, run()!!.home)
        set = Position(10.0, 20.0)
        now += HomeAnswers.KEEP_NONE_MS - 1
        assertEquals(null, run()!!.home)
        now += 1
        assertEquals(10.0, run()!!.home!!.latitude, 0.0)
        // a found one still holds for a day
        set = null
        now += HomeAnswers.KEEP_MS - 1
        assertEquals(10.0, run()!!.home!!.latitude, 0.0)
    }
}
