package nl.hnogames.domoticz.triggers.routine

import com.google.android.gms.maps.model.LatLng
import com.google.gson.JsonObject
import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Saving a routine never starts it. */
class RoutineFreshTest {
    private val prefs = FakeRoutinePrefs()
    private val store = RoutineStore(prefs)

    /** The network now; null when it cannot be read. */
    private var ssid: String? = "home"
    private var on: (TriggerKind) -> Boolean = { true }
    private var monitored = emptySet<BeaconRegistration>()

    private fun wifi(source: String, event: TriggerEvent = TriggerEvent.CONNECT, enabled: Boolean = true) =
        RoutineTrigger(TriggerKind.WIFI, source, event, name = source, enabled = enabled)

    private fun beacon(region: String, event: TriggerEvent = TriggerEvent.ENTER) = RoutineTrigger(
        TriggerKind.BEACON, region, event, data = JsonObject().apply {
            addProperty("region", region)
            addProperty("uuid", "2f234454-cf6d-4a0f-adf2-f4911ba9ffa6")
        },
    )

    private fun routine(id: String, vararg starters: RoutineTrigger, enabled: Boolean = true) =
        RoutineFixtures.routine(id).copy(triggers = starters.toList(), enabled = enabled)

    private fun write(routines: Array<out Routine>) {
        prefs.map[RoutineStore.KEY] = RoutineJson.write(routines.map { RoutineEntry.Ready(it) })
    }

    private fun effects(places: () -> List<LocationInfo>? = { emptyList() }, forget: (Set<Int>) -> Unit = {}) =
        RoutineSideEffects(
            { emptyList() }, {}, places, {}, forget,
            active = { store.activeStarters(on) },
            arm = { store.arm(it, ssid) { b -> b in monitored } },
            placesOn = { on(TriggerKind.GEOFENCE) },
        )

    /** A save, as a screen does it. */
    private fun save(vararg routines: Routine) = effects().around { write(routines) }

    /** One check of the network: the routines it joins and leaves. */
    private fun poll(network: String): Pair<List<String>, List<String>> {
        val update = store.changeWifi(network, "s1", "Home")
        val (leave, join) = WifiStep.of(update, network, false)
        fun ids(step: WifiStep?) = step?.let {
            StartDecision.of(store, Observed.Source(TriggerKind.WIFI, it.ssid), it.event, { p -> p.orEmpty() })
                .without(it.skip).hits.map { hit -> hit.routineId }
        }.orEmpty()
        return ids(join) to ids(leave)
    }

    private val none = emptyList<String>() to emptyList<String>()

    private val both = arrayOf(wifi("home"), wifi("home", TriggerEvent.DISCONNECT))

    @Test fun addingAStarterForTheNetworkOfNowDoesNotJoinIt() {
        save(routine("r1", *both))
        assertEquals(none, poll("home"))
        assertEquals("home", WifiMemories.read(prefs.map[WifiMemories.KEY], null)!!.memory.ssid)
        assertEquals(emptyList<String>() to listOf("r1"), poll("cafe"))
        assertEquals(listOf("r1") to emptyList<String>(), poll("home"))
    }

    @Test fun changingAStarterToTheNetworkOfNowDoesNotJoinIt() {
        save(routine("r1", wifi("office")))
        assertEquals(none, poll("home"))
        save(routine("r1", wifi("home")))
        assertEquals(none, poll("home"))
    }

    @Test fun switchingARoutineOrAStarterOnDoesNotJoin() {
        save(routine("r1", wifi("home"), enabled = false), routine("r2", wifi("home", enabled = false)))
        poll("home")
        save(routine("r1", wifi("home")), routine("r2", wifi("home")))
        assertEquals(none, poll("home"))
    }

    @Test fun theMasterSwitchDoesNotJoin() {
        on = { false }
        save(routine("r1", wifi("home")))
        assertNull(prefs.map[RoutineFresh.KEY])
        on = { true }
        // what RoutineSideEffects.switchedOn notes
        store.arm(store.activeStarters { it == TriggerKind.WIFI }, ssid)
        assertEquals(none, poll("home"))
    }

    @Test fun switchingOnByAChangeOfSettingsDoesNotJoin() {
        on = { false }
        write(arrayOf(routine("r1", wifi("home"))))
        effects().around { on = { true } }
        assertEquals(none, poll("home"))
    }

    @Test fun anUndoneDeleteDoesNotJoin() {
        save(routine("r1", wifi("home")))
        poll("home")
        val entry = (store.list() as RoutineList.Ok).entries.single()
        val removed = effects().around { store.deleteForUndo(entry) }.second!!
        poll("home")
        effects().around { store.restore(removed) { it.orEmpty() } }
        assertEquals(none, poll("home"))
    }

    @Test fun aNetworkThatCannotBeReadCountsAsJoinedAtTheFirstCheck() {
        ssid = null
        save(routine("r1", *both))
        assertEquals(none, poll("home"))
        assertEquals(emptyList<String>() to listOf("r1"), poll("cafe"))
        assertEquals(listOf("r1") to emptyList<String>(), poll("home"))
    }

    @Test fun aNetworkJoinedAfterTheSaveRuns() {
        ssid = "cafe"
        save(routine("r1", wifi("home")))
        assertEquals(listOf("r1") to emptyList<String>(), poll("home"))
    }

    @Test fun theFirstCheckUsesTheNoteUp() {
        ssid = null
        save(routine("r1", wifi("home")))
        assertEquals(none, poll("cafe"))
        assertEquals(listOf("r1") to emptyList<String>(), poll("home"))
    }

    @Test fun aRoutineThatWasThereKeepsItsJoin() {
        ssid = "cafe"
        save(routine("r1", wifi("home")))
        ssid = "home"
        save(routine("r1", wifi("home")), routine("r2", wifi("home")))
        assertEquals(listOf("r1") to emptyList<String>(), poll("home"))
    }

    @Test fun aLeavingStarterSavedWhileAwayDoesNotRunForAnOldMemory() {
        save(routine("r1", *both))
        poll("home")
        ssid = "cafe"
        save(routine("r1", *both), routine("r2", wifi("home", TriggerEvent.DISCONNECT)))
        assertEquals(emptyList<String>() to listOf("r1"), poll("cafe"))
    }

    @Test fun aNetworkRememberedAsOffIsLeftOnceItsRoutineIsOn() {
        prefs.map.putAll(WifiMemories.write(Remembered(WifiMemory("home", false, "", emptyList()))).first)
        save(routine("r1", *both))
        assertEquals(none, poll("home"))
        assertEquals(emptyList<String>() to listOf("r1"), poll("cafe"))
    }

    @Test fun aRestartNotesNothing() {
        write(arrayOf(routine("r1", wifi("home"), beacon("Hall"))))
        assertEquals(listOf("r1") to emptyList<String>(), poll("home"))
        store.beaconRegistered("Hall", 1000)
        assertEquals(emptySet<String>(), store.freshBeacon("Hall", TriggerEvent.ENTER, 2000))
    }

    @Test fun aBeaconInRangeAtTheSaveIsLeftOutOnce() {
        save(routine("r1", beacon("Hall")))
        store.beaconRegistered("Hall", 1000)
        assertEquals(setOf("r1"), store.freshBeacon("Hall", TriggerEvent.ENTER, 1000 + RoutineFresh.BEACON_SETTLE_MS))
        assertEquals(emptySet<String>(), store.freshBeacon("Hall", TriggerEvent.ENTER, 1001 + RoutineFresh.BEACON_SETTLE_MS))
    }

    @Test fun comingHomeLaterStillEnters() {
        save(routine("r1", beacon("Hall")))
        store.beaconRegistered("Hall", 1000)
        assertEquals(emptySet<String>(), store.freshBeacon("Hall", TriggerEvent.ENTER, 3_600_000))
    }

    @Test fun theSettleTimeStartsWhenTheRegionIsRegistered() {
        save(routine("r1", beacon("Hall")))
        store.beaconRegistered("Hall", 3_600_000)
        assertEquals(setOf("r1"), store.freshBeacon("Hall", TriggerEvent.ENTER, 3_601_000))
    }

    @Test fun aRegionThatIsMonitoredAlreadyLosesNoEnter() {
        save(routine("r1", beacon("Hall")))
        monitored = setOf(RoutineRegistrations.beacons(store.list())!!.single())
        store.freshBeacon("Hall", TriggerEvent.ENTER, 0)
        save(routine("r1", beacon("Hall")), routine("r2", beacon("Hall")))
        assertNull(prefs.map[RoutineFresh.KEY])
    }

    @Test fun onlyTheNewRoutineOfARegionIsLeftOut() {
        save(routine("r1", beacon("Hall")))
        store.beaconRegistered("Hall", 0)
        store.freshBeacon("Hall", TriggerEvent.ENTER, 500_000)
        save(routine("r1", beacon("Hall")), routine("r2", beacon("Hall")))
        store.beaconRegistered("Hall", 600_000)
        assertEquals(setOf("r2"), store.freshBeacon("Hall", TriggerEvent.ENTER, 601_000))
    }

    @Test fun leavingARegionIsNeverLeftOut() {
        save(routine("r1", beacon("Hall"), beacon("Hall", TriggerEvent.EXIT)))
        store.beaconRegistered("Hall", 0)
        assertEquals(emptySet<String>(), store.freshBeacon("Hall", TriggerEvent.EXIT, 1000))
    }

    @Test fun switchingPlacesOnForgetsWhatWasRememberedOfThem() {
        val places = listOf(LocationInfo(7, "", LatLng(52.0, 5.0), 200).apply { enabled = true })
        val forgotten = mutableListOf<Set<Int>>()
        on = { false }
        effects({ places }) { forgotten += it }.around { on = { true } }
        assertEquals(listOf(setOf(7)), forgotten)
        forgotten.clear()
        effects({ places }) { forgotten += it }.around {}
        assertEquals(listOf(emptySet<Int>()), forgotten)
    }

    @Test fun theNotesAreOfThisDeviceAlone() {
        assertEquals(true, RoutineRepairs.isPrivateKey(RoutineFresh.KEY))
    }
}
