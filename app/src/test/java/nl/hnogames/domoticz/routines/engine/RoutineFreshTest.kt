package nl.hnogames.domoticz.routines.engine

import com.google.android.gms.maps.model.LatLng
import com.google.gson.JsonObject
import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Saving a routine never starts it. */
class RoutineFreshTest {
    private val prefs = FakeRoutinePrefs()
    private val store = RoutineStore(prefs)

    /** The network now; null when it cannot be read. */
    private var ssid: String? = "home"
    private var on: (StarterKind) -> Boolean = { true }
    private var monitored = emptySet<BeaconRegistration>()

    private fun wifi(source: String, event: StarterEvent = StarterEvent.CONNECT, enabled: Boolean = true) =
        RoutineStarter(StarterKind.WIFI, source, event, name = source, enabled = enabled)

    private fun beacon(region: String, event: StarterEvent = StarterEvent.ENTER) = RoutineStarter(
        StarterKind.BEACON, region, event, data = JsonObject().apply {
            addProperty("region", region)
            addProperty("uuid", "2f234454-cf6d-4a0f-adf2-f4911ba9ffa6")
        },
    )

    private fun routine(id: String, vararg starters: RoutineStarter, enabled: Boolean = true) =
        RoutineFixtures.routine(id).copy(starters = starters.toList(), enabled = enabled)

    private fun write(routines: Array<out Routine>) {
        prefs.map[RoutineStore.KEY] = RoutineJson.write(routines.map { RoutineEntry.Ready(it) })
    }

    private fun effects(places: () -> List<LocationInfo>? = { emptyList() }, forget: (Set<Int>) -> Unit = {}) =
        RoutineSideEffects(
            { emptyList() }, {}, places, {}, forget,
            active = { store.activeStarters(on) },
            arm = { store.arm(it, ssid) { b -> b in monitored } },
            placesOn = { on(StarterKind.GEOFENCE) },
        )

    /** A save, as a screen does it. */
    private fun save(vararg routines: Routine) = effects().around { write(routines) }

    /** One check of the network: the routines it joins and leaves. */
    private fun poll(network: String): Pair<List<String>, List<String>> {
        val update = store.changeWifi(network, "s1", "Home")
        val (leave, join) = WifiStep.of(update, network, false)
        fun ids(step: WifiStep?) = step?.let {
            StartDecision.of(store, Observed.Source(StarterKind.WIFI, it.ssid), it.event, { p -> p.orEmpty() })
                .without(it.skip).hits.map { hit -> hit.routineId }
        }.orEmpty()
        return ids(join) to ids(leave)
    }

    private val none = emptyList<String>() to emptyList<String>()

    private val both = arrayOf(wifi("home"), wifi("home", StarterEvent.DISCONNECT))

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
        store.arm(store.activeStarters { it == StarterKind.WIFI }, ssid)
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
        save(routine("r1", *both), routine("r2", wifi("home", StarterEvent.DISCONNECT)))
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
        assertEquals(emptySet<String>(), store.freshBeacon("Hall", StarterEvent.ENTER, 2000))
    }

    @Test fun aBeaconInRangeAtTheSaveIsLeftOutOnce() {
        save(routine("r1", beacon("Hall")))
        store.beaconRegistered("Hall", 1000)
        assertEquals(setOf("r1"), store.freshBeacon("Hall", StarterEvent.ENTER, 1000 + RoutineFresh.BEACON_SETTLE_MS))
        assertEquals(emptySet<String>(), store.freshBeacon("Hall", StarterEvent.ENTER, 1001 + RoutineFresh.BEACON_SETTLE_MS))
    }

    @Test fun comingHomeLaterStillEnters() {
        save(routine("r1", beacon("Hall")))
        store.beaconRegistered("Hall", 1000)
        assertEquals(emptySet<String>(), store.freshBeacon("Hall", StarterEvent.ENTER, 3_600_000))
    }

    @Test fun theSettleTimeStartsWhenTheRegionIsRegistered() {
        save(routine("r1", beacon("Hall")))
        store.beaconRegistered("Hall", 3_600_000)
        assertEquals(setOf("r1"), store.freshBeacon("Hall", StarterEvent.ENTER, 3_601_000))
    }

    @Test fun aRegionThatIsMonitoredAlreadyLosesNoEnter() {
        save(routine("r1", beacon("Hall")))
        monitored = setOf(RoutineRegistrations.beacons(store.list())!!.single())
        store.freshBeacon("Hall", StarterEvent.ENTER, 0)
        save(routine("r1", beacon("Hall")), routine("r2", beacon("Hall")))
        assertNull(prefs.map[RoutineFresh.KEY])
    }

    @Test fun onlyTheNewRoutineOfARegionIsLeftOut() {
        save(routine("r1", beacon("Hall")))
        store.beaconRegistered("Hall", 0)
        store.freshBeacon("Hall", StarterEvent.ENTER, 500_000)
        save(routine("r1", beacon("Hall")), routine("r2", beacon("Hall")))
        store.beaconRegistered("Hall", 600_000)
        assertEquals(setOf("r2"), store.freshBeacon("Hall", StarterEvent.ENTER, 601_000))
    }

    @Test fun leavingARegionIsNeverLeftOut() {
        save(routine("r1", beacon("Hall"), beacon("Hall", StarterEvent.EXIT)))
        store.beaconRegistered("Hall", 0)
        assertEquals(emptySet<String>(), store.freshBeacon("Hall", StarterEvent.EXIT, 1000))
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

    private fun noteNow(network: String?, at: Long) {
        write(arrayOf(routine("r1", wifi("home"))))
        store.arm(store.activeStarters { true }, network, at)
    }

    private fun joinedAt(at: Long) = (store.changeWifi("home", "s1", "Home", at) as WifiUpdate.Changed).change.skipJoin

    @Test fun aNetworkNoteLastsAFewMinutes() {
        noteNow("home", 1000)
        assertEquals(setOf("r1"), joinedAt(1000 + RoutineFresh.WIFI_LIMIT_MS))
        noteNow("home", 1000)
        // as when the permission came days later: the join is a real one
        assertEquals(emptySet<String>(), joinedAt(1001 + RoutineFresh.WIFI_LIMIT_MS))
        assertNull(prefs.map[RoutineFresh.KEY])
    }

    @Test fun aNetworkThatCannotBeReadCountsAsLeftToo() {
        ssid = null
        save(routine("r1", *both))
        prefs.map.putAll(WifiMemories.write(Remembered(WifiMemory("home", false, "", emptyList()))).first)
        assertEquals(none, poll("cafe"))
    }

    /** The save of [routine] as the screens do it, with the process gone before anything after the commit. */
    private fun saveAndDie(routine: Routine) {
        val before = store.activeStarters(on)
        RoutineStore.noting({ list, notes ->
            RoutineFresh.arm(notes, RoutineFresh.active(list, on) - before, ssid, System.currentTimeMillis())
        }) { assertEquals(RoutineWrite.OK, store.save(routine)) }
    }

    @Test fun theNoteIsWrittenInTheCommitOfTheRoutine() {
        saveAndDie(routine("r1", wifi("home")))
        assertEquals(true, prefs.commits.single().containsAll(listOf(RoutineStore.KEY, RoutineFresh.KEY)))
        assertEquals(none, poll("home"))
    }

    @Test fun aSaveThatFailsLeavesNoNote() {
        prefs.fail = true
        RoutineStore.noting({ list, notes -> RoutineFresh.arm(notes, RoutineFresh.active(list, on), ssid, 0) }) {
            assertEquals(RoutineWrite.COMMIT_FAILED, store.save(routine("r1", wifi("home"))))
        }
        assertNull(prefs.map[RoutineFresh.KEY])
        assertEquals(true, prefs.commits.all { RoutineFresh.KEY in it && RoutineStore.KEY in it })
    }

    @Test fun aChangeThroughTheEffectsAsksTheStoreToNoteIt() {
        var asked: Set<StarterKey>? = null
        RoutineSideEffects(
            { emptyList() }, {}, { emptyList() }, {}, {}, active = { store.activeStarters(on) },
            locked = { before, change -> asked = before(); change() },
        ).around {}
        assertEquals(emptySet<StarterKey>(), asked)
    }

    @Test fun theNotesOfADeletedRoutineAreDropped() {
        save(routine("r1", beacon("Hall")), routine("r2", beacon("Porch")))
        val gone = (store.list() as RoutineList.Ok).entries.first()
        assertEquals(RoutineWrite.OK, store.delete(gone))
        assertEquals(false, prefs.map[RoutineFresh.KEY]!!.contains("Hall"))
        assertEquals(true, prefs.map[RoutineFresh.KEY]!!.contains("Porch"))
    }

    @Test fun aRegionRegisteredAgainSoonStillLeavesTheNewRoutineOut() {
        save(routine("r1", beacon("Hall")))
        store.beaconRegistered("Hall", 1000)
        // the process died before the first report and started again
        val again = 1000 + 2 * RoutineFresh.BEACON_SETTLE_MS
        store.beaconRegistered("Hall", again)
        assertEquals(setOf("r1"), store.freshBeacon("Hall", StarterEvent.ENTER, again + 1000))
    }

    @Test fun aRegionRegisteredAgainMuchLaterEnters() {
        save(routine("r1", beacon("Hall")))
        store.beaconRegistered("Hall", 1000)
        val again = 1001 + RoutineFresh.BEACON_RESTART_MS
        store.beaconRegistered("Hall", again)
        assertEquals(emptySet<String>(), store.freshBeacon("Hall", StarterEvent.ENTER, again + 1000))
    }

    @Test fun theNotesAreOfThisDeviceAlone() {
        assertEquals(true, RoutineRepairs.isPrivateKey(RoutineFresh.KEY))
    }
}
