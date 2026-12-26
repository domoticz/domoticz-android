package nl.hnogames.domoticz.debug

import nl.hnogames.domoticz.billing.EntitlementRules
import nl.hnogames.domoticz.billing.PremiumState
import nl.hnogames.domoticz.billing.StoreAnswer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PremiumDebugReceiverTest {
    @Test
    fun readsTheThreeStates() {
        PremiumState.values().forEach {
            assertEquals(it, debugEntitlement(it.name.lowercase())?.state)
        }
    }

    @Test
    fun refusesAnythingElse() {
        assertNull(debugEntitlement(null))
        assertNull(debugEntitlement("gold"))
    }

    @Test
    fun answersOfTheStoreDoNotReplaceAForcedState() {
        val answer = StoreAnswer(requestDate = System.currentTimeMillis(), present = true, active = true)
        val forced = debugEntitlement("free")!!
        assertEquals(forced, EntitlementRules.next(forced, answer))
    }

    @Test
    fun storeEndsForcing() {
        val answer = StoreAnswer(requestDate = 1, present = true, active = true)
        val after = EntitlementRules.next(debugEntitlement("store")!!, answer)
        assertEquals(PremiumState.PREMIUM, after.state)
    }
}
