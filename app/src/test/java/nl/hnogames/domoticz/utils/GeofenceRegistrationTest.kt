package nl.hnogames.domoticz.utils

import nl.hnogames.domoticz.utils.GeofenceRegistration.Action
import nl.hnogames.domoticz.utils.GeofenceRegistration.plan
import org.junit.Assert.assertEquals
import org.junit.Test

class GeofenceRegistrationTest {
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
