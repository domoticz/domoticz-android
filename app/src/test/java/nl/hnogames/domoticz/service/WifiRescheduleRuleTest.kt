package nl.hnogames.domoticz.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiRescheduleRuleTest {
    @Test
    fun reschedulesWhileRunningAndEnabled() = assertTrue(WifiRescheduleRule.shouldReschedule(stopped = false, wifiEnabled = true))

    @Test
    fun stopsWhenWorkIsStopped() = assertFalse(WifiRescheduleRule.shouldReschedule(stopped = true, wifiEnabled = true))

    @Test
    fun stopsWhenWifiStartersAreOff() {
        assertFalse(WifiRescheduleRule.shouldReschedule(stopped = false, wifiEnabled = false))
        assertFalse(WifiRescheduleRule.shouldReschedule(stopped = true, wifiEnabled = false))
    }
}
