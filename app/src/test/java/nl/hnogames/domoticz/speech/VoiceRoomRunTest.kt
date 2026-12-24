package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.triggers.TriggerOutcome
import nl.hnogames.domoticz.triggers.run.MemberReport
import nl.hnogames.domoticz.triggers.run.MemberResult
import nl.hnogames.domoticz.triggers.run.RunEnd
import nl.hnogames.domoticz.triggers.run.RunReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceRoomRunTest {
    private fun member(outcome: TriggerOutcome, decision: VoiceSendDecision? = null, alreadySo: Boolean = false, found: Boolean = true) =
        VoiceRoomRun.memberResult(outcome, decision, alreadySo, found)

    private fun report(vararg results: MemberResult, end: RunEnd = RunEnd.COMPLETED) = RunReport(
        results.mapIndexed { i, r -> MemberReport(VoiceStep(VoiceKey(VoiceTargetKind.DEVICE, i), "d$i", VoiceAction.On), r) }, end,
    )

    @Test
    fun everyOutcomeIsCountedForWhatItIs() {
        val result = VoiceRoomRun.result(
            report(
                member(TriggerOutcome.SENT),
                member(TriggerOutcome.SENT, alreadySo = true),
                member(TriggerOutcome.REFUSED, VoiceSendDecision.Refused(VoiceRefusal.PROTECTED)),
                member(TriggerOutcome.REFUSED, VoiceSendDecision.Changed),
                member(TriggerOutcome.REJECTED),
                member(TriggerOutcome.WRONG_CODE),
                member(TriggerOutcome.FAILED),
                member(TriggerOutcome.FAILED, found = false),
                MemberResult.NotStarted,
                end = RunEnd.STOPPED,
            ),
            skippedBefore = 2,
        )
        assertEquals(VoiceRoomResult(1, 1, 3, 5, 1, listOf("d3", "d4", "d5", "d6", "d7"), true), result)
        assertFalse(result.complete)
    }

    @Test
    fun aDeletedDeviceDoesNotCountAsNoAnswer() {
        assertEquals(MemberResult.Refused(null), member(TriggerOutcome.FAILED, found = false))
        assertEquals(MemberResult.NoAnswer, member(TriggerOutcome.FAILED))
        assertEquals(MemberResult.MissingServer, member(TriggerOutcome.SERVER_MISSING))
    }

    @Test
    fun onlyAFullRunIsComplete() {
        assertTrue(VoiceRoomRun.result(report(MemberResult.Sent, MemberResult.AlreadyInState), 0).complete)
        assertFalse(VoiceRoomRun.result(report(MemberResult.Sent), 1).complete)
        assertFalse(VoiceRoomRun.result(report(MemberResult.AlreadyInState), 0).mayHaveChanged)
    }
}
