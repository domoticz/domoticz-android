package nl.hnogames.domoticz.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class SpeechRoomStateTest {
    private val kitchen = VoiceRoom(2, "Kitchen")
    private val step = VoiceStep(VoiceKey(VoiceTargetKind.DEVICE, 1), "Lamp", VoiceAction.Off)
    private val ready = VoiceRoomPlan.Ready(kitchen, VoiceRoomScope.LIGHTS, listOf(step), 1)
    private val running = SpeechUiState.SendingMany("Kitchen", VoiceRoomScope.LIGHTS, SpeechAction.OFF, 0, 1, 1)
    private val heard = SpeechMatch.NotFound("kitchen off", emptyList())
    private val result = VoiceRoomResult(1, 0, 1, 0, 0, emptyList(), false)

    private fun reduce(state: SpeechUiState, event: SpeechEvent) = SpeechReducer.reduce(state, event)

    private fun template(plan: VoicePlan, rooms: List<VoiceRoomPlan> = emptyList()) =
        reduce(SpeechUiState.Processing, SpeechEvent.Template(plan, heard, "s", "Home", rooms))

    private val asked = VoicePlan.Ask(VoiceIntent.OFF, emptyList(), rooms = listOf(VoiceRoomChoice(kitchen, VoiceRoomScope.ALL)))

    @Test
    fun anExactRoomRunsAtOnce() {
        assertEquals(running, template(VoicePlan.Room(ready, false)))
    }

    @Test
    fun aRoomThatIsAskedShowsItsCounts() {
        val all = ready.copy(scope = VoiceRoomScope.ALL)
        val state = template(asked, listOf(all)) as SpeechUiState.Asking
        assertEquals(listOf(VoiceChoice(VoiceKey(VoiceTargetKind.ROOM, 2), "Kitchen", VoiceRoomScope.ALL, 1, 1, listOf(1))), state.choices)
        assertEquals(running.copy(scope = VoiceRoomScope.ALL), reduce(state, SpeechEvent.RoomChosen("Kitchen", all, false)))
        assertEquals(
            SpeechUiState.RoomIssue("Kitchen", RoomProblem.UNCHECKED),
            reduce(state, SpeechEvent.RoomChosen("Kitchen", null, false)),
        )
    }

    @Test
    fun aRoomWithOtherMembersThanOfferedIsAskedAgain() {
        val all = ready.copy(scope = VoiceRoomScope.ALL)
        val state = reduce(template(asked, listOf(all)), SpeechEvent.RoomChecking) as SpeechUiState.Asking
        assertTrue(state.checking)
        val other = all.copy(steps = listOf(step.copy(key = VoiceKey(VoiceTargetKind.DEVICE, 9))))
        val more = all.copy(steps = listOf(step, step.copy(key = VoiceKey(VoiceTargetKind.DEVICE, 9))))
        for (now in listOf(other, more)) {
            val again = reduce(state, SpeechEvent.RoomChosen("Kitchen", now, false)) as SpeechUiState.Asking
            assertEquals(false, again.checking)
            assertTrue(again.changed)
            assertEquals(now.steps.map { it.key.idx }, again.choices.single().members)
            assertTrue(reduce(again, SpeechEvent.RoomChosen("Kitchen", now, false)) is SpeechUiState.SendingMany)
        }
    }

    @Test
    fun aDroppedWaitForTheRoomIsNoLongerBusy() {
        val state = reduce(template(asked, listOf(ready)), SpeechEvent.RoomChecking)
        assertEquals(false, (reduce(state, SpeechEvent.Cancel) as SpeechUiState.Asking).checking)
    }

    @Test
    fun aRunAcceptsOnlyItsOwnEvents() {
        for (e in listOf(SpeechEvent.Start, SpeechEvent.Cancel, SpeechEvent.SendOk, SpeechEvent.Run("x", SpeechAction.ON),
            SpeechEvent.RoomChosen("Kitchen", ready, true))
        ) assertEquals(running, reduce(running, e))
        val stopping = reduce(reduce(running, SpeechEvent.RoomProgress(1)), SpeechEvent.RoomStop)
        assertEquals(running.copy(done = 1, stopping = true), stopping)
        assertEquals(
            SpeechUiState.SentMany("Kitchen", VoiceRoomScope.LIGHTS, SpeechAction.OFF, result),
            reduce(stopping, SpeechEvent.RoomDone(result)),
        )
    }

    @Test
    fun roomsThatCannotBeSwitchedSayWhy() {
        fun issue(plan: VoiceRoomPlan) = (template(VoicePlan.Room(plan, true)) as SpeechUiState.RoomIssue).problem
        assertEquals(RoomProblem.EMPTY, issue(VoiceRoomPlan.Empty("Kitchen")))
        assertEquals(RoomProblem.NO_LIGHTS, issue(VoiceRoomPlan.Empty("Kitchen", noLights = true)))
        assertEquals(RoomProblem.TOO_MANY, issue(VoiceRoomPlan.TooMany("Kitchen", 31)))
        assertEquals(RoomProblem.NO_VALUE, issue(VoiceRoomPlan.NoValue("Kitchen")))
        assertTrue(template(VoicePlan.Room(VoiceRoomPlan.Refused("Kitchen", VoiceRefusal.LOCK), true)) is SpeechUiState.Refused)
    }

    @Test
    fun aKilledProcessNeverSendsARoomAgain() {
        assertEquals(null, SpeechSaved.encode(running))
        assertEquals(null, SpeechSaved.encode(SpeechUiState.SentMany("Kitchen", VoiceRoomScope.ALL, SpeechAction.ON, result)))
    }

    @Test
    fun anAskedRoomIsRestoredWithItsScope() {
        val state = template(asked, listOf(ready))
        val saved = SpeechSaved.encode(state)!!
        assertEquals(state, SpeechSaved.decode(saved))
        // without a scope it could be switched wider than offered
        assertEquals(SpeechUiState.Idle, SpeechSaved.decode(saved.replace("\"scope\":\"ALL\",", "")))
    }

    @Test fun severalCommandsRunOnlyOnceAndOnlyWhenConfirmed() {
        val step = VoiceMultiStep(VoiceStep(VoiceKey(VoiceTargetKind.DEVICE, 1), "Hall", VoiceAction.On))
        val shown = SpeechUiState.Several("hall on and porch on", emptyList(), listOf(step, step), 1, null, null)
        val sending = SpeechReducer.reduce(shown, SpeechEvent.RunSeveral)
        assertEquals(SpeechUiState.SendingMany("", null, SpeechAction.TOGGLE, 0, 2, 1), sending)
        assertTrue(sending.busy)
        // a second tap finds the run going
        assertSame(sending, SpeechReducer.reduce(sending, SpeechEvent.RunSeveral))
        assertNull(SpeechSaved.encode(shown))
    }
}
