package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.triggers.TriggerOutcome
import nl.hnogames.domoticz.triggers.run.MemberReport
import nl.hnogames.domoticz.triggers.run.MemberResult
import nl.hnogames.domoticz.triggers.run.RunEnd
import nl.hnogames.domoticz.triggers.run.RunReport
import nl.hnogames.domoticz.triggers.SceneBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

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
        assertEquals(
            VoiceRoomResult(
                1, 1, 3, 5, 1, listOf("d3", "d4", "d5", "d6", "d7"), true, listOf(VoiceSkipped("d2", VoiceSkip.PROTECTED)),
            ),
            result,
        )
        assertFalse(result.complete)
    }

    @Test
    fun whatIsSkippedIsNamedWithWhy() {
        val guarded = VoiceRoomRun.memberResult(TriggerOutcome.REFUSED, null, false, true, SceneBlock.GUARDED)
        val result = VoiceRoomRun.result(
            report(
                member(TriggerOutcome.REFUSED, VoiceSendDecision.Refused(VoiceRefusal.LOCK)),
                guarded,
                member(TriggerOutcome.REFUSED, VoiceSendDecision.Invalid(VoiceValueProblem.NOT_SETTABLE, null)),
                member(TriggerOutcome.REFUSED),
            ),
            skippedBefore = 1,
        )
        assertEquals(5, result.skipped)
        assertEquals(
            listOf(VoiceSkip.LOCK, VoiceSkip.SCENE_MEMBER, VoiceSkip.VALUE, VoiceSkip.OTHER),
            result.skippedNames.map { it.why },
        )
        assertEquals("d0", result.skippedNames.first().name)
    }

    @Test
    fun aDeletedDeviceDoesNotCountAsNoAnswer() {
        assertEquals(MemberResult.Refused(null), member(TriggerOutcome.FAILED, found = false))
        assertEquals(MemberResult.NoAnswer, member(TriggerOutcome.FAILED))
        assertEquals(MemberResult.MissingServer, member(TriggerOutcome.SERVER_MISSING))
    }

    @Test
    fun aMemberTheSceneGuardStopsIsNotSent() {
        fun blocked(block: SceneBlock) = VoiceRoomRun.memberResult(TriggerOutcome.REFUSED, null, false, true, block)
        assertEquals(MemberResult.Refused(null), blocked(SceneBlock.UNREADABLE))
        for (block in SceneBlock.values().filter { it != SceneBlock.UNREADABLE })
            assertEquals(MemberResult.Refused(VoiceSkip.SCENE_MEMBER.name), blocked(block))
    }

    /** Without the callback the executor does not check what a scene or group holds. */
    @Test
    fun everyPlannedRunAsksForTheMemberGuard() {
        val source = File("src/main/java/nl/hnogames/domoticz/speech/SpeechViewModel.kt").readText()
        val calls = source.split("TriggerExecutor.runPlanned(").drop(1).map(::arguments)
        assertTrue(calls.isNotEmpty())
        calls.forEach { assertTrue(it, it.contains("onBlockedMember")) }
    }

    /** The text of one call up to the parenthesis that closes it, so that a later call cannot stand in for it. */
    private fun arguments(afterOpen: String): String {
        var depth = 1
        val end = afterOpen.indexOfFirst {
            if (it == '(') depth++ else if (it == ')') depth--
            depth == 0
        }
        return afterOpen.substring(0, end)
    }

    @Test
    fun onlyAFullRunIsComplete() {
        assertTrue(VoiceRoomRun.result(report(MemberResult.Sent, MemberResult.AlreadyInState), 0).complete)
        assertFalse(VoiceRoomRun.result(report(MemberResult.Sent), 1).complete)
        assertFalse(VoiceRoomRun.result(report(MemberResult.AlreadyInState), 0).mayHaveChanged)
    }
}
