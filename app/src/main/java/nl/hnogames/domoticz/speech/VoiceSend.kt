package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.routines.SwitchExecutor.PlannedStep
import nl.hnogames.domoticz.routines.RunOutcome
import nl.hnogames.domoticz.routines.SwitchTarget
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.detail.SetpointMath
import nl.hnogames.domoticz.ui.device.detail.SetpointSpec
import nl.hnogames.domoticzapi.DomoticzValues
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import java.util.Locale

/**
 * One of the things asked about, with the name it had when it was offered. A room has a [scope], and the [count], [skipped]
 * and [members] (idx) of what switching it would do.
 */
data class VoiceChoice(
    val key: VoiceKey, val name: String, val scope: VoiceRoomScope? = null, val count: Int = 0, val skipped: Int = 0,
    val members: List<Int> = emptyList(),
)

/** What a fetched device comes to for a voice command. */
sealed class VoiceSendDecision {
    /** [undo] is what it takes to put the device back, taken from the device as fetched; null when there is nothing to put back. */
    data class Send(val step: PlannedStep.Send, val undo: VoiceUndo? = null) : VoiceSendDecision()
    data class Refused(val reason: VoiceRefusal) : VoiceSendDecision()

    /** The device cannot take the value heard: nothing is sent. [spec] is the setpoint range for a setpoint problem, for the text. */
    data class Invalid(val problem: VoiceValueProblem, val spec: SetpointSpec?) : VoiceSendDecision()

    /** The device is no longer what was heard (renamed, or of another family): nothing is sent. */
    object Changed : VoiceSendDecision()
}

/** What the card model says of a device: its family, its setpoint control, and whether it is an evohome zone. */
data class VoiceDeviceFacts(val family: DeviceFamily, val setpoint: DeviceControl.Setpoint?, val evohomeZone: Boolean) {
    companion object {
        @JvmStatic
        fun of(model: DeviceUiModel): VoiceDeviceFacts =
            VoiceDeviceFacts(model.family, model.controls.filterIsInstance<DeviceControl.Setpoint>().firstOrNull(), model.isEvohomeZone)
    }
}

/** The temperature set preferences (the bounds a device without its own min and max gets). */
data class VoiceSetpointBounds(val prefMin: Double, val prefMax: Double)

/** The texts a finished voice send needs. */
data class VoiceSendTexts(val refusedLock: String, val refusedProtected: String, val changed: String, val serverMissing: String, val signInNeeded: String = "")

/** Pure decisions of sending a command made from a template: which server, whether the device is still the one heard, what to send. */
object VoiceSend {
    /** The server of the catalog the target came from; no passcode is ever sent. */
    @JvmStatic
    fun target(key: VoiceKey, serverId: String?, serverName: String?): SwitchTarget = SwitchTarget(
        key.idx, null, null, key.kind == VoiceTargetKind.SCENE || key.kind == VoiceTargetKind.GROUP, serverId, serverName,
    )

    /**
     * As [decide] for a [VoiceAction]. Order: refusal (lock, security, protected), a changed name, the family, then the value
     * (a level is a whole 0..100, a setpoint is in range and on a step), and only then the send. A level is sent as the card
     * does (switches, dim level, on the device's own scale); a setpoint as the thermostat dialog does.
     */
    @JvmStatic
    fun decide(
        device: DevicesInfo, key: VoiceKey, name: String, action: VoiceAction, facts: VoiceDeviceFacts, bounds: VoiceSetpointBounds, locale: Locale,
        /** True only for a routine action that may operate a lock or protected device; a command from a template never is. */
        guardAllowed: Boolean = false,
    ): VoiceSendDecision {
        if (action !is VoiceAction.Value) {
            val intent = if (action == VoiceAction.On) VoiceIntent.ON else VoiceIntent.OFF
            return withUndo(decide(device, key, name, intent, facts.family, locale, guardAllowed), device, key, name, action, facts)
        }
        if (!guardAllowed) VoiceSendGuard.refusal(device)?.let { return VoiceSendDecision.Refused(it) }
        if (VoiceText.fold(device.name, locale) != VoiceText.fold(name, locale)) return VoiceSendDecision.Changed
        if (!VoicePolicy.controllable(action.intent, facts.family)) return VoiceSendDecision.Changed
        val decision = when (VoicePolicy.valueIntent(action.intent, facts.family)) {
            VoiceIntent.LEVEL -> level(device, action.value)
            VoiceIntent.SETPOINT -> setpoint(device, action.value, facts, bounds)
            else -> VoiceSendDecision.Changed
        }
        return withUndo(decision, device, key, name, action, facts)
    }

    /** A send gets the undo of the device as it is now; any other decision is as it was. */
    private fun withUndo(
        d: VoiceSendDecision, device: DevicesInfo, key: VoiceKey, name: String, action: VoiceAction, facts: VoiceDeviceFacts,
    ): VoiceSendDecision =
        if (d is VoiceSendDecision.Send) d.copy(undo = VoiceUndoPlan.capture(device, key, name, action, facts)) else d

    private fun level(device: DevicesInfo, value: VoiceValue): VoiceSendDecision {
        VoiceValues.level(value.number)?.let { return VoiceSendDecision.Invalid(it, null) }
        val raw = VoiceValues.levelRaw(value.number.toInt(), device.maxDimLevel)
        return VoiceSendDecision.Send(PlannedStep.Send(DomoticzValues.Json.Url.Set.SWITCHES, DomoticzValues.Device.Dimmer.Action.DIM_LEVEL, raw))
    }

    private fun setpoint(device: DevicesInfo, value: VoiceValue, facts: VoiceDeviceFacts, bounds: VoiceSetpointBounds): VoiceSendDecision {
        // an evohome zone goes through its own dialog, and a device without a setpoint has nothing to compare with
        if (facts.evohomeZone || facts.setpoint == null || device.setPoint.isNaN()) return VoiceSendDecision.Invalid(VoiceValueProblem.NOT_SETTABLE, null)
        val spec = SetpointMath.spec(
            if (device.hasMin()) device.min else bounds.prefMin, if (device.hasMax()) device.max else bounds.prefMax,
            if (device.hasStep()) device.step else SetpointMath.DEFAULT_STEP,
        )
        VoiceValues.setpoint(value.number, spec)?.let { return VoiceSendDecision.Invalid(it, spec) }
        val v = value.number.toDouble()
        return VoiceSendDecision.Send(PlannedStep.Send(DomoticzValues.Json.Url.Set.TEMP, SetpointMath.action(device.setPoint, v), 0, v))
    }

    /** Refused first (lock, protected), then a changed name or family; only then the plan of the plain switch command. */
    @JvmStatic
    @JvmOverloads
    fun decide(
        device: DevicesInfo, key: VoiceKey, name: String, intent: VoiceIntent, family: DeviceFamily, locale: Locale,
        guardAllowed: Boolean = false,
    ): VoiceSendDecision {
        if (!guardAllowed) VoiceSendGuard.refusal(device)?.let { return VoiceSendDecision.Refused(it) }
        if (VoiceText.fold(device.name, locale) != VoiceText.fold(name, locale)) return VoiceSendDecision.Changed
        if (!VoicePolicy.controllable(intent, family)) return VoiceSendDecision.Changed
        // a value goes through the overload with a [VoiceAction]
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
    fun event(
        outcome: RunOutcome, reason: String?, decision: VoiceSendDecision?, texts: VoiceSendTexts,
        invalid: (VoiceSendDecision.Invalid) -> String,
    ): SpeechEvent {
        if (outcome == RunOutcome.REFUSED) {
            return SpeechEvent.SendFailed(
                when (decision) {
                    is VoiceSendDecision.Refused ->
                        if (decision.reason == VoiceRefusal.PROTECTED) texts.refusedProtected else texts.refusedLock
                    VoiceSendDecision.Changed -> texts.changed
                    is VoiceSendDecision.Invalid -> invalid(decision)
                    else -> texts.refusedLock
                }
            )
        }
        return SpeechSend.event(outcome, reason, SpeechSendTexts(texts.refusedLock, texts.serverMissing, texts.signInNeeded))
    }

    /** The names to show; a name that more than one choice has gets its idx, so that they can be told apart. */
    @JvmStatic
    fun choiceLabels(choices: List<VoiceChoice>): List<String> {
        // a room is worded apart from a device of the same name
        val count = choices.groupingBy { it.name to (it.scope != null) }.eachCount()
        return choices.map { if ((count[it.name to (it.scope != null)] ?: 0) > 1) "${it.name} (#${it.key.idx})" else it.name }
    }
}
