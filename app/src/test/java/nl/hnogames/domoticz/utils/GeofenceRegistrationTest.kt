package nl.hnogames.domoticz.utils

import com.google.gson.JsonObject
import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.engine.BeaconRegistration
import nl.hnogames.domoticz.routines.engine.PlaceRegistration
import nl.hnogames.domoticz.routines.engine.RoutineEntry
import nl.hnogames.domoticz.routines.engine.RoutineFixtures
import nl.hnogames.domoticz.routines.engine.RoutineJson
import nl.hnogames.domoticz.routines.engine.RoutineList
import nl.hnogames.domoticz.routines.engine.RoutineRegistrations
import nl.hnogames.domoticz.routines.engine.RoutineStarter
import nl.hnogames.domoticz.utils.GeofenceRegistration.Action
import nl.hnogames.domoticz.utils.GeofenceRegistration.plan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GeofenceRegistrationTest {
    private fun starter(
        kind: StarterKind, source: String, event: StarterEvent, data: Map<String, Any>, enabled: Boolean = true,
    ) = RoutineStarter(
        kind, source, event, enabled = enabled,
        data = JsonObject().also { o ->
            data.forEach { (k, v) -> if (v is Number) o.addProperty(k, v) else o.addProperty(k, v.toString()) }
        },
    )

    private fun list(vararg triggers: RoutineStarter, enabled: Boolean = true) = RoutineList.Ok(
        listOf(RoutineEntry.Ready(RoutineFixtures.routine().copy(triggers = triggers.toList(), enabled = enabled))),
        false, JsonObject(),
    )

    private val where = mapOf<String, Any>("latitude" to 52.1, "longitude" to 4.3, "radius" to 100)

    @Test fun unreadableRoutinesGiveNullAndNoneGiveNothing() {
        assertNull(RoutineRegistrations.places(RoutineJson.read("nonsense")))
        assertNull(RoutineRegistrations.beacons(RoutineJson.read("nonsense")))
        assertNull(RoutineRegistrations.places(RoutineJson.read("""{"version":99,"routines":[]}""")))
        assertNull(RoutineRegistrations.places(RoutineJson.read("""{"version":1,"routines":[{"id":"r9"}]}""")))
        assertEquals(emptyList<PlaceRegistration>(), RoutineRegistrations.places(RoutineList.Missing))
    }

    @Test fun aPlaceIsRegisteredOnce_alsoWhenOnlyLeavingStartsSomething() {
        val exit = starter(StarterKind.GEOFENCE, "7", StarterEvent.EXIT, where)
        val off = starter(StarterKind.GEOFENCE, "8", StarterEvent.ENTER, where, enabled = false)
        val places = RoutineRegistrations.places(list(exit, exit, off))
        assertEquals(listOf(PlaceRegistration(7, 52.1, 4.3, 100)), places)
        assertEquals(emptyList<PlaceRegistration>(), RoutineRegistrations.places(list(exit, enabled = false)))
    }

    @Test fun twoBeaconsUnderOneSourceAreBothRegistered() {
        fun beacon(region: String) = starter(
            StarterKind.BEACON, "u", StarterEvent.ENTER, mapOf("region" to region, "uuid" to "u", "major" to 1),
        )
        assertEquals(
            listOf(BeaconRegistration("Hall", "u", 1, 0), BeaconRegistration("Shed", "u", 1, 0)),
            RoutineRegistrations.beacons(list(beacon("Hall"), beacon("Shed"), beacon("Hall"))),
        )
    }

    @Test fun nothingEnabledRemovesTheStaleRegistration() {
        assertEquals(Action.REMOVE, plan(true, true, true, 0))
    }

    @Test fun enabledEntriesAreAdded() {
        assertEquals(Action.ADD, plan(true, true, true, 1))
        assertEquals(Action.ADD, plan(true, true, true, 12))
    }

    @Test fun neverSavedListDoesNothing() {
        assertEquals(Action.NOTHING, plan(true, true, true, -1))
    }

    @Test fun masterOffNotUsableOrNoFinePermissionDoesNothing() {
        for (count in listOf(-1, 0, 3)) {
            assertEquals(Action.NOTHING, plan(false, true, true, count))
            assertEquals(Action.NOTHING, plan(true, false, true, count))
            assertEquals(Action.NOTHING, plan(true, true, false, count))
        }
    }
}
