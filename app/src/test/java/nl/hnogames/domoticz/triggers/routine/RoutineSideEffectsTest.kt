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

    private fun place(id: Int, radius: Int = 200) =
        LocationInfo(id, "", LatLng(52.0, 5.0), radius).apply { enabled = true }

    private fun effects(on: Boolean = true, stop: () -> Unit = { log += "stop" }) = RoutineSideEffects(
        on, stop, { log += "start" }, { places }, { log += "register" }, { forgotten += it },
    )

    @Test fun stopBeforeSaveStartAfter() {
        assertEquals("saved", effects().around { log.add("save"); "saved" })
        assertEquals(listOf("stop", "save", "start"), log)
    }

    @Test fun startsAlsoWhenSaveFails() {
        assertThrows(IllegalStateException::class.java) { effects().around<Unit> { error("no") } }
        assertEquals(listOf("stop", "start"), log)
    }

    @Test fun aFailingEffectDoesNotStopTheSave() {
        effects(stop = { error("no beacons") }).around { log += "save" }
        assertEquals(listOf("save", "start"), log)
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
        assertEquals(listOf("stop", "start", "register"), log)
    }

    @Test fun routinesThatCannotBeReadLeaveThePlaces() {
        effects().around { places = null }
        assertEquals(emptyList<Set<Int>>(), forgotten)
        assertEquals(listOf("stop", "start"), log)
    }
}
