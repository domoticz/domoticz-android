package nl.hnogames.domoticz.ui.triggers

import com.google.android.gms.maps.model.LatLng
import com.google.gson.JsonObject
import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.Routine
import nl.hnogames.domoticz.triggers.routine.RoutineEntry
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures
import nl.hnogames.domoticz.triggers.routine.RoutineList
import nl.hnogames.domoticz.triggers.routine.RoutineRegistrations
import nl.hnogames.domoticz.triggers.routine.RoutineTrigger
import org.junit.Assert.assertEquals
import org.junit.Test

class GeofenceResyncTest {
    private var list: List<LocationInfo>? = emptyList()
    private var registered = 0
    private val sync = GeofenceResync({ list }, { registered++ })

    private fun place(id: Int, lat: Double = 52.0, lng: Double = 5.0, radius: Int = 400, enabled: Boolean = true) =
        LocationInfo(id, "P$id", LatLng(lat, lng), radius).apply { this.enabled = enabled; switchIdx = 7 }

    /** The save: [change] runs between before and after, on copies like the real save does. */
    private fun save(change: (List<LocationInfo>) -> List<LocationInfo>) {
        sync.before()
        list = change(list.orEmpty())
        sync.after()
    }

    private fun <T> List<T>.mapAt(i: Int, f: (T) -> T) = mapIndexed { n, x -> if (n == i) f(x) else x }

    private fun start() {
        list = listOf(place(1), place(2, 53.0, 6.0, 300), place(3, enabled = false))
    }

    @Test fun renamePasswordAndLinkDoNotRegister() {
        start()
        save { l -> l.mapAt(0) { place(1).apply { name = "Renamed" } } }
        save { l -> l.mapAt(0) { place(1).apply { switchPassword = "secret" } } }
        save { l -> l.mapAt(1) { place(2, 53.0, 6.0, 300).apply { switchIdx = 99; switchName = "Lamp" } } }
        // a disabled entry changing anything does not matter either
        save { l -> l.mapAt(2) { place(3, 1.0, 1.0, 900, enabled = false) } }
        assertEquals(0, registered)
    }

    @Test fun radiusOrLocationChangeRegisters() {
        start()
        save { l -> l.mapAt(0) { place(1, radius = 500) } }
        assertEquals(1, registered)
        save { l -> l.mapAt(0) { place(1, lat = 52.001, radius = 500) } }
        assertEquals(2, registered)
        save { l -> l.mapAt(0) { place(1, lat = 52.001, lng = 5.002, radius = 500) } }
        assertEquals(3, registered)
    }

    @Test fun enableOrDisableRegisters() {
        start()
        save { l -> l.mapAt(2) { place(3, enabled = true) } }
        assertEquals(1, registered)
        save { l -> l.mapAt(0) { place(1, enabled = false) } }
        assertEquals(2, registered)
    }

    @Test fun deleteRestoreAndAddRegister() {
        start()
        val gone = list!![1]
        save { l -> l.filter { it !== gone } }
        assertEquals(1, registered)
        save { l -> l + gone }
        assertEquals(2, registered)
        save { l -> l + place(4, 10.0, 10.0) }
        assertEquals(3, registered)
        // deleting a disabled one changes nothing that is registered
        save { l -> l.filter { it.id != 3 } }
        assertEquals(3, registered)
    }

    @Test fun orderDoesNotMatter() {
        start()
        save { l -> l.reversed() }
        assertEquals(0, registered)
    }

    @Test fun afterWithoutBeforeRegisters() {
        start()
        sync.after()
        assertEquals(1, registered)
    }

    @Test fun neverSavedListThenFirstPlaceRegisters() {
        list = null
        save { listOf(place(1)) }
        assertEquals(1, registered)
    }

    @Test fun lastEnabledOneDisabledRegistersSoTheRegistrationCanBeRemoved() {
        list = listOf(place(1))
        save { l -> l.mapAt(0) { place(1, enabled = false) } }
        assertEquals(1, registered)
    }

    @Test fun routineSpotsRegisterOnlyWhenTheyChange() {
        var routines: List<Routine> = listOf(placed("a", "1", 200))
        var count = 0
        val resync = GeofenceResync({ RoutineRegistrations.placeEntries(readable(routines)) }, { count++ })
        fun change(next: List<Routine>) {
            resync.before()
            routines = next
            resync.after()
        }
        change(listOf(placed("a", "1", 200).copy(name = "Renamed")))
        // a second routine of the same place adds no registration
        change(listOf(placed("a", "1", 200), placed("b", "1", 200)))
        assertEquals(0, count)
        change(listOf(placed("a", "1", 300)))
        change(listOf(placed("a", "1", 300).copy(enabled = false)))
        assertEquals(2, count)
    }

    private fun placed(id: String, place: String, radius: Int) = RoutineFixtures.routine(id).copy(
        triggers = listOf(
            RoutineTrigger(
                TriggerKind.GEOFENCE, place, TriggerEvent.ENTER,
                data = JsonObject().apply {
                    addProperty("latitude", 52.0)
                    addProperty("longitude", 5.0)
                    addProperty("radius", radius)
                },
            )
        ),
    )

    private fun readable(routines: List<Routine>) =
        RoutineList.Ok(routines.map { RoutineEntry.Ready(it) }, false, JsonObject())
}

