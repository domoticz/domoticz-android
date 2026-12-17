package nl.hnogames.domoticz.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetGateTest {
    @Test
    fun actionTable() {
        assertEquals(WidgetGateAction.NORMAL, WidgetGate.actionFor(WidgetPremium.PREMIUM))
        assertEquals(WidgetGateAction.UPSELL, WidgetGate.actionFor(WidgetPremium.FREE))
        assertEquals(WidgetGateAction.CACHE_ONLY, WidgetGate.actionFor(WidgetPremium.UNKNOWN))
    }

    @Test
    fun onlyPremiumFetches() {
        assertTrue(WidgetGate.mayFetch(WidgetPremium.PREMIUM))
        assertFalse(WidgetGate.mayFetch(WidgetPremium.FREE))
        assertFalse(WidgetGate.mayFetch(WidgetPremium.UNKNOWN))
    }

    @Test
    fun unknownNeverUpsells() {
        assertTrue(WidgetGate.actionFor(WidgetPremium.UNKNOWN) != WidgetGateAction.UPSELL)
        assertFalse(WidgetGate.configBlocked(WidgetPremium.UNKNOWN))
    }

    @Test
    fun commandIsBlockedWhenFreeOrUnknown() {
        assertEquals(WidgetCommandOutcome.SEND, WidgetGate.commandOutcome(WidgetPremium.PREMIUM))
        assertEquals(WidgetCommandOutcome.REDRAW_UPSELL, WidgetGate.commandOutcome(WidgetPremium.FREE))
        assertEquals(WidgetCommandOutcome.REDRAW_CACHE, WidgetGate.commandOutcome(WidgetPremium.UNKNOWN))
    }

    @Test
    fun onlyFreeBlocksConfig() {
        assertTrue(WidgetGate.configBlocked(WidgetPremium.FREE))
        assertFalse(WidgetGate.configBlocked(WidgetPremium.PREMIUM))
    }

    @Test
    fun upsellScreenWinsOverEverything() {
        val now = 10_000_000_000L
        val state = WidgetScreens.decide(false, false, null, 0, 0, 0, now, upsell = true)
        assertEquals(WidgetState(WidgetScreen.UPSELL), state)
        val withCache = WidgetScreens.decide(true, true, "{}", now, now, 0, now, upsell = true)
        assertEquals(WidgetState(WidgetScreen.UPSELL), withCache)
        assertEquals(WidgetScreen.CONTENT, WidgetScreens.decide(true, true, "{}", now, now, 0, now).screen)
    }
}
