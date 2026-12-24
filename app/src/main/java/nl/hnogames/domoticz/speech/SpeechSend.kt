package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.triggers.TriggerExecutor.PlannedStep
import nl.hnogames.domoticz.triggers.TriggerOutcome
import nl.hnogames.domoticz.triggers.TriggerTarget
import nl.hnogames.domoticzapi.Containers.DevicesInfo

/** The texts a failed send needs; the sheet shows its own text for an empty reason. */
data class SpeechSendTexts(val refusedLock: String, val serverMissing: String)

/** Pure decisions of sending a heard (or chosen) voice command: which server, what to send, what the sheet is told. */
object SpeechSend {
    /** The entry's own server; an entry saved before scoping keeps null id and name, so it follows the active server. */
    @JvmStatic
    @JvmOverloads
    fun target(info: SpeechInfo, runId: String? = info.id): TriggerTarget = TriggerTarget(
        info.switchIdx, info.switchPassword, info.value, info.isSceneOrGroup,
        info.serverId, info.serverName, runId
    )

    /** A device voice never operates is refused before anything is planned; the rest keeps [SwitchCommandPlan]. */
    @JvmStatic
    fun plan(device: DevicesInfo, action: SpeechAction, value: String?, isSceneOrGroup: Boolean): PlannedStep {
        if (VoiceSendGuard.refuses(device)) return PlannedStep.Refuse
        val command = SwitchCommandPlan.plan(
            device.switchTypeVal, device.statusBoolean, isSceneOrGroup,
            if (isSceneOrGroup) device.type else null, device.levelNames, action.jsonAction, value
        )
        return PlannedStep.Send(command.jsonUrl, command.jsonAction, command.jsonValue)
    }

    /** What the sheet is told of a finished run; [reason] is the server's own words for a refusal. */
    @JvmStatic
    fun event(outcome: TriggerOutcome, reason: String?, texts: SpeechSendTexts): SpeechEvent = when (outcome) {
        TriggerOutcome.SENT -> SpeechEvent.SendOk
        TriggerOutcome.REFUSED -> SpeechEvent.SendFailed(texts.refusedLock)
        TriggerOutcome.SERVER_MISSING -> SpeechEvent.SendFailed(texts.serverMissing)
        TriggerOutcome.REJECTED, TriggerOutcome.WRONG_CODE -> SpeechEvent.SendFailed(reason.orEmpty())
        TriggerOutcome.FAILED, TriggerOutcome.NOTHING_TO_SEND -> SpeechEvent.SendFailed("")
    }
}
