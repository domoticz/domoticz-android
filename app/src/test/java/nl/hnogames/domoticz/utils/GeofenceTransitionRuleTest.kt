package nl.hnogames.domoticz.utils

import nl.hnogames.domoticz.utils.GeofenceTransitionRule.State.INSIDE
import nl.hnogames.domoticz.utils.GeofenceTransitionRule.State.OUTSIDE
import nl.hnogames.domoticz.utils.GeofenceTransitionRule.Transition.ENTER
import nl.hnogames.domoticz.utils.GeofenceTransitionRule.Transition.EXIT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeofenceTransitionRuleTest {
    private class FakeStore : GeofenceStateStore {
        val map = mutableMapOf<Int, GeofenceTransitionRule.State>()
        override fun get(id: Int) = map[id]
        override fun put(id: Int, state: GeofenceTransitionRule.State) { map[id] = state }
        override fun forget(ids: Collection<Int>) { ids.forEach { map.remove(it) } }
    }

    @Test fun unknownRecordsOnly() {
        assertEquals(GeofenceTransitionRule.Decision(false, INSIDE), GeofenceTransitionRule.decide(null, ENTER))
        assertEquals(GeofenceTransitionRule.Decision(false, OUTSIDE), GeofenceTransitionRule.decide(null, EXIT))
    }

    @Test fun sameStateDoesNotFire() {
        assertEquals(GeofenceTransitionRule.Decision(false, INSIDE), GeofenceTransitionRule.decide(INSIDE, ENTER))
        assertEquals(GeofenceTransitionRule.Decision(false, OUTSIDE), GeofenceTransitionRule.decide(OUTSIDE, EXIT))
    }

    @Test fun changedStateFires() {
        assertEquals(GeofenceTransitionRule.Decision(true, INSIDE), GeofenceTransitionRule.decide(OUTSIDE, ENTER))
        assertEquals(GeofenceTransitionRule.Decision(true, OUTSIDE), GeofenceTransitionRule.decide(INSIDE, EXIT))
    }

    @Test fun reRegistrationEnterWhileInsideDoesNotFire() {
        val gate = GeofenceTransitionGate(FakeStore().also { it.put(1, INSIDE) })
        assertFalse(gate.shouldFire(1, ENTER))
        assertFalse(gate.shouldFire(1, ENTER))
    }

    @Test fun gateLearnsThenFiresOnRealChangesOnly() {
        val store = FakeStore()
        val gate = GeofenceTransitionGate(store)
        assertFalse(gate.shouldFire(1, ENTER)) // first report after registering: learn
        assertEquals(INSIDE, store.get(1))
        assertTrue(gate.shouldFire(1, EXIT))
        assertTrue(gate.shouldFire(1, ENTER))
        assertNull(store.get(2))
    }

    @Test fun placesAreHandledSeparately() {
        val store = FakeStore().also { it.put(1, INSIDE); it.put(2, OUTSIDE) }
        val gate = GeofenceTransitionGate(store)
        assertFalse(gate.shouldFire(1, ENTER))
        assertTrue(gate.shouldFire(2, ENTER))
    }

    @Test fun forgottenPlaceStartsUnknown() {
        val store = FakeStore().also { it.put(1, OUTSIDE) }
        store.forget(listOf(1))
        assertFalse(GeofenceTransitionGate(store).shouldFire(1, ENTER))
    }
}
