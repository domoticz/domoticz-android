package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticzapi.Containers.DevicesInfo
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorRulesTest {
    private val free = PhoneSensor.CHARGING
    private val paid = PhoneSensor.RINGER

    @Test
    fun onlyTurningOnAPremiumSensorNeedsPremium() {
        assertTrue(SensorPolicy.mayChange(free, premium = false, turningOn = true))
        assertFalse(SensorPolicy.mayChange(paid, premium = false, turningOn = true))
        assertTrue(SensorPolicy.mayChange(paid, premium = true, turningOn = true))
        assertTrue(SensorPolicy.mayChange(paid, premium = false, turningOn = false))
    }

    /** Paused is only true after a definite "no premium", so an unknown state is the not paused case. */
    @Test
    fun aPauseStopsOnlyPremiumSensors() {
        for (paused in listOf(false, true)) {
            assertTrue(SensorPolicy.sends(free, chosen = true, paused = paused))
            assertFalse(SensorPolicy.sends(free, chosen = false, paused = paused))
            assertFalse(SensorPolicy.sends(paid, chosen = false, paused = paused))
            assertEquals(!paused, SensorPolicy.sends(paid, chosen = true, paused = paused))
        }
    }

    private val start = 1_000_000_000L

    private fun due(sensor: PhoneSensor, old: String, new: String, after: Long = 1, oldN: Int = 0, newN: Int = 0) =
        SendPlan.isDue(sensor, Sent(oldN, old, start), SensorValue(newN, new), start + after)

    @Test
    fun aNumberIsSentOnAChangeOfItsThreshold() {
        assertTrue(SendPlan.isDue(PhoneSensor.BATTERY_LEVEL, null, SensorValue(0, "5"), start))
        assertFalse(due(PhoneSensor.BATTERY_LEVEL, "80", "80"))
        assertTrue(due(PhoneSensor.BATTERY_LEVEL, "80", "79"))
        assertFalse(due(PhoneSensor.BATTERY_TEMPERATURE, "31.0", "31.4"))
        assertTrue(due(PhoneSensor.BATTERY_TEMPERATURE, "31.0", "30.5"))
        assertFalse(due(PhoneSensor.FREE_STORAGE, "48.2", "48.2"))
        assertFalse(due(PhoneSensor.FREE_STORAGE, "48.2", "48.4"))
        assertTrue(due(PhoneSensor.FREE_STORAGE, "48.2", "48.5"))
        assertTrue(due(PhoneSensor.FREE_STORAGE, "damaged", "48.3"))
    }

    @Test
    fun anUnchangedNumberIsSentAfterAWhileAndAfterTheClockWentBack() {
        assertFalse(due(PhoneSensor.BATTERY_LEVEL, "80", "80", SendPlan.HEARTBEAT_MS - 1))
        assertTrue(due(PhoneSensor.BATTERY_LEVEL, "80", "80", SendPlan.HEARTBEAT_MS))
        assertTrue(due(PhoneSensor.BATTERY_LEVEL, "80", "80", -1))
    }

    @Test
    fun aSwitchOrTextIsOnlySentOnAChange() {
        val day = 24 * 60 * 60 * 1000L
        assertFalse(due(free, "", "", day, 1, 1))
        assertTrue(due(free, "", "", 1, 1, 0))
        assertFalse(due(paid, "Normal", "Normal", day))
        assertFalse(due(paid, "Normal", "Normal", -1))
        assertTrue(due(paid, "Normal", "Silent"))
    }

    @Test
    fun theWaitAfterARefusedSignInGrows() {
        val hour = 60 * 60 * 1000L
        assertFalse(SensorBackoff.waiting(0, 0, start))
        for ((failures, wait) in listOf(1 to hour, 2 to 6 * hour, 3 to 24 * hour, 9 to 24 * hour)) {
            assertTrue(SensorBackoff.waiting(failures, start, start + wait - 1))
            assertFalse(SensorBackoff.waiting(failures, start, start + wait))
        }
        assertFalse(SensorBackoff.waiting(3, start, start - 1))
        assertEquals(0L, SensorBackoff.until(0, 0, start))
        assertEquals(start + 60 * 60_000L, SensorBackoff.until(1, start, start))
        assertEquals(0L, SensorBackoff.until(1, start, start + 60 * 60_000L))
    }

    @Test
    fun aLargerFactorNeedsALargerChange() {
        val last = Sent(0, "50", 0)
        val next = SensorValue(0, "53")
        assertEquals(SendPlan.Due.CHANGED, SendPlan.due(PhoneSensor.BATTERY_LEVEL, last, next, 1))
        assertNull(SendPlan.due(PhoneSensor.BATTERY_LEVEL, last, next, 1, factor = 5))
    }

    @Test
    fun aListedDeviceTellsWhetherItIsUsedAndItsIcon() {
        val row = DevicesInfo(JSONObject("""{"idx":"3","Used":0,"CustomImage":13}"""))
        assertEquals(false, ListedDevice.of(row).used)
        assertEquals(13, ListedDevice.of(row).customImage)
        val bare = ListedDevice.of(DevicesInfo(JSONObject("""{"idx":"3"}""")))
        assertNull(bare.used)
        assertNull(bare.customImage)
    }
}
