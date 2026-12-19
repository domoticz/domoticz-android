package nl.hnogames.domoticz.triggers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WifiTransitionTest {
    private val home = WifiFacts("home", true)
    private val work = WifiFacts("work", true)
    private val off = WifiFacts("cafe", false)

    @Test
    fun ssidIsCleanedAndNullSafe() {
        assertEquals("home", WifiTransition.currentSsid("\"home\"", true))
        assertNull(WifiTransition.currentSsid(null, true))
        assertNull(WifiTransition.currentSsid("<unknown ssid>", true))
        assertEquals("<unknown ssid>", WifiTransition.currentSsid("<unknown ssid>", false))
    }

    @Test
    fun matchIgnoresEntriesWithoutSsid() {
        val list = listOf(WifiFacts(null, true), home)
        assertEquals(home, WifiTransition.match(list, "home"))
        assertNull(WifiTransition.match(list, "other"))
        assertNull(WifiTransition.match(list, null))
        assertNull(WifiTransition.match(listOf(WifiFacts(null, true)), "<unknown ssid>"))
    }

    @Test
    fun joinFirstNetworkSwitchesOn() {
        assertEquals(WifiPlan(false, WifiPrimary.CURRENT_ON), WifiTransition.plan(home, null))
    }

    @Test
    fun sameNetworkAgainDoesNothing() {
        assertEquals(WifiPlan(false, WifiPrimary.NONE), WifiTransition.plan(home, home))
    }

    @Test
    fun movingBetweenKnownNetworksSwitchesPreviousOffAndNewOn() {
        assertEquals(WifiPlan(true, WifiPrimary.CURRENT_ON), WifiTransition.plan(work, home))
    }

    @Test
    fun movingToDisabledEntryOnlySwitchesPreviousOff() {
        assertEquals(WifiPlan(true, WifiPrimary.NONE, forgetPrevious = true), WifiTransition.plan(off, home))
    }

    @Test
    fun movingToDisabledEntryForgetsPreviousSoReturningSwitchesOnAgain() {
        val plan = WifiTransition.plan(off, home)
        assertEquals(true, plan.forgetPrevious)
        // the worker cleared the remembered entry, so coming back to home is not "already processed"
        assertEquals(WifiPlan(false, WifiPrimary.CURRENT_ON), WifiTransition.plan(home, null))
    }

    @Test
    fun otherPlansKeepThePreviousEntry() {
        assertEquals(false, WifiTransition.plan(work, home).forgetPrevious)
        assertEquals(false, WifiTransition.plan(home, home).forgetPrevious)
        assertEquals(false, WifiTransition.plan(null, home).forgetPrevious)
    }

    @Test
    fun leavingKnownNetworkSwitchesPreviousOff() {
        assertEquals(WifiPlan(false, WifiPrimary.PREVIOUS_OFF), WifiTransition.plan(null, home))
    }

    @Test
    fun leavingWithDisabledPreviousOrNoPreviousDoesNothing() {
        assertEquals(WifiPlan(false, WifiPrimary.NONE), WifiTransition.plan(null, off))
        assertEquals(WifiPlan(false, WifiPrimary.NONE), WifiTransition.plan(null, null))
    }

    @Test
    fun disabledCurrentWithoutPreviousDoesNothing() {
        assertEquals(WifiPlan(false, WifiPrimary.NONE), WifiTransition.plan(off, null))
    }
}
