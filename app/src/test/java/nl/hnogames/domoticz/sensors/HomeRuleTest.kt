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
import nl.hnogames.domoticz.sensors.source.FusedLocation
import nl.hnogames.domoticz.sensors.source.HomeAnswer
import nl.hnogames.domoticz.sensors.source.HomeAnswers
import nl.hnogames.domoticz.sensors.source.PhoneSource
import nl.hnogames.domoticz.sensors.source.PlaceSource
import nl.hnogames.domoticz.sensors.source.RunHome
import nl.hnogames.domoticz.sensors.source.cachedHome
import nl.hnogames.domoticz.sensors.source.RunLocation
import nl.hnogames.domoticz.sensors.source.SensorReader
import nl.hnogames.domoticz.sensors.source.homeKey
import nl.hnogames.domoticzapi.Containers.ServerInfo
import org.junit.Assert.assertNotEquals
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
        // what the server gives when its stored location is broken
        assertNull(HomeRule.position(1.0, 1.0))
        assertNull(HomeRule.position(Double.NaN, Double.NaN))
        assertEquals(1.0, HomeRule.position(1.0, 2.0)!!.latitude, 0.0)
        assertEquals(10.0, HomeRule.position(10.0, 20.0)!!.latitude, 0.0)
    }

    @Test
    fun theSmallestPlaceWhichThePhoneIsInCounts() {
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
    fun aStoredConfigurationWithoutALocationDoesNotSayThatNoneIsSet() {
        assertNull(cachedHome(0.0, 0.0))
        assertEquals(10.0, cachedHome(10.0, 20.0)!!.home!!.latitude, 0.0)
    }

    @Test
    fun noLocationInDomoticzIsAskedAgainEveryRun() {
        val answers = HomeAnswers()
        var set: Position? = null
        fun run() = RunHome("a", ask = { set }, cached = { null }, elapsed = { 0 }, answers = answers).home()
        assertNull(run()!!.home)
        set = Position(1.0, 2.0)
        assertEquals(1.0, run()!!.home!!.latitude, 0.0)
    }

    @Test
    fun theLastShownHomeIsThatOfItsServer() {
        val answers = HomeAnswers()
        RunHome("a", ask = { Position(1.0, 2.0) }, cached = { null }, elapsed = { 0 }, answers = answers).home()
        assertEquals(1.0, answers.last("a")!!.home!!.latitude, 0.0)
        assertNull(answers.last("b"))
        answers.clear()
        assertNull(answers.last("a"))
    }

    @Test
    fun theKeyOfAServerTellsPortsApart() {
        fun server(port: String) = ServerInfo().apply {
            serverName = "Home"
            setServerUniqueId("h")
            remoteServerUrl = "home.example"
            remoteServerPort = port
        }
        assertNotEquals(server("80").homeKey, server("81").homeKey)
    }

    @Test
    fun aSmallerPlaceInsideTheKeptOneTakesOverAndDoesNotFlipAtItsEdge() {
        val village = NamedPlace("Village", 10.0, 20.0, 1000)
        val house = NamedPlace("House", 10.003, 20.0, 50)
        val places = listOf(village, house)
        fun now(north: Double, before: NamedPlace?) =
            PlaceRule.current(places, fix(north), listOfNotNull(before))?.name
        assertEquals("Village", now(0.0, null))
        assertEquals("House", now(0.003, village))
        // in both, though nearer to the middle of the village
        assertEquals("House", PlaceRule.current(places, fix(0.003))!!.name)
        // 78 m from the house: past its radius, within the margin
        assertEquals("House", now(0.0023, house))
        assertEquals("Village", now(0.0023, village))
        // 111 m: left
        assertEquals("Village", now(0.002, house))
    }

    @Test
    fun aPlaceIsKeptUntilItIsSurelyLeft() {
        val work = NamedPlace("Work", 10.0, 20.0, 100)
        val gym = NamedPlace("Gym", 10.0015, 20.0, 100)
        val places = listOf(work, gym)
        fun now(north: Double, before: NamedPlace?, accuracy: Float = 10f) =
            PlaceRule.current(places, fix(north, accuracy), listOfNotNull(before))?.name
        // in both, the nearest; what was told stays
        assertEquals("Gym", now(0.0008, null))
        assertEquals("Work", now(0.0008, work))
        // 133 m: within the margin of 50, not within the radius
        assertNull(now(-0.0012, null))
        assertEquals("Work", now(-0.0012, work))
        assertNull(now(-0.0015, work))
        // 167 m, and the position is no better than 80 m
        assertEquals("Work", now(-0.0015, work, accuracy = 80f))
        assertEquals("Gym", now(0.0016, work))
    }

    @Test
    fun aKeptNameCountsForEveryPlaceWhichHasIt() {
        val far = NamedPlace("Work", 10.05, 20.0, 100)
        val work = NamedPlace("Work", 10.0, 20.0, 100)
        val gym = NamedPlace("Gym", 10.0015, 20.0, 100)
        val location = RunLocation(
            object : FusedLocation {
                override fun last() = fix(0.0008)
                override fun current(): Fix? = null
            },
            { 0 },
        )
        val source = object : PlaceSource {
            override fun places() = listOf(far, work, gym)
        }
        val phone = object : PhoneSource {
            override fun battery() = null
            override fun network() = null
            override fun freeBytes() = null
            override fun ringerMode() = null
            override fun interruptionFilter() = null
            override fun powerSaving() = null
            override fun nextAlarm() = null
        }
        val reader = SensorReader(phone, location = location, places = source)
        // in both, nearer to the gym: the second place with the name keeps it
        val read = reader.read(PhoneSensor.CURRENT_PLACE, before = "Work") as SensorReading.Words
        assertEquals("Work", read.text)
    }
}
