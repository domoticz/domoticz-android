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
        assertEquals(WifiPlan(true, WifiPrimary.NONE), WifiTransition.plan(off, home))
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
