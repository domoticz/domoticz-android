package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.triggers.SceneBlock
import nl.hnogames.domoticz.triggers.TriggerOutcome
import nl.hnogames.domoticz.triggers.run.MemberResult
import nl.hnogames.domoticz.triggers.run.RunEnd
import nl.hnogames.domoticz.triggers.run.RunLimits
import nl.hnogames.domoticz.triggers.run.RunReport

/** What came of switching a room. [skipped] were left alone, [failed] may or may not have run, [notSent] were not tried. */
data class VoiceRoomResult(
    val switched: Int,
    val already: Int,
    val skipped: Int,
    val failed: Int,
    val notSent: Int,
    val failedNames: List<String>,
    val stopped: Boolean,
) {
    /** Everything that was meant is done. */
    val complete: Boolean get() = skipped == 0 && failed == 0 && notSent == 0

    /** Something on the server may be different now. */
    val mayHaveChanged: Boolean get() = switched > 0 || failed > 0
}

/** Pure: how one member of a room run is counted, and what the run adds up to. */
object VoiceRoomRun {
    private const val SKIPPED = "skipped"

    /** Long enough for every member of a room to answer slowly. */
    val LIMITS = RunLimits(maxMembers = VoiceRooms.MAX_STEPS, totalTimeoutMs = 180_000)

    /**
     * [alreadySo] is whether the fetched device reported the wanted state before the command (which is sent anyway);
     * [found] is false when the server no longer has the device. [blocked] is why a scene or group was not switched: one
     * with a guarded member is left out, one whose members could not be read has failed.
     */
    @JvmStatic
    fun memberResult(
        outcome: TriggerOutcome, decision: VoiceSendDecision?, alreadySo: Boolean, found: Boolean, blocked: SceneBlock? = null,
    ): MemberResult =
        when (outcome) {
            TriggerOutcome.SENT -> if (alreadySo) MemberResult.AlreadyInState else MemberResult.Sent
            TriggerOutcome.REFUSED -> MemberResult.Refused(
                if (decision === VoiceSendDecision.Changed || blocked == SceneBlock.UNREADABLE) null else SKIPPED
            )
            TriggerOutcome.REJECTED, TriggerOutcome.WRONG_CODE, TriggerOutcome.NOTHING_TO_SEND -> MemberResult.Refused(null)
            TriggerOutcome.FAILED -> if (found) MemberResult.NoAnswer else MemberResult.Refused(null)
            TriggerOutcome.SERVER_MISSING -> MemberResult.MissingServer
        }

    /** [skippedBefore] are the members the plan already left out. */
    @JvmStatic
    fun result(report: RunReport<VoiceStep>, skippedBefore: Int): VoiceRoomResult {
        var switched = 0
        var already = 0
        var skipped = skippedBefore
        var notSent = 0
        val failed = ArrayList<String>()
        for ((step, result) in report.members) {
            when (result) {
                MemberResult.Sent -> switched++
                MemberResult.AlreadyInState -> already++
                is MemberResult.Refused -> if (result.reason == SKIPPED) skipped++ else failed.add(step.name)
                MemberResult.NoAnswer, MemberResult.MissingServer -> failed.add(step.name)
                MemberResult.NotStarted -> notSent++
            }
        }
        return VoiceRoomResult(switched, already, skipped, failed.size, notSent, failed, report.end == RunEnd.STOPPED)
    }
}
