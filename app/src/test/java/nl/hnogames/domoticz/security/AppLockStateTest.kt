package nl.hnogames.domoticz.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockStateTest {

    private var time = 1_000L
    private var on = true
    private val state = AppLockState({ time }, { on })

    private fun unlockedInFront() {
        state.started(exempt = false)
        state.resumed()
        state.unlocked()
    }

    private fun lockedAfterAway(millis: Long): Boolean {
        state.stopped(exempt = false)
        time += millis
        state.started(exempt = false)
        state.resumed()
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
        state.resumed()
        assertTrue(lockedAfterAway(AppLockState.AWAY_MS))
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
        state.resumed()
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
        state.resumed()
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
    fun onlyAnotherAppForAResultIsATrip() {
        assertTrue(AppLockState.isTrip(0, null, "own"))
        assertTrue(AppLockState.isTrip(7, "other", "own"))
        assertFalse(AppLockState.isTrip(7, "own", "own"))
        assertFalse(AppLockState.isTrip(-1, "other", "own"))
    }
}
