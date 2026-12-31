package nl.hnogames.domoticz.sensors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorLapsedTest {
    private var told = false
    private val shown = ArrayList<String>()
    private var withdrawn = 0
    private val lapsed = SensorLapsed({ told }, { told = it }) { withdrawn++ }

    private fun state(on: Boolean = true, vararg chosen: PhoneSensor) =
        SensorState(on, 15, chosen.associateWith { true }, null, null, null, null, 0)

    private fun tell(
        state: SensorState? = state(chosen = arrayOf(PhoneSensor.CHARGER)),
        premium: Boolean = false,
        paused: Boolean = true,
        routines: Boolean = false,
        canShow: Boolean = true,
    ) = lapsed.tell(
        premium, paused, state,
        merged = { add -> (routines && canShow).also { if (it) shown += if (add) "both" else "routines" } },
        alone = { canShow.also { if (it) shown += "sensors" } },
    )

    @Test
    fun aPauseIsToldOnce() {
        tell()
        tell()
        assertEquals(listOf("sensors"), shown)
    }

    @Test
    fun itGoesWithTheRoutinesNoticeAsOne() {
        tell(routines = true)
        tell()
        assertEquals(listOf("both"), shown)
    }

    @Test
    fun nothingIsToldWithoutAPremiumSensorBeingSent() {
        tell(state())
        tell(state(on = false, PhoneSensor.CHARGER))
        tell(null)
        tell(paused = false)
        assertEquals(emptyList<String>(), shown)
        // the routines notice still goes on its own
        tell(state(), routines = true)
        assertEquals(listOf("routines"), shown)
        assertFalse(told)
    }

    @Test
    fun oneWhichCouldNotBeShownIsTriedAgain() {
        tell(canShow = false)
        assertFalse(told)
        tell()
        assertTrue(told)
    }

    @Test
    fun theNextEndAfterARenewalIsToldAgain() {
        tell()
        tell(premium = true, paused = false)
        tell()
        assertEquals(listOf("sensors", "sensors"), shown)
    }

    @Test
    fun aRunFollowsTheEndOfAPauseWithPremiumSensors() {
        val premium = state(chosen = arrayOf(PhoneSensor.CHARGER))
        assertTrue(SensorLapsed.resumed(applied = true, paused = false, state = premium))
        assertFalse(SensorLapsed.resumed(applied = false, paused = false, state = premium))
        assertFalse(SensorLapsed.resumed(applied = true, paused = true, state = premium))
        assertFalse(SensorLapsed.resumed(applied = true, paused = false, state = state()))
    }

    @Test
    fun theNotificationGoesWhenPremiumReturns() {
        tell()
        tell(premium = false, paused = false)
        assertEquals(0, withdrawn)
        tell(premium = true, paused = false)
        tell(premium = true, paused = false)
        assertEquals(1, withdrawn)
    }
}
