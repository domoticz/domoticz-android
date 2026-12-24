package nl.hnogames.domoticz.triggers.routine

import com.google.android.gms.maps.model.LatLng
import nl.hnogames.domoticz.containers.LocationInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class RoutineSideEffectsTest {
    private val log = mutableListOf<String>()
    private var places: List<LocationInfo>? = listOf(place(1), place(2))
    private val forgotten = mutableListOf<Set<Int>>()
    private var beacons: List<BeaconRegistration>? = listOf(beacon("Hall"), beacon("Door"))

    private fun beacon(name: String, minor: Int = 1) =
        BeaconRegistration(name, "2f234454-cf6d-4a0f-adf2-f4911ba9ffa6", 1, minor)

    private fun place(id: Int, radius: Int = 200) =
        LocationInfo(id, "", LatLng(52.0, 5.0), radius).apply { enabled = true }

    private fun effects(on: Boolean = true, update: () -> Unit = { log += "beacons" }) = RoutineSideEffects(
        on, { beacons }, update, { places }, { log += "register" }, { forgotten += it },
    )

    @Test fun aRenameDoesNotStopOrStartTheBeacons() {
        assertEquals("saved", effects().around { log.add("save"); "saved" })
        assertEquals(listOf("save"), log)
    }

    @Test fun theSameBeaconsInAnotherOrderDoNotCount() {
        effects().around { beacons = beacons!!.reversed() }
        assertEquals(emptyList<String>(), log)
    }

    @Test fun changedBeaconsAreUpdatedAfterTheSave() {
        effects().around { log += "save"; beacons = listOf(beacon("Hall")) }
        assertEquals(listOf("save", "beacons"), log)
    }

    @Test fun beaconsAreUpdatedAlsoWhenTheSaveFails() {
        assertThrows(IllegalStateException::class.java) {
            effects().around<Unit> { beacons = emptyList(); error("no") }
        }
        assertEquals(listOf("beacons"), log)
    }

    @Test fun beaconsThatCannotBeReadAreLeft() {
        effects().around { beacons = null }
        assertEquals(emptyList<String>(), log)
    }

    @Test fun aFailingEffectDoesNotStopTheSave() {
        effects(update = { error("no beacons") }).around { log += "save"; beacons = emptyList() }
        assertEquals(listOf("save"), log)
    }

    @Test fun withTheTriggerListsOnlyTheChangeIsMade() {
        effects(on = false).around {
            log += "save"
            places = emptyList()
        }
        assertEquals(listOf("save"), log)
        assertEquals(emptyList<Set<Int>>(), forgotten)
    }

    @Test fun deletedResizedAndNewPlacesAreForgottenAndRegistered() {
        effects().around { places = listOf(place(2, 500), place(3)) }
        assertEquals(listOf(setOf(1, 2, 3)), forgotten)
        assertEquals(listOf("register"), log)
    }

    @Test fun routinesThatCannotBeReadLeaveThePlaces() {
        effects().around { places = null }
        assertEquals(emptyList<Set<Int>>(), forgotten)
        assertEquals(emptyList<String>(), log)
    }
}
