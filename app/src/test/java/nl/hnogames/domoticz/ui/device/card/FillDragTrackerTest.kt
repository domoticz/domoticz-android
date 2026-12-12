package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticz.ui.device.card.FillDragTracker.Phase
import nl.hnogames.domoticz.ui.device.card.FillDragTracker.Decision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FillDragTrackerTest {
    private val slop = 8f
    private val width = 400f

    private fun tracker(start: Float = 0.5f, rtl: Boolean = false) =
        FillDragTracker(slop).also { it.down(100f, 100f, start, width, rtl) }

    // region claiming

    @Test
    fun smallMovesAreNotADrag() {
        val t = tracker()
        val m = t.move(108f, 100f) // exactly the slop
        assertEquals(Phase.UNDECIDED, m.phase)
        assertFalse(m.claimed)
        assertNull(t.up(100))
    }

    @Test
    fun movingPastTheSlopSidewaysClaims() {
        val t = tracker()
        val m = t.move(109f, 100f)
        assertTrue(m.claimed)
        assertEquals(Phase.CLAIMED, m.phase)
        assertEquals(0.5f + 9f / width, m.fraction, 0.0001f)
    }

    @Test
    fun tinyMovesStayUndecidedWhateverTheirDirection() {
        val t = tracker()
        assertEquals(Phase.UNDECIDED, t.move(103f, 105f).phase) // mostly vertical but within the slop
        assertEquals(Phase.UNDECIDED, t.move(106f, 104f).phase)
        assertEquals(Phase.UNDECIDED, t.move(108f, 108f).phase) // exactly the slop on both
    }

    @Test
    fun aSidewaysDragWithVerticalJitterClaims() {
        val t = tracker()
        assertEquals(Phase.UNDECIDED, t.move(104f, 107f).phase)
        val m = t.move(115f, 111f) // dy is past the slop, dx is further
        assertTrue(m.claimed)
        assertEquals(Phase.CLAIMED, m.phase)
    }

    @Test
    fun aClearVerticalSwipeReleases() {
        val t = tracker()
        assertEquals(Phase.UNDECIDED, t.move(101f, 105f).phase)
        assertEquals(Phase.REJECTED, t.move(103f, 125f).phase)
        assertFalse(t.move(300f, 125f).claimed)
        assertNull(t.up(100))
    }

    @Test
    fun aDiagonalPastTheSlopClaimsWhenSidewaysIsAtLeastAsFar() {
        assertEquals(Decision.CLAIM, FillDragTracker.decide(12f, 12f, slop))
        assertEquals(Decision.CLAIM, FillDragTracker.decide(13f, 12f, slop))
        assertEquals(Decision.RELEASE, FillDragTracker.decide(11f, 12f, slop))
        assertEquals(Decision.UNDECIDED, FillDragTracker.decide(8f, 8f, slop))
    }

    @Test
    fun aClaimedDragIsNotRejectedByLaterVerticalMovement() {
        val t = tracker()
        t.move(150f, 100f)
        val m = t.move(160f, 400f)
        assertEquals(Phase.CLAIMED, m.phase)
        assertEquals(0.5f + 60f / width, m.fraction, 0.0001f)
    }

    @Test
    fun movesBeforeADownDoNothing() {
        val t = FillDragTracker(slop)
        assertEquals(Phase.IDLE, t.move(500f, 0f).phase)
        assertNull(t.up(100))
    }

    // endregion

    // region fraction

    @Test
    fun fractionFollowsTheFingerFromTheStart() {
        val t = tracker(start = 0.25f)
        t.move(120f, 100f)
        assertEquals(0.25f + 100f / width, t.move(200f, 100f).fraction, 0.0001f)
        assertEquals(0.25f - 50f / width, t.move(50f, 100f).fraction, 0.0001f)
    }

    @Test
    fun rightToLeftMirrorsTheDirection() {
        val t = tracker(start = 0.5f, rtl = true)
        t.move(80f, 100f)
        assertEquals(0.5f + 100f / width, t.move(0f, 100f).fraction, 0.0001f) // to the left grows
        assertEquals(0.5f - 100f / width, t.move(200f, 100f).fraction, 0.0001f)
    }

    @Test
    fun fractionIsClamped() {
        val t = tracker(start = 0.9f)
        t.move(130f, 100f)
        assertEquals(1f, t.move(900f, 100f).fraction, 0f)
        assertEquals(0f, t.move(-900f, 100f).fraction, 0f)
    }

    @Test
    fun theStartFractionIsClamped() {
        val t = FillDragTracker(slop).also { it.down(0f, 0f, 3f, width, false) }
        assertEquals(1f, t.fraction, 0f)
    }

    @Test
    fun aZeroWidthDoesNotDivideByZero() {
        val t = FillDragTracker(slop).also { it.down(0f, 0f, 0.5f, 0f, false) }
        val m = t.move(20f, 0f)
        assertEquals(1f, m.fraction, 0f)
    }

    // endregion

    // region ticks

    @Test
    fun aTickIsReportedEachTimeA10PercentBoundaryIsCrossed() {
        val t = tracker(start = 0.05f)
        val first = t.move(120f, 100f) // 0.05 + 0.05 = 0.10: crosses 10%
        assertTrue(first.claimed)
        assertTrue(first.tick)
        assertFalse(t.move(125f, 100f).tick) // 0.1125
        assertFalse(t.move(130f, 100f).tick) // 0.125
        assertTrue(t.move(170f, 100f).tick) // 0.225
        assertTrue(t.move(100f, 100f).tick) // back to 0.05: down across two boundaries is one tick
    }

    @Test
    fun noTickInsideABucket() {
        val t = tracker(start = 0.52f)
        assertFalse(t.move(110f, 100f).tick) // 0.545
    }

    @Test
    fun clampedEndsDoNotTickRepeatedly() {
        val t = tracker(start = 0.95f)
        t.move(120f, 100f)
        assertFalse(t.move(900f, 100f).tick.and(t.move(901f, 100f).tick))
        assertFalse(t.move(902f, 100f).tick)
    }

    // endregion

    // region release

    @Test
    fun releaseGivesTheLevelOnTheDeviceScale() {
        val t = tracker(start = 0f)
        t.move(160f, 100f) // 0.15
        assertEquals(15, t.up(100)) // 15% of 100
        val t15 = tracker(start = 0f)
        t15.move(260f, 100f) // 0.40
        assertEquals(6, t15.up(15)) // round(0.4 x 15)
    }

    @Test
    fun maxDimLevelZeroMeansOneHundred() {
        assertEquals(100, FillDragTracker.effectiveMax(0))
        assertEquals(100, FillDragTracker.effectiveMax(-1))
        assertEquals(15, FillDragTracker.effectiveMax(15))
        val t = tracker(start = 0.5f)
        t.move(120f, 100f)
        assertEquals(55, t.up(0))
    }

    @Test
    fun theLevelIsCappedAtOneHundred() {
        assertEquals(100, FillDragTracker.levelAt(1f, 255))
        assertEquals(100, FillDragTracker.levelAt(0.9f, 255))
        assertEquals(50, FillDragTracker.levelAt(0.5f, 100))
        assertEquals(0, FillDragTracker.levelAt(0f, 255))
        assertEquals(15, FillDragTracker.levelAt(1f, 15))
    }

    @Test
    fun releaseWithoutAClaimSendsNothingAndResets() {
        val t = tracker()
        t.move(103f, 100f)
        assertNull(t.up(100))
        assertEquals(Phase.IDLE, t.phase)
    }

    @Test
    fun cancelRevertsTheFractionAndSendsNothing() {
        val t = tracker(start = 0.3f)
        t.move(200f, 100f)
        t.cancel()
        assertEquals(0.3f, t.fraction, 0f)
        assertEquals(Phase.IDLE, t.phase)
        assertNull(t.up(100))
    }

    @Test
    fun aSecondGestureStartsClean() {
        val t = tracker()
        t.move(101f, 140f) // rejected
        t.down(50f, 50f, 0.2f, width, false)
        assertEquals(Phase.UNDECIDED, t.phase)
        assertTrue(t.move(90f, 50f).claimed)
    }

    // endregion

    // region keys

    @Test
    fun stepsAreTenPercentWithAMinimumOfOne() {
        assertEquals(10, FillDragTracker.stepRaw(100))
        assertEquals(2, FillDragTracker.stepRaw(15)) // 1.5 rounds to 2
        assertEquals(1, FillDragTracker.stepRaw(4))
        assertEquals(10, FillDragTracker.stepRaw(0))
    }

    @Test
    fun theRightKeyIncreasesInLtrAndDecreasesInRtl() {
        assertEquals(1, FillDragTracker.stepDirection(rightKey = true, rtl = false))
        assertEquals(-1, FillDragTracker.stepDirection(rightKey = false, rtl = false))
        assertEquals(-1, FillDragTracker.stepDirection(rightKey = true, rtl = true))
        assertEquals(1, FillDragTracker.stepDirection(rightKey = false, rtl = true))
    }

    @Test
    fun steppingIsClampedToTheRange() {
        assertEquals(60, FillDragTracker.stepped(50, 1, 100))
        assertEquals(40, FillDragTracker.stepped(50, -1, 100))
        assertEquals(100, FillDragTracker.stepped(95, 1, 100))
        assertEquals(0, FillDragTracker.stepped(3, -1, 100))
        assertEquals(15, FillDragTracker.stepped(14, 1, 15))
        // MaxDimLevel above 100: what is sent is capped at 100, so stepping stops there too
        assertEquals(100, FillDragTracker.stepped(95, 1, 150))
        assertEquals(100, FillDragTracker.stepped(100, 1, 150))
        assertEquals(0, FillDragTracker.stepped(5, -1, 150))
    }

    // endregion

    @Test
    fun decideClaimsReleasesOrWaits() {
        assertEquals(Decision.UNDECIDED, FillDragTracker.decide(8f, 0f, 8f))
        assertEquals(Decision.UNDECIDED, FillDragTracker.decide(3f, 5f, 8f))
        assertEquals(Decision.CLAIM, FillDragTracker.decide(9f, 4f, 8f))
        assertEquals(Decision.CLAIM, FillDragTracker.decide(9f, 9f, 8f))
        assertEquals(Decision.RELEASE, FillDragTracker.decide(2f, 9f, 8f))
    }
}
