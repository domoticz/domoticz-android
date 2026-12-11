package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.ui.device.card.DebounceScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailEditStatesTest {
    private class Fake : DebounceScheduler {
        var now = 1_000L
        private class Entry(val at: Long, val task: Runnable)

        private val queue = mutableListOf<Entry>()

        override fun schedule(delayMs: Long, task: Runnable) {
            queue += Entry(now + delayMs, task)
        }

        override fun cancel(task: Runnable) {
            queue.removeAll { it.task === task }
        }

        fun advance(ms: Long) {
            val end = now + ms
            while (true) {
                val next = queue.filter { it.at <= end }.minByOrNull { it.at } ?: break
                queue.remove(next)
                now = maxOf(now, next.at)
                next.task.run()
            }
            now = end
        }
    }

    private val fake = Fake()
    private val sent = mutableListOf<Int>()
    private val clock = { fake.now }

    // region setpoint

    private fun setpoint(input: SetpointInput = SetpointInput.LIVE, model: Int = 10): SetpointEditState =
        SetpointEditState(clock, fake) { sent += it }.also { it.onModel(input, model, model * 0.5) }

    @Test
    fun aRevertOfASentSetpointIsSentAgain() {
        val s = setpoint(model = 10)
        s.moved(11)
        fake.advance(700)
        assertEquals(listOf(11), sent)
        // the server has not answered: the model is stale
        s.onModel(SetpointInput.LIVE, 10, 5.0)
        assertEquals(11, s.userIndex)
        s.moved(10)
        fake.advance(700)
        assertEquals(listOf(11, 10), sent)
        // the answer of the first send arrives, then the second
        s.onModel(SetpointInput.LIVE, 11, 5.5)
        assertEquals(10, s.userIndex)
        s.onModel(SetpointInput.LIVE, 10, 5.0)
        assertNull(s.userIndex)
        assertEquals(10, s.shownIndex)
    }

    @Test
    fun theUiDoesNotSettleOnTheStaleModelValueWhileSomethingElseWasSent() {
        val s = setpoint(model = 10)
        s.moved(11)
        fake.advance(700)
        s.moved(10)
        // edit equals the stale model, but the device has 11: the edit must stay
        s.onModel(SetpointInput.LIVE, 10, 5.0)
        assertEquals(10, s.userIndex)
        fake.advance(700)
        assertEquals(listOf(11, 10), sent)
    }

    @Test
    fun aChangeBackToTheModelBeforeAnySendSendsNothing() {
        val s = setpoint(model = 10)
        s.moved(11)
        s.moved(10)
        fake.advance(700)
        assertTrue(sent.isEmpty())
        s.onModel(SetpointInput.LIVE, 10, 5.0)
        assertNull(s.userIndex)
    }

    @Test
    fun aNormalChangeIsSentOnceAndSettlesWhenTheDeviceAnswers() {
        val s = setpoint(model = 10)
        s.moved(11)
        s.moved(12)
        fake.advance(700)
        assertEquals(listOf(12), sent)
        s.onModel(SetpointInput.LIVE, 12, 6.0)
        assertNull(s.userIndex)
        assertFalse(s.hold.holding())
    }

    @Test
    fun theHoldEndsAndTheControlShowsTheDeviceAgainWhenNothingArrives() {
        val s = setpoint(model = 10)
        s.moved(11)
        fake.advance(700)
        fake.advance(LiveEdit.HOLD_MS - 1)
        s.onModel(SetpointInput.LIVE, 10, 5.0)
        assertEquals(11, s.userIndex)
        fake.advance(1)
        s.onModel(SetpointInput.LIVE, 10, 5.0)
        assertNull(s.userIndex)
        // after the hold, going to the sent stop is a change again
        s.moved(11)
        fake.advance(700)
        assertEquals(listOf(11, 11), sent)
    }

    @Test
    fun theDraggedStopIsSentAtTheReleaseOnly() {
        val s = setpoint(model = 10)
        s.dragStarted()
        s.moved(12)
        s.moved(14)
        fake.advance(1_000)
        assertTrue(sent.isEmpty())
        s.dragStopped()
        assertEquals(listOf(14), sent)
    }

    @Test
    fun aLiveSetpointWaitingGoesOutOnceAtTeardown() {
        val s = setpoint(model = 10)
        s.moved(12)
        s.teardown()
        s.teardown()
        fake.advance(5_000)
        assertEquals(listOf(12), sent)
    }

    @Test
    fun aConfirmSetpointIsNeverSentByTeardownOrByAPause() {
        val s = setpoint(SetpointInput.CONFIRM, 10)
        s.moved(12)
        fake.advance(5_000)
        s.teardown()
        assertTrue(sent.isEmpty())
        assertEquals(12, s.userIndex)
    }

    @Test
    fun setSendsTheConfirmedStopAndCanRetryAfterACancel() {
        val s = setpoint(SetpointInput.CONFIRM, 10)
        assertFalse(s.canSet())
        s.moved(12)
        assertTrue(s.canSet())
        s.setPressed()
        assertEquals(listOf(12), sent)
        // password cancelled: the page does nothing, Set works again at once
        s.onModel(SetpointInput.CONFIRM, 10, 5.0)
        assertEquals(12, s.userIndex)
        assertTrue(s.canSet())
        s.setPressed()
        assertEquals(listOf(12, 12), sent)
    }

    @Test
    fun aConfirmSetpointReturnsToTheDeviceValueAfterTheHoldOfAFailedSend() {
        val s = setpoint(SetpointInput.CONFIRM, 10)
        s.moved(12)
        s.setPressed()
        fake.advance(LiveEdit.HOLD_MS)
        s.onModel(SetpointInput.CONFIRM, 10, 5.0)
        assertNull(s.userIndex)
        assertFalse(s.canSet())
    }

    @Test
    fun aConfirmEditIsKeptWhileTheUserIsEditing() {
        val s = setpoint(SetpointInput.CONFIRM, 10)
        s.moved(12)
        fake.advance(60_000)
        s.onModel(SetpointInput.CONFIRM, 10, 5.0)
        assertEquals(12, s.userIndex)
    }

    @Test
    fun aConfirmSetSettlesWhenTheDeviceAnswers() {
        val s = setpoint(SetpointInput.CONFIRM, 10)
        s.moved(12)
        s.setPressed()
        s.onModel(SetpointInput.CONFIRM, 12, 6.0)
        assertNull(s.userIndex)
    }

    @Test
    fun theDeviceValueIsShownUnsnappedWhenThereIsNoEdit() {
        val s = SetpointEditState(clock, fake) { sent += it }
        s.onModel(SetpointInput.LIVE, 43, 21.3)
        assertEquals(21.3, s.shownValue { it * 0.5 }!!, 0.0)
        s.moved(44)
        assertEquals(22.0, s.shownValue { it * 0.5 }!!, 0.0)
        val unknown = SetpointEditState(clock, fake) { sent += it }
        unknown.onModel(SetpointInput.LIVE, 0, Double.NaN)
        assertNull(unknown.shownValue { it * 0.5 })
    }

    @Test
    fun aMoveBackToTheStartAfterASendIsSentWhenTheAnswerOfTheSendArrivesBeforeThePause() {
        val s = setpoint(model = 10)
        s.moved(11)
        fake.advance(700)
        assertEquals(listOf(11), sent)
        // the user goes back to A, which waits for its pause; the answer to B arrives
        s.moved(10)
        s.onModel(SetpointInput.LIVE, 11, 5.5)
        assertEquals(10, s.userIndex)
        fake.advance(700)
        assertEquals(listOf(11, 10), sent)
    }

    @Test
    fun aLiveChangeWaitingIsNotSentWhenTheModelTurnsReadOnly() {
        val s = setpoint(model = 10)
        s.moved(12)
        s.onModel(SetpointInput.READ_ONLY, 10, 5.0)
        fake.advance(700)
        assertTrue(sent.isEmpty())
        assertNull(s.userIndex)
    }

    @Test
    fun readOnlyNeverEdits() {
        val s = setpoint(SetpointInput.READ_ONLY, 10)
        s.moved(12)
        assertNull(s.userIndex)
        s.setPressed()
        assertTrue(sent.isEmpty())
    }

    // endregion

    // region level

    private fun level(protected: Boolean) = LevelEditState(clock, fake) { sent += it }.also { it.isProtected = protected }

    @Test
    fun aLevelWaitingGoesOutOnceAtTeardownForAPlainDevice() {
        val l = level(false)
        l.movedByUser(40)
        l.teardown()
        l.teardown()
        fake.advance(5_000)
        assertEquals(listOf(40), sent)
    }

    @Test
    fun aLevelWaitingIsDroppedAtTeardownForAProtectedDevice() {
        val l = level(true)
        l.movedByUser(40)
        l.teardown()
        fake.advance(5_000)
        assertTrue(sent.isEmpty())
        assertNull(l.pending)
    }

    @Test
    fun aReleaseSendsAtOnceAndTheModelDoesNotMoveTheThumbDuringTheHold() {
        val l = level(true)
        l.dragStarted()
        assertTrue(l.keepsUserValue(false))
        l.dragStopped(55)
        assertEquals(listOf(55), sent)
        assertTrue(l.keepsUserValue(false))
        fake.advance(LiveEdit.HOLD_MS)
        assertFalse(l.keepsUserValue(false))
    }

    @Test
    fun theHoldEndsWhenTheThumbIsOnTheModel() {
        val l = level(false)
        l.dragStopped(55)
        assertTrue(l.keepsUserValue(true))
        assertFalse(l.keepsUserValue(false))
    }

    @Test
    fun anAbandonedDragReleasesTheThumb() {
        val l = level(false)
        l.dragStarted()
        l.dragAbandoned()
        assertFalse(l.keepsUserValue(false))
        l.movedByUser(30)
        assertEquals(30, l.pending)
    }

    // endregion

    @Test
    fun aClickGuardLetsOneClickPerSecondThrough() {
        val g = ClickGuard(clock, 1_000)
        assertTrue(g.allow())
        fake.now += 999
        assertFalse(g.allow())
        fake.now += 1
        assertTrue(g.allow())
    }
}
