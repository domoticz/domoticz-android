package nl.hnogames.domoticz.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockStateTest {

    private var time = 1_000L
    private var on = true
    private val state = AppLockState({ time }, { on })

    private fun unlockedInFront() {
        state.started(exempt = false)
        state.resumed(exempt = false)
        state.unlocked()
    }

    private fun lockedAfterAway(millis: Long): Boolean {
        state.stopped(exempt = false)
        time += millis
        state.started(exempt = false)
        state.resumed(exempt = false)
        return state.isLocked()
    }

    @Test
    fun lockedWhenTheProcessStarts() {
        assertTrue(state.isLocked())
        state.started(exempt = false)
        assertTrue(state.isLocked())
    }

    @Test
    fun notLockedWithTheSettingOff() {
        on = false
        assertFalse(state.isLocked())
        state.screenOff()
        assertFalse(state.isLocked())
    }

    @Test
    fun switchingOnMidSessionDoesNotLockAtOnce() {
        on = false
        state.started(exempt = false)
        on = true
        assertFalse(state.isLocked())
        assertTrue(lockedAfterAway(AppLockState.AWAY_MS))
    }

    @Test
    fun timeAwayWhileOffDoesNotCount() {
        unlockedInFront()
        on = false
        state.stopped(exempt = false)
        time += AppLockState.AWAY_MS * 10
        state.started(exempt = false)
        on = true
        assertFalse(state.isLocked())
    }

    @Test
    fun openJustUnderTheAllowance() {
        unlockedInFront()
        assertFalse(lockedAfterAway(AppLockState.AWAY_MS - 1))
    }

    @Test
    fun lockedAtTheAllowanceAndStaysLocked() {
        unlockedInFront()
        assertTrue(lockedAfterAway(AppLockState.AWAY_MS))
        assertTrue(lockedAfterAway(0))
    }

    @Test
    fun lockedWhenReadWhileStillAway() {
        unlockedInFront()
        state.stopped(exempt = false)
        time += AppLockState.AWAY_MS
        assertTrue(state.isLocked())
    }

    @Test
    fun aTripGetsTwoMinutes() {
        unlockedInFront()
        state.tripStarted()
        assertFalse(lockedAfterAway(AppLockState.TRIP_MS - 1))
    }

    @Test
    fun aTripThatTakesTooLongLocks() {
        unlockedInFront()
        state.tripStarted()
        assertTrue(lockedAfterAway(AppLockState.TRIP_MS))
    }

    @Test
    fun aTripCountsOnce() {
        unlockedInFront()
        state.tripStarted()
        assertFalse(lockedAfterAway(AppLockState.AWAY_MS))
        assertTrue(lockedAfterAway(AppLockState.AWAY_MS))
    }

    @Test
    fun aResumeClearsATripThatNeverLeft() {
        unlockedInFront()
        state.tripStarted()
        state.resumed(exempt = false)
        assertTrue(lockedAfterAway(AppLockState.AWAY_MS))
    }

    @Test
    fun aTripAnsweredWithoutLeavingIsNoTrip() {
        unlockedInFront()
        state.tripStarted()
        state.tripAnswered()
        assertTrue(lockedAfterAway(AppLockState.AWAY_MS))
    }

    @Test
    fun anAnswerDoesNotShortenATripWhichIsRunning() {
        unlockedInFront()
        state.tripStarted()
        state.stopped(exempt = false)
        state.tripAnswered()
        time += AppLockState.TRIP_MS - 1
        assertFalse(state.isLocked())
    }

    @Test
    fun screenOffLocksAtOnce() {
        unlockedInFront()
        state.screenOff()
        assertTrue(state.isLocked())
    }

    @Test
    fun screenOffStaysLockedAfterAResume() {
        unlockedInFront()
        state.screenOff()
        state.resumed(exempt = false)
        assertTrue(state.isLocked())
    }

    @Test
    fun screenOffDuringATripLocks() {
        unlockedInFront()
        state.tripStarted()
        state.stopped(exempt = false)
        state.screenOff()
        time += 1
        state.started(exempt = false)
        state.resumed(exempt = false)
        assertTrue(state.isLocked())
    }

    @Test
    fun unlockingAfterScreenOffOpensAgain() {
        unlockedInFront()
        state.screenOff()
        state.unlocked()
        assertFalse(state.isLocked())
    }

    @Test
    fun rotationNeverAsks() {
        unlockedInFront()
        assertFalse(lockedAfterAway(0))
    }

    @Test
    fun oneOfTwoActivitiesStoppingIsNotLeaving() {
        unlockedInFront()
        state.started(exempt = false)
        state.stopped(exempt = false)
        time += AppLockState.AWAY_MS * 10
        assertFalse(state.isLocked())
        assertTrue(lockedAfterAway(AppLockState.AWAY_MS))
    }

    @Test
    fun anExemptActivityDoesNotKeepTheAppOpen() {
        unlockedInFront()
        state.started(exempt = true)
        state.stopped(exempt = false)
        time += AppLockState.AWAY_MS
        state.stopped(exempt = true)
        assertTrue(state.isLocked())
    }

    @Test
    fun anExemptActivityStoppingIsNotLeaving() {
        unlockedInFront()
        state.started(exempt = true)
        state.stopped(exempt = true)
        time += AppLockState.AWAY_MS * 10
        assertFalse(state.isLocked())
    }

    @Test
    fun unlockingWithNothingVisibleStillRunsOut() {
        state.unlocked()
        time += AppLockState.AWAY_MS
        assertTrue(state.isLocked())
    }

    @Test
    fun anExemptResumeKeepsTheTrip() {
        unlockedInFront()
        state.tripStarted()
        state.resumed(exempt = true)
        assertFalse(lockedAfterAway(AppLockState.TRIP_MS - 1))
    }

    @Test
    fun anExemptResumeKeepsALockFromTheScreenGoingOff() {
        unlockedInFront()
        state.screenOff()
        state.resumed(exempt = true)
        assertTrue(state.isLocked())
    }

    @Test
    fun theLimitsAreTenSecondsTwoMinutesAndAtOnce() {
        assertEquals(10_000L, AppLockState.AWAY_MS)
        assertEquals(120_000L, AppLockState.TRIP_MS)
        assertEquals(0L, AppLockState.SCREEN_OFF_MS)
    }

    @Test
    fun onlyAnotherAppForAResultIsATrip() {
        assertTrue(AppLockState.isTrip(0, null, "own", null))
        assertTrue(AppLockState.isTrip(7, "other", "own", "android.intent.action.OPEN_DOCUMENT"))
        assertFalse(AppLockState.isTrip(7, "own", "own", null))
        assertFalse(AppLockState.isTrip(-1, "other", "own", null))
        // a share or a web link gets no longer
        assertFalse(AppLockState.isTrip(-1, null, "own", "android.intent.action.SEND"))
        assertFalse(AppLockState.isTrip(-1, null, "own", "android.intent.action.VIEW"))
    }

    @Test
    fun aSettingsScreenIsATripAlsoWithoutAResult() {
        listOf(
            "android.settings.WIFI_SETTINGS",
            "android.settings.panel.action.INTERNET_CONNECTIVITY",
            "android.health.connect.action.HEALTH_HOME_SETTINGS",
            "androidx.health.ACTION_HEALTH_CONNECT_SETTINGS",
        ).forEach { assertTrue(it, AppLockState.isTrip(-1, null, "own", it)) }
        assertFalse(AppLockState.isTrip(-1, "own", "own", "android.settings.WIFI_SETTINGS"))
    }
}
