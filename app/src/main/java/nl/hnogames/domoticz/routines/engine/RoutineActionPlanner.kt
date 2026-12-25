package nl.hnogames.domoticz.routines.engine

import nl.hnogames.domoticz.speech.SpeechAction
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
import nl.hnogames.domoticz.speech.VoiceUnit
import nl.hnogames.domoticz.speech.VoiceValue
import nl.hnogames.domoticz.speech.VoiceValueProblem
import nl.hnogames.domoticz.routines.StarterCommandPlan
import nl.hnogames.domoticz.routines.SwitchDevice
import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.SwitchExecutor.PlannedStep
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.RunOutcome
import nl.hnogames.domoticz.routines.run.MemberResult
import nl.hnogames.domoticz.ui.device.AndroidLabelSource
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceUiMapper
import nl.hnogames.domoticz.ui.device.color.ColorJsonSupport
import nl.hnogames.domoticz.ui.device.color.ColorLightMode
import nl.hnogames.domoticz.ui.device.color.ColorSendPlan
import nl.hnogames.domoticz.ui.device.LabelSource
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.DomoticzValues
import java.math.BigDecimal
import java.util.Locale

/** Why an action sends nothing. */
enum class RoutineRefusal {
    /** The scene or group has a lock, security device or protected device in it. */
    MEMBER_GUARDED,

    /** The members of the scene or group could not be read. */
    MEMBERS_UNREADABLE,

    /** The device or scene is no longer there. */
    MISSING,

    /** It was renamed, is now a scene instead of a device (or the other way), or cannot take this command anymore. */
    CHANGED,
    LOCK,
    PROTECTED,

    /** A scene or group cannot take this command (a scene is only switched on), or a push button cannot be toggled. */
    UNSUPPORTED,
    UNKNOWN_STATE,

    /** The stored value is absent, not a number, or given where none belongs. */
    BAD_VALUE,
    LEVEL_RANGE,
    LEVEL_WHOLE,
    SETPOINT_RANGE,
    SETPOINT_STEP,
    NOT_SETTABLE,

    /** The server asks for a two-factor code. */
    SIGN_IN,

    /** The selector no longer has this level. */
    NO_SUCH_LEVEL,

    /** The stored code is for another server, or its server is not known. */
    CODE_SERVER,
}

sealed class RoutinePlan {
    /** [step] is a send, or a no-op when there is nothing to do. */
    data class Step(val step: PlannedStep) : RoutinePlan()
    data class Refused(val reason: RoutineRefusal) : RoutinePlan()
}

/**
 * Pure decision of what one routine action sends, judged on the freshly fetched device. Locks, security panels and
 * protected devices, scenes and groups are refused unless the action is [RoutineAction.exact] or
 * [RoutineAction.allowGuarded]; a voice phrase never operates a lock or security panel. The passcode is not part of the
 * decision. See [checksMembers] for scenes and groups.
 */
object RoutineActionPlanner {
    /**
     * @param device the device, scene or group just fetched for [action], null when there is none
     * @param kind the kind and [event] of the starter that started the run; only [RoutineCommand.FOLLOW_TRIGGER] uses them
     * @param bounds the setpoint range of a device that reports none
     * @param labels the selector level names, for a [RoutineCommand.FOLLOW_TRIGGER] with a level
     * @param serverId the server [device] was fetched from, for what it is known to take of a colour
     * @param spoken the "on" or "off" said with a voice phrase; only [RoutineCommand.FOLLOW_TRIGGER] uses it
     */
    fun plan(
        action: RoutineAction,
        kind: StarterKind,
        event: StarterEvent,
        device: DevicesInfo?,
        mapper: DeviceUiMapper,
        bounds: VoiceSetpointBounds,
        locale: Locale,
        labels: LabelSource = AndroidLabelSource,
        serverId: String = "",
        spoken: SpeechAction = SpeechAction.TOGGLE,
    ): RoutinePlan {
        if (device == null || device.idx != action.idx) return refused(RoutineRefusal.MISSING)
        val type = device.type
        val sceneOrGroup = type == DomoticzValues.Scene.Type.SCENE || type == DomoticzValues.Scene.Type.GROUP
        // a device and a scene number their idx apart
        if (sceneOrGroup != action.isSceneOrGroup) return refused(RoutineRefusal.CHANGED)
        val exact = isExact(action)
        val allowed = (exact || action.allowGuarded) && !action.unconfirmed
        VoiceSendGuard.refusal(device)?.let {
            if (!allowed || (it == VoiceRefusal.LOCK && kind == StarterKind.SPEECH)) return refused(refusalOf(it))
        }
        if (!exact && !RoutineChecks.sameName(device.name, action.name, locale)) return refused(RoutineRefusal.CHANGED)

        val command = action.command
        if (command == RoutineCommand.COLOR) return colour(action, device, sceneOrGroup, mapper, serverId)
        if (command == RoutineCommand.FOLLOW_TRIGGER) return follow(action, kind, event, spoken, device, sceneOrGroup, labels)

        val group = type == DomoticzValues.Scene.Type.GROUP
        if (sceneOrGroup && !(command == RoutineCommand.ON || (group && command == RoutineCommand.OFF))) {
            return refused(RoutineRefusal.UNSUPPORTED)
        }
        val takesNothing = command == RoutineCommand.ON || command == RoutineCommand.OFF || command == RoutineCommand.TOGGLE
        if ((takesNothing && action.value != null) || (command != RoutineCommand.SELECTOR_LEVEL && action.levelName != null)) {
            return refused(RoutineRefusal.BAD_VALUE)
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
            // the guard above has decided about a lock or protected device
            of(VoiceSend.decide(device, key, action.name, voiceAction, facts, bounds, locale, guardAllowed = allowed))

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
            RoutineCommand.SELECTOR_LEVEL -> selectorLevel(action, device, mapper)
            RoutineCommand.COLOR, RoutineCommand.FOLLOW_TRIGGER -> refused(RoutineRefusal.UNSUPPORTED)
        }
    }

    /** An old trigger's own action; a changed command is no longer what the trigger did. */
    private fun isExact(action: RoutineAction) = action.exact && action.command == RoutineCommand.FOLLOW_TRIGGER

    /**
     * Whether the members of a scene or group are read and judged by [nl.hnogames.domoticz.routines.SceneMemberGuard]
     * before it is switched: always, except for an old trigger's own action that no voice phrase starts and that did not
     * come from an import without a confirmation.
     */
    fun checksMembers(action: RoutineAction, kind: StarterKind): Boolean =
        kind == StarterKind.SPEECH || !isExact(action) || action.unconfirmed

    /**
     * What the runner makes of the outcome of a planned send. [reason] is what the server said, if anything. A timeout or
     * a failed lookup is [MemberResult.NoAnswer]: it may have run.
     */
    fun memberResult(outcome: RunOutcome, reason: String? = null): MemberResult = when (outcome) {
        RunOutcome.SENT -> MemberResult.Sent
        RunOutcome.NOTHING_TO_SEND -> MemberResult.AlreadyInState
        RunOutcome.WRONG_CODE, RunOutcome.REJECTED, RunOutcome.REFUSED -> MemberResult.Refused(reason)
        RunOutcome.SIGN_IN_NEEDED -> MemberResult.Refused(RoutineRefusal.SIGN_IN.name)
        RunOutcome.FAILED -> MemberResult.NoAnswer
        RunOutcome.SERVER_MISSING -> MemberResult.MissingServer
    }

    private fun colour(
        action: RoutineAction, device: DevicesInfo, sceneOrGroup: Boolean, mapper: DeviceUiMapper, serverId: String,
    ): RoutinePlan {
        if (sceneOrGroup) return refused(RoutineRefusal.UNSUPPORTED)
        if (action.levelName != null) return refused(RoutineRefusal.BAD_VALUE)
        if (mapper.fromDevice(device).family != DeviceFamily.COLOR_LIGHT) return refused(RoutineRefusal.CHANGED)
        val colour = RoutineColor.decode(action.color) ?: return refused(RoutineRefusal.BAD_VALUE)
        val brightness = RoutineColor.brightness(action.value) ?: return refused(RoutineRefusal.BAD_VALUE)
        if (!RoutineColor.supports(ColorLightMode.of(device.subType), colour)) return refused(RoutineRefusal.CHANGED)
        val plan = ColorSendPlan.of(colour, brightness, ColorJsonSupport.capable(device.jsonObject, serverId, action.idx))
        // a white temperature does not carry the brightness, so the level follows it
        val level = if (plan is ColorSendPlan.Kelvin) ColorSendPlan.rawLevel(brightness, device.maxDimLevel) else null
        return RoutinePlan.Step(PlannedStep.Colour(plan, level))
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

    /** The stored name wins over the number: the levels may have been reordered on the server. */
    private fun selectorLevel(action: RoutineAction, device: DevicesInfo, mapper: DeviceUiMapper): RoutinePlan {
        // a number alone would set another level after a reorder
        val name = action.levelName
        if (action.value?.isFinite() != true || name == null) return refused(RoutineRefusal.BAD_VALUE)
        val model = mapper.fromDevice(device)
        if (model.family != DeviceFamily.SELECTOR) return refused(RoutineRefusal.CHANGED)
        val option = model.controls.filterIsInstance<DeviceControl.Selector>().flatMap { it.options }
            .firstOrNull { it.label == name }
            ?: return refused(RoutineRefusal.NO_SUCH_LEVEL)
        return RoutinePlan.Step(
            PlannedStep.Send(DomoticzValues.Json.Url.Set.SWITCHES, DomoticzValues.Device.Dimmer.Action.DIM_LEVEL, option.level)
        )
    }

    /**
     * Exactly what the starter itself would send for this device, see [StarterCommandPlan]; a voice phrase sends what
     * [SwitchCommandPlan] makes of the [spoken] word, as a saved phrase with its own action does. So neither an unknown state nor
     * the family ([VoicePolicy.controllable]) refuses here: a plain starter plan sends on or off to any device that is not a
     * lock or protected, sensors and inverted blinds included.
     */
    private fun follow(
        action: RoutineAction, kind: StarterKind, event: StarterEvent, spoken: SpeechAction, device: DevicesInfo,
        sceneOrGroup: Boolean, labels: LabelSource,
    ): RoutinePlan {
        // a stored value has no meaning here; ignoring it could switch a selector on or off instead of setting a level
        if (action.value != null) return refused(RoutineRefusal.BAD_VALUE)
        val levelName = action.levelName
        // a scene or group has no levels
        val exact = isExact(action)
        if (!exact && levelName != null && sceneOrGroup) return refused(RoutineRefusal.BAD_VALUE)
        val levelNames = if (exact || levelName != null) labels.levelNames(device) else null
        // the starter's own plan would send a level past the last one for a name that is gone; an exact action keeps that
        if (!exact && levelName != null && levelNames?.contains(levelName) != true) return refused(RoutineRefusal.NO_SUCH_LEVEL)
        val sceneType = if (sceneOrGroup) device.type else null
        val command = if (kind == StarterKind.SPEECH && event == StarterEvent.FIRE) {
            SwitchCommandPlan.plan(
                device.switchTypeVal, device.statusBoolean, sceneOrGroup, sceneType, levelNames, spoken.jsonAction, levelName,
            )
        } else {
            val facts = SwitchDevice(device.switchTypeVal, device.statusBoolean, device.status, levelNames, sceneType)
            StarterCommandPlan.plan(kind, event, facts, sceneOrGroup, levelName)
                ?: return RoutinePlan.Step(PlannedStep.NoOp)
        }
        return RoutinePlan.Step(PlannedStep.Send(command.jsonUrl, command.jsonAction, command.jsonValue))
    }
}
