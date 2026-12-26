package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.routines.engine.RoutineFixtures
import nl.hnogames.domoticz.routines.engine.RoutineJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutinesEntryTest {
    @Test fun onlyPremiumOrARestoredHubIsAllowed() {
        assertTrue(RoutinesEntry.allowed(premium = true, restored = false))
        assertTrue(RoutinesEntry.allowed(premium = true, restored = true))
        assertTrue(RoutinesEntry.allowed(premium = false, restored = true))
        assertFalse(RoutinesEntry.allowed(premium = false, restored = false))
    }

    @Test fun whilePausedTheHubOpensForStoredRoutinesOnly() {
        val stored = RoutineJson.read(RoutineFixtures.file(RoutineFixtures.json()))
        assertTrue(RoutinesEntry.pausedHub(true, stored))
        assertFalse(RoutinesEntry.pausedHub(false, stored))
        assertFalse(RoutinesEntry.pausedHub(true, RoutineJson.read(null)))
        assertTrue(RoutinesEntry.pausedHub(true, RoutineJson.read("damaged")))
    }

    @Test fun whilePausedOnlySwitchingOffAndRemovingWork() {
        assertEquals(listOf(HubAction.SWITCH_OFF, HubAction.DELETE), HubAction.values().filter { it.allowed(true) })
        assertEquals(HubAction.values().toList(), HubAction.values().filter { it.allowed(false) })
    }

    private class Gate(var premium: Boolean = false, restored: Boolean = false) {
        val log = mutableListOf<String>()
        var answer: (() -> Unit)? = null

        init {
            RoutinesEntry.open(
                { premium }, restored, { answer = it }, { log += "waiting" }, { log += "show" }, { log += "reject" },
            )
        }
    }

    @Test fun aColdStartWaitsForTheAnswerBeforeRejecting() {
        val gate = Gate()
        assertEquals(listOf("waiting"), gate.log)
        gate.premium = true
        gate.answer!!()
        assertEquals(listOf("waiting", "show"), gate.log)
    }

    @Test fun withoutPremiumAfterTheWaitItRejects() {
        val gate = Gate()
        gate.answer!!()
        assertEquals(listOf("waiting", "reject"), gate.log)
    }

    @Test fun whoIsAlreadyAllowedIsNotAsked() {
        for (gate in listOf(Gate(premium = true), Gate(restored = true))) {
            assertEquals(listOf("show"), gate.log)
            assertNull(gate.answer)
        }
    }
}
