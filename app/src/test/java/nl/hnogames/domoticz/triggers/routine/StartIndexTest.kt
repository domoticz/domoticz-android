package nl.hnogames.domoticz.triggers.routine

import com.google.gson.JsonObject
import nl.hnogames.domoticz.containers.BeaconInfo
import nl.hnogames.domoticz.containers.BluetoothInfo
import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.containers.NFCInfo
import nl.hnogames.domoticz.containers.QRCodeInfo
import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.containers.WifiInfo
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.WifiPlan
import nl.hnogames.domoticz.triggers.WifiPrimary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class StartIndexTest {
    private class Sources(
        var qr: List<QRCodeInfo>? = null,
        var wifi: List<WifiInfo>? = null,
        var bluetooth: List<BluetoothInfo>? = null,
        var beacons: List<BeaconInfo>? = null,
        var places: List<LocationInfo>? = null,
        var routines: List<Routine> = emptyList(),
    ) : StartSources {
        override fun nfc(): List<NFCInfo>? = null
        override fun qr() = qr
        override fun wifi() = wifi
        override fun bluetooth() = bluetooth
        override fun beacons() = beacons
        override fun places() = places
        override fun speech(): List<SpeechInfo>? = null
        override fun routines() = routines
    }

    private fun network(name: String, on: Boolean = true) = WifiInfo().apply {
        ssid = name
        isEnabled = on
    }

    private fun code(on: Boolean) = QRCodeInfo().apply {
        id = "qr"
        isEnabled = on
    }

    private fun device(on: Boolean) = BluetoothInfo().apply {
        id = "Car"
        name = "Car"
        isEnabled = on
    }

    private fun beaconOf(region: String, uuid: String, on: Boolean = true) = BeaconInfo().apply {
        name = region
        id = uuid
        isEnabled = on
    }

    private fun placeOf(number: Int, title: String, on: Boolean = true) = LocationInfo(number, title, null, 400).apply {
        enabled = on
    }

    @Test
    fun withStartersOfTheirOwn_codesAreCountedFromTheRoutines() {
        val sources = Sources(qr = listOf(code(true), code(false)))
        assertEquals(2, StartIndex(sources).qrCount())
        assertEquals(0, StartIndex(RoutinesOnly(sources), ownPhrases = true).qrCount())
        assertNull(RoutinesOnly(sources).qr())
        sources.routines = listOf(
            RoutineFixtures.routine("r").copy(triggers = listOf(RoutineTrigger(TriggerKind.QR, "ab12", TriggerEvent.FIRE))),
        )
        assertEquals(1, StartIndex(RoutinesOnly(sources), ownPhrases = true).qrCount())
        assertTrue(StarterMatch.holds(sources.routines, TriggerKind.QR, "ab12"))
        assertFalse(StarterMatch.holds(sources.routines, TriggerKind.NFC, "ab12"))
    }

    @Test
    fun aSwitchedOffWinner_isNotReplacedByAnEarlierEntry() {
        val index = StartIndex(
            Sources(
                qr = listOf(code(true), code(false)),
                bluetooth = listOf(device(true), device(false)),
                places = listOf(placeOf(1, "off", false), placeOf(1, "on")),
            )
        )
        assertFalse(index.qr("qr")!!.isEnabled)
        assertNull(index.bluetooth("00:11:22:33:44:55", "Car"))
        assertNull(index.place(1))
    }

    @Test
    fun aSwitchedOffBeacon_stillFires_butIsNotRegistered() {
        val index = StartIndex(Sources(beacons = listOf(beaconOf("Hall", "a", false))))
        assertEquals("a", index.beacon("Hall")!!.id)
        assertTrue(index.beaconRegistrations().isEmpty())
    }

    @Test
    fun listsNeverSaved_giveNothing() {
        val index = StartIndex(Sources())
        assertNull(index.qr("qr"))
        assertNull(index.wifi("Home", null))
        assertNull(index.bluetooth(null, "Car"))
        assertNull(index.beacon("Hall"))
        assertNull(index.placeRegistrations { it.name })
        assertEquals(0, index.phraseCount())
        assertEquals(0, index.qrCount())
    }

    @Test
    fun ownAction_needsADeviceAndNoRoutine() {
        assertTrue(StartIndex.ownRuns(true, 1))
        assertFalse(StartIndex.ownRuns(true, 0))
        assertFalse(StartIndex.ownRuns(false, 1))
    }

    @Test
    fun places_areRegisteredOncePerId_theLastUsableOne() {
        val index = StartIndex(
            Sources(places = listOf(placeOf(1, "a"), placeOf(2, "b"), placeOf(1, "c"), placeOf(2, "bad"), placeOf(3, "off", false)))
        )
        assertEquals(listOf("c", "b"), index.placeRegistrations { p -> p.name.takeIf { it != "bad" } })
    }

    @Test
    fun beacons_areRegisteredOncePerRegionAndIdentifiers() {
        val index = StartIndex(Sources(beacons = listOf(beaconOf("Hall", "a"), beaconOf("Hall", "a"), beaconOf("Door", "a"))))
        assertEquals(listOf("Hall", "Door"), index.beaconRegistrations().map { it.name })
    }

    @Test
    fun ofEqualBeaconsTheLastIsRegistered_inItsPlace() {
        val beacons = listOf(beaconOf("Hall", "a"), beaconOf("Hall", "b"), beaconOf("Hall", "a"))
        val registered = StartIndex(Sources(beacons = beacons)).beaconRegistrations()
        assertEquals(listOf("b", "a"), registered.map { it.id })
        assertSame(beacons[2], registered[1])
    }

    @Test
    fun leaving_usesTheRememberedCopy_alsoWhenTheEntryIsOffOrGone() {
        val remembered = network("Home")
        for (stored in listOf(listOf(network("Home", false)), emptyList())) {
            val left = StartIndex(Sources(wifi = stored)).wifi("Elsewhere", remembered)!!
            assertEquals(WifiPrimary.PREVIOUS_OFF, left.plan.primary)
            assertSame(remembered, left.previous)
            assertTrue(left.storesLast)
            assertNull(left.newLast)
        }
        // forgotten, so it switches off once
        val again = StartIndex(Sources(wifi = emptyList())).wifi("Elsewhere", null)!!
        assertEquals(WifiPlan(false, WifiPrimary.NONE), again.plan)
    }

    @Test
    fun moving_switchesThePreviousOff_evenWhenTheNewEntryIsOff() {
        val moved = StartIndex(Sources(wifi = listOf(network("Office", false)))).wifi("Office", network("Home"))!!
        assertTrue(moved.plan.turnOffPrevious)
        assertEquals(WifiPrimary.NONE, moved.plan.primary)
        assertTrue(moved.storesLast)
        assertNull(moved.newLast)
    }

    @Test
    fun joining_remembersTheWholeEntry_andRejoiningItDoesNothing() {
        val entry = network("Home")
        val index = StartIndex(Sources(wifi = listOf(entry)))
        assertSame(entry, index.wifi("Home", null)!!.newLast)
        val again = index.wifi("Home", network("Home"))!!
        assertEquals(WifiPlan(false, WifiPrimary.NONE), again.plan)
        assertFalse(again.storesLast)
    }

    @Test
    fun routineStarters_keepTheirData_andSwitchedOffOnesAreLeftOut() {
        val data = JsonObject().apply { addProperty("radius", 100) }
        fun starter(source: String, on: Boolean = true) =
            RoutineTrigger(TriggerKind.GEOFENCE, source, TriggerEvent.ENTER, enabled = on, data = data)
        fun routine(on: Boolean, vararg starters: RoutineTrigger) =
            Routine("r", null, null, starters.toList(), emptyList(), emptyList(), enabled = on)

        val index = StartIndex(
            Sources(
                routines = listOf(
                    routine(true, starter("1"), starter("2", false)),
                    routine(true, starter("1")),
                    routine(false, starter("3")),
                )
            )
        )
        val starters = index.starters(TriggerKind.GEOFENCE)
        assertEquals(listOf("1"), starters.map { it.source })
        assertEquals(data, starters[0].data)
        assertTrue(index.starters(TriggerKind.BEACON).isEmpty())
    }
}
