package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.routines.SceneBlock
import nl.hnogames.domoticz.routines.RunOutcome
import nl.hnogames.domoticz.routines.run.MemberResult
import nl.hnogames.domoticz.routines.run.RunEnd
import nl.hnogames.domoticz.routines.run.RunLimits
import nl.hnogames.domoticz.routines.run.RunReport

/** Why a member was left alone when it was its turn. */
enum class VoiceSkip { LOCK, PROTECTED, SCENE_MEMBER, VALUE, OTHER }

data class VoiceSkipped(val name: String, val why: VoiceSkip)

/** What came of switching a room. [skipped] were left alone, [failed] may or may not have run, [notSent] were not tried. */
data class VoiceRoomResult(
    val switched: Int,
    val already: Int,
    val skipped: Int,
    val failed: Int,
    val notSent: Int,
    val failedNames: List<String>,
    val stopped: Boolean,
    /** Those of [skipped] that were left alone during the run; the others were left out when it was planned. */
    val skippedNames: List<VoiceSkipped> = emptyList(),
) {
    /** Everything that was meant is done. */
    val complete: Boolean get() = skipped == 0 && failed == 0 && notSent == 0

    /** Something on the server may be different now. */
    val mayHaveChanged: Boolean get() = switched > 0 || failed > 0
}

/** Pure: how one member of a room run is counted, and what the run adds up to. */
object VoiceRoomRun {
    /** Long enough for every member of a room to answer slowly. */
    val LIMITS = RunLimits(maxMembers = VoiceRooms.MAX_STEPS, totalTimeoutMs = 180_000)

    /**
     * [alreadySo] is whether the fetched device reported the wanted state before the command (which is sent anyway);
     * [found] is false when the server no longer has the device. [blocked] is why a scene or group was not switched: one
     * with a guarded member is left out, one whose members could not be read has failed.
     */
    @JvmStatic
    fun memberResult(
        outcome: RunOutcome, decision: VoiceSendDecision?, alreadySo: Boolean, found: Boolean, blocked: SceneBlock? = null,
    ): MemberResult =
        when (outcome) {
            RunOutcome.SENT -> if (alreadySo) MemberResult.AlreadyInState else MemberResult.Sent
            RunOutcome.REFUSED -> MemberResult.Refused(
                // the reason names a skip; without one the member counts as failed
                if (decision === VoiceSendDecision.Changed || blocked == SceneBlock.UNREADABLE) null
                else skip(decision, blocked).name
            )
            RunOutcome.REJECTED, RunOutcome.WRONG_CODE, RunOutcome.NOTHING_TO_SEND, RunOutcome.SIGN_IN_NEEDED ->
                MemberResult.Refused(null)
            RunOutcome.FAILED -> if (found) MemberResult.NoAnswer else MemberResult.Refused(null)
            RunOutcome.SERVER_MISSING -> MemberResult.MissingServer
        }

    private fun skip(decision: VoiceSendDecision?, blocked: SceneBlock?): VoiceSkip = when {
        blocked == SceneBlock.GUARDED -> VoiceSkip.SCENE_MEMBER
        decision is VoiceSendDecision.Refused ->
            if (decision.reason == VoiceRefusal.PROTECTED) VoiceSkip.PROTECTED else VoiceSkip.LOCK
        decision is VoiceSendDecision.Invalid -> VoiceSkip.VALUE
        else -> VoiceSkip.OTHER
    }

    /** [skippedBefore] are the members the plan already left out. */
    @JvmStatic
    fun result(report: RunReport<VoiceStep>, skippedBefore: Int): VoiceRoomResult {
        var switched = 0
        var already = 0
        val skipped = ArrayList<VoiceSkipped>()
        var notSent = 0
        val failed = ArrayList<String>()
        for ((step, result) in report.members) {
            when (result) {
                MemberResult.Sent -> switched++
                MemberResult.AlreadyInState -> already++
                is MemberResult.Refused -> {
                    val why = result.reason
                    if (why != null) skipped.add(VoiceSkipped(step.name, VoiceSkip.valueOf(why))) else failed.add(step.name)
                }
                MemberResult.NoAnswer, MemberResult.MissingServer -> failed.add(step.name)
                MemberResult.NotStarted -> notSent++
            }
        }
        return VoiceRoomResult(
            switched, already, skippedBefore + skipped.size, failed.size, notSent, failed, report.end == RunEnd.STOPPED, skipped,
        )
    }
}
