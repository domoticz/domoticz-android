package nl.hnogames.domoticz.ui.servers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SsidRulesTest {
    @Test fun theQuotesOfAndroidGoAndTheRestStays() {
        assertEquals("My Home ", SsidRules.clean("\"My Home \""))
        assertEquals("\"half", SsidRules.clean("\"half"))
        assertEquals("", SsidRules.clean(null))
    }

    @Test fun whatIsNoNameIsRefused() {
        assertEquals(SsidRules.Refusal.EMPTY, SsidRules.refusal("  ", emptyList()))
        assertEquals(SsidRules.Refusal.UNKNOWN, SsidRules.refusal(SsidRules.clean("<unknown ssid>"), emptyList()))
    }

    @Test fun aNameIsAddedOnceAndCaseCounts() {
        assertEquals(SsidRules.Refusal.DUPLICATE, SsidRules.refusal("Home", listOf("\"Home\"")))
        assertNull(SsidRules.refusal("home", listOf("Home")))
    }

    @Test fun aNameWithSpacesAroundItIsTheSameNetwork() {
        assertEquals(SsidRules.Refusal.DUPLICATE, SsidRules.refusal("Attic", listOf("Attic ")))
    }
}
