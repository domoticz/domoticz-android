package nl.hnogames.domoticz.ui.triggers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerHubEntryTest {
    @Test fun onlyPremiumOrARestoredHubIsAllowed() {
        assertTrue(TriggerHubEntry.allowed(premium = true, restored = false))
        assertTrue(TriggerHubEntry.allowed(premium = true, restored = true))
        assertTrue(TriggerHubEntry.allowed(premium = false, restored = true))
        assertFalse(TriggerHubEntry.allowed(premium = false, restored = false))
    }

    private class Gate(var premium: Boolean = false, restored: Boolean = false) {
        val log = mutableListOf<String>()
        var answer: (() -> Unit)? = null

        init {
            TriggerHubEntry.open(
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
