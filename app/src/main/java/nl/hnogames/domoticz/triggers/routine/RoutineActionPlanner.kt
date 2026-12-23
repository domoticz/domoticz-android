package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.speech.SwitchCommandPlan
import nl.hnogames.domoticz.speech.VoiceAction
import nl.hnogames.domoticz.speech.VoiceDeviceFacts
import nl.hnogames.domoticz.speech.VoiceIntent
import nl.hnogames.domoticz.speech.VoiceKey
import nl.hnogames.domoticz.speech.VoicePolicy
import nl.hnogames.domoticz.speech.VoiceRefusal
import nl.hnogames.domoticz.speech.VoiceSend
import nl.hnogames.domoticz.speech.VoiceSendDecision
import nl.hnogames.domoticz.speech.VoiceSendGuard
import nl.hnogames.domoticz.speech.VoiceSetpointBounds
import nl.hnogames.domoticz.speech.VoiceTargetKind
import nl.hnogames.domoticz.speech.VoiceText
import nl.hnogames.domoticz.speech.VoiceUnit
import nl.hnogames.domoticz.speech.VoiceValue
import nl.hnogames.domoticz.speech.VoiceValueProblem
import nl.hnogames.domoticz.triggers.TriggerCommandPlan
import nl.hnogames.domoticz.triggers.TriggerDevice
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerExecutor.PlannedStep
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerOutcome
import nl.hnogames.domoticz.triggers.run.MemberResult
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceUiMapper
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.DomoticzValues
import java.math.BigDecimal
import java.util.Locale

/** Why an action sends nothing. */
enum class RoutineRefusal {
    /** The device or scene is no longer there. */
    MISSING,

    /** It was renamed, is now a scene instead of a device (or the other way), or cannot take this command anymore. */
    CHANGED,
    LOCK,
    PROTECTED,

    /** A scene or group cannot take this command (a scene is only switched on), or a push button cannot be toggled. */
    UNSUPPORTED,
    COLOR_NOT_YET,
    UNKNOWN_STATE,

    /** The stored value is absent, not a number, or given where none belongs. */
    BAD_VALUE,
    LEVEL_RANGE,
    LEVEL_WHOLE,
    SETPOINT_RANGE,
    SETPOINT_STEP,
    NOT_SETTABLE,

    /** The selector no longer has this level. */
    NO_SUCH_LEVEL,
}

sealed class RoutinePlan {
    /** [step] is a send, or a no-op when there is nothing to do. */
    data class Step(val step: PlannedStep) : RoutinePlan()
    data class Refused(val reason: RoutineRefusal) : RoutinePlan()
}

/**
 * Pure decision of what one routine action sends, judged on the freshly fetched device. No passcode is ever used: locks,
 * security panels and protected devices, scenes and groups are always refused. The members of a scene or group are
 * not looked at.
 */
object RoutineActionPlanner {
    /**
     * @param device the device, scene or group just fetched for [action], null when there is none
     * @param kind the kind and [event] of the trigger that started the run; only [RoutineCommand.FOLLOW_TRIGGER] uses them
     * @param bounds the setpoint range of a device that reports none
     */
    fun plan(
        action: RoutineAction,
        kind: TriggerKind,
        event: TriggerEvent,
        device: DevicesInfo?,
        mapper: DeviceUiMapper,
        bounds: VoiceSetpointBounds,
        locale: Locale,
    ): RoutinePlan {
        if (device == null || device.idx != action.idx) return refused(RoutineRefusal.MISSING)
        val type = device.type
        val sceneOrGroup = type == DomoticzValues.Scene.Type.SCENE || type == DomoticzValues.Scene.Type.GROUP
        // the lookup for a scene can come back with a plain device of the same idx
        if (sceneOrGroup != action.isSceneOrGroup) return refused(RoutineRefusal.CHANGED)
        VoiceSendGuard.refusal(device)?.let { return refused(refusalOf(it)) }
        if (VoiceText.fold(device.name, locale) != VoiceText.fold(action.name, locale)) return refused(RoutineRefusal.CHANGED)

        val command = action.command
        if (command == RoutineCommand.COLOR) return refused(RoutineRefusal.COLOR_NOT_YET)
        if (command == RoutineCommand.FOLLOW_TRIGGER) return follow(action, kind, event, device, sceneOrGroup)

        val group = type == DomoticzValues.Scene.Type.GROUP
        if (sceneOrGroup && !(command == RoutineCommand.ON || (group && command == RoutineCommand.OFF))) {
            return refused(RoutineRefusal.UNSUPPORTED)
        }
        val facts = when {
            group -> VoiceDeviceFacts(DeviceFamily.GROUP, null, false)
            sceneOrGroup -> VoiceDeviceFacts(DeviceFamily.SCENE, null, false)
            else -> VoiceDeviceFacts.of(mapper.fromDevice(device))
        }
        val key = VoiceKey(
            when {
                group -> VoiceTargetKind.GROUP
                sceneOrGroup -> VoiceTargetKind.SCENE
                else -> VoiceTargetKind.DEVICE
            },
            action.idx,
        )

        fun voice(voiceAction: VoiceAction) =
            of(VoiceSend.decide(device, key, action.name, voiceAction, facts, bounds, locale))

        return when (command) {
            RoutineCommand.ON -> voice(VoiceAction.On)
            RoutineCommand.OFF -> voice(VoiceAction.Off)
            RoutineCommand.TOGGLE -> toggle(device, facts.family)
            RoutineCommand.LEVEL -> number(action.value)
                ?.let { voice(VoiceAction.Value(VoiceIntent.LEVEL, VoiceValue(it, VoiceUnit.PERCENT))) }
                ?: refused(RoutineRefusal.BAD_VALUE)
            RoutineCommand.SETPOINT -> number(action.value)
                ?.let { voice(VoiceAction.Value(VoiceIntent.SETPOINT, VoiceValue(it, VoiceUnit.DEGREES))) }
                ?: refused(RoutineRefusal.BAD_VALUE)
            RoutineCommand.SELECTOR_LEVEL -> selectorLevel(action.value, device, mapper)
            RoutineCommand.COLOR, RoutineCommand.FOLLOW_TRIGGER -> refused(RoutineRefusal.UNSUPPORTED)
        }
    }

    /**
     * What the runner makes of the outcome of a planned send. [reason] is what the server said, if anything. A timeout or
     * a failed lookup is [MemberResult.NoAnswer]: it may have run.
     */
    fun memberResult(outcome: TriggerOutcome, reason: String? = null): MemberResult = when (outcome) {
        TriggerOutcome.SENT -> MemberResult.Sent
        TriggerOutcome.NOTHING_TO_SEND -> MemberResult.AlreadyInState
        TriggerOutcome.WRONG_CODE, TriggerOutcome.REJECTED, TriggerOutcome.REFUSED -> MemberResult.Refused(reason)
        TriggerOutcome.FAILED -> MemberResult.NoAnswer
        TriggerOutcome.SERVER_MISSING -> MemberResult.MissingServer
    }

    private fun refused(reason: RoutineRefusal) = RoutinePlan.Refused(reason)

    private fun refusalOf(reason: VoiceRefusal) = when (reason) {
        VoiceRefusal.LOCK -> RoutineRefusal.LOCK
        VoiceRefusal.PROTECTED -> RoutineRefusal.PROTECTED
    }

    private fun number(value: Double?): BigDecimal? =
        value?.takeIf { it.isFinite() }?.let { BigDecimal.valueOf(it) }

    private fun of(decision: VoiceSendDecision): RoutinePlan = when (decision) {
        is VoiceSendDecision.Send -> RoutinePlan.Step(decision.step)
        is VoiceSendDecision.Refused -> refused(refusalOf(decision.reason))
        is VoiceSendDecision.Invalid -> refused(
            when (decision.problem) {
                VoiceValueProblem.LEVEL_RANGE -> RoutineRefusal.LEVEL_RANGE
                VoiceValueProblem.LEVEL_WHOLE -> RoutineRefusal.LEVEL_WHOLE
                VoiceValueProblem.SETPOINT_RANGE -> RoutineRefusal.SETPOINT_RANGE
                VoiceValueProblem.SETPOINT_STEP -> RoutineRefusal.SETPOINT_STEP
                VoiceValueProblem.NOT_SETTABLE -> RoutineRefusal.NOT_SETTABLE
            }
        )
        VoiceSendDecision.Changed -> refused(RoutineRefusal.CHANGED)
    }

    /** No status, a blind stopped halfway or a mixed group: there is no telling which way a toggle should go. */
    private fun unknownState(device: DevicesInfo): Boolean {
        val status = device.status
        return status.isNullOrBlank() || status.equals("Stopped", ignoreCase = true) || status.equals("Mixed", ignoreCase = true)
    }

    private fun toggle(device: DevicesInfo, family: DeviceFamily): RoutinePlan {
        if (family == DeviceFamily.PUSH) return refused(RoutineRefusal.UNSUPPORTED)
        if (!VoicePolicy.controllable(VoiceIntent.ON, family)) return refused(RoutineRefusal.CHANGED)
        if (unknownState(device)) return refused(RoutineRefusal.UNKNOWN_STATE)
        val command = SwitchCommandPlan.plan(device.switchTypeVal, device.statusBoolean, false, null, null, -1, null)
        return RoutinePlan.Step(PlannedStep.Send(command.jsonUrl, command.jsonAction, command.jsonValue))
    }

    private fun selectorLevel(value: Double?, device: DevicesInfo, mapper: DeviceUiMapper): RoutinePlan {
        val level = value?.takeIf { it.isFinite() } ?: return refused(RoutineRefusal.BAD_VALUE)
        val model = mapper.fromDevice(device)
        if (model.family != DeviceFamily.SELECTOR) return refused(RoutineRefusal.CHANGED)
        val option = model.controls.filterIsInstance<DeviceControl.Selector>().flatMap { it.options }
            .firstOrNull { it.level.toDouble() == level } ?: return refused(RoutineRefusal.NO_SUCH_LEVEL)
        return RoutinePlan.Step(
            PlannedStep.Send(DomoticzValues.Json.Url.Set.SWITCHES, DomoticzValues.Device.Dimmer.Action.DIM_LEVEL, option.level)
        )
    }

    /** Exactly what the trigger itself would send for this device, see [TriggerCommandPlan]. */
    private fun follow(
        action: RoutineAction, kind: TriggerKind, event: TriggerEvent, device: DevicesInfo, sceneOrGroup: Boolean,
    ): RoutinePlan {
        // a stored value has no meaning here; ignoring it could switch a selector on or off instead of setting a level
        if (action.value != null) return refused(RoutineRefusal.BAD_VALUE)
        // a scene or group trigger that fires flips on its state as well, but a scene is only ever switched on
        val toggles = event == TriggerEvent.FIRE && device.type != DomoticzValues.Scene.Type.SCENE
        if (toggles && unknownState(device)) return refused(RoutineRefusal.UNKNOWN_STATE)
        val facts = TriggerDevice(
            device.switchTypeVal, device.statusBoolean, device.status, null, if (sceneOrGroup) device.type else null,
        )
        val command = TriggerCommandPlan.plan(kind, event, facts, sceneOrGroup, null)
            ?: return RoutinePlan.Step(PlannedStep.NoOp)
        return RoutinePlan.Step(PlannedStep.Send(command.jsonUrl, command.jsonAction, command.jsonValue))
    }
}
