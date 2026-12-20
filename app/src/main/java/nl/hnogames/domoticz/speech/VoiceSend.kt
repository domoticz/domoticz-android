package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.triggers.TriggerExecutor.PlannedStep
import nl.hnogames.domoticz.triggers.TriggerOutcome
import nl.hnogames.domoticz.triggers.TriggerTarget
import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import java.util.Locale

/** One thing offered to the user: the target and the name it had when it was offered. */
data class VoiceChoice(val key: VoiceKey, val name: String)

/** What a fetched device comes to for a voice command. */
sealed class VoiceSendDecision {
    data class Send(val step: PlannedStep.Send) : VoiceSendDecision()
    data class Refused(val reason: VoiceRefusal) : VoiceSendDecision()

    /** The device is no longer what was heard (renamed, or of another family): nothing is sent. */
    object Changed : VoiceSendDecision()
}

/** The texts a finished voice send needs. */
data class VoiceSendTexts(val refusedLock: String, val refusedProtected: String, val changed: String, val serverMissing: String)

/** Pure decisions of sending a command made from a template: which server, whether the device is still the one heard, what to send. */
object VoiceSend {
    /** The server of the catalog the target came from; no passcode is ever sent. */
    @JvmStatic
    fun target(key: VoiceKey, serverId: String?, serverName: String?): TriggerTarget = TriggerTarget(
        key.idx, null, null, key.kind == VoiceTargetKind.SCENE || key.kind == VoiceTargetKind.GROUP, serverId, serverName, null,
    )

    /** Refused first (lock, protected), then a changed name or family; only then the plan of the plain switch command. */
    @JvmStatic
    fun decide(device: DevicesInfo, key: VoiceKey, name: String, intent: VoiceIntent, family: DeviceFamily, locale: Locale): VoiceSendDecision {
        VoiceSendGuard.refusal(device)?.let { return VoiceSendDecision.Refused(it) }
        if (VoiceText.fold(device.name, locale) != VoiceText.fold(name, locale)) return VoiceSendDecision.Changed
        if (!VoicePolicy.controllable(intent, family)) return VoiceSendDecision.Changed
        // a value is not sent yet
        if (intent != VoiceIntent.ON && intent != VoiceIntent.OFF) return VoiceSendDecision.Changed
        val sceneOrGroup = key.kind == VoiceTargetKind.SCENE || key.kind == VoiceTargetKind.GROUP
        val command = SwitchCommandPlan.plan(
            device.switchTypeVal, device.statusBoolean, sceneOrGroup,
            if (sceneOrGroup) device.type else null, device.levelNames,
            if (intent == VoiceIntent.ON) 1 else 0, null,
        )
        return VoiceSendDecision.Send(PlannedStep.Send(command.jsonUrl, command.jsonAction, command.jsonValue))
    }

    @JvmStatic
    fun stepOf(d: VoiceSendDecision): PlannedStep = when (d) {
        is VoiceSendDecision.Send -> d.step
        else -> PlannedStep.Refuse
    }

    /** What the sheet is told of a finished run; a refusal says why, from the [decision] made for it. */
    @JvmStatic
    fun event(outcome: TriggerOutcome, reason: String?, decision: VoiceSendDecision?, texts: VoiceSendTexts): SpeechEvent {
        if (outcome == TriggerOutcome.REFUSED) {
            return SpeechEvent.SendFailed(
                when (decision) {
                    is VoiceSendDecision.Refused ->
                        if (decision.reason == VoiceRefusal.PROTECTED) texts.refusedProtected else texts.refusedLock
                    VoiceSendDecision.Changed -> texts.changed
                    else -> texts.refusedLock
                }
            )
        }
        return SpeechSend.event(outcome, reason, SpeechSendTexts(texts.refusedLock, texts.serverMissing))
    }

    /** The names to show; a name that more than one choice has gets its idx, so that they can be told apart. */
    @JvmStatic
    fun choiceLabels(choices: List<VoiceChoice>): List<String> {
        val count = choices.groupingBy { it.name }.eachCount()
        return choices.map { if ((count[it.name] ?: 0) > 1) "${it.name} (#${it.key.idx})" else it.name }
    }
}
