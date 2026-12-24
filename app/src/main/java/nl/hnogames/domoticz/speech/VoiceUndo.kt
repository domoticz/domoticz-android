package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.triggers.TriggerExecutor.PlannedStep
import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.detail.LevelSliderMath
import nl.hnogames.domoticz.ui.device.detail.SetpointMath
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.DomoticzValues
import java.math.BigDecimal
import java.util.Locale
import kotlin.math.abs

/** The state of a device that a voice command changes, as far as undo can put it back. */
sealed class VoiceState {
    /** A switch or a group: on or off (the state as the card shows it, so a blind keeps its polarity). */
    data class Switch(val on: Boolean) : VoiceState()

    /** A dimmer, light or percent blind: [raw] on the device's own scale, or [UNKNOWN] when it is not known (the level a plain on gives). */
    data class Level(val on: Boolean, val raw: Int) : VoiceState() {
        companion object {
            const val UNKNOWN = -1
        }
    }

    data class Setpoint(val value: BigDecimal) : VoiceState()
}

/** What it takes to put a device back after a voice command: the state [before] it, and the state [after] the command. */
data class VoiceUndo(val key: VoiceKey, val name: String, val family: DeviceFamily, val before: VoiceState, val after: VoiceState)

/** Pure: what an undo of a built-in voice command needs, from the device info the send fetched anyway. */
object VoiceUndoPlan {
    /** How long the undo is offered, at least. */
    const val WINDOW_MS = 10_000L
    private const val MAX_WINDOW_MS = 30_000L
    private const val SETPOINT_TOLERANCE = 0.001

    /** The window to offer an undo for, given the time the system recommends for controls (more for a user who needs more time). */
    @JvmStatic
    fun window(recommendedMs: Long): Long = recommendedMs.coerceIn(WINDOW_MS, MAX_WINDOW_MS)

    /**
     * How long the sheet stays after a command was sent. [undoLeft] is what is left of the undo window, null without one;
     * [offering] is while the offer to save a phrase, or what became of it, is shown: that is never closed with the undo.
     */
    @JvmStatic
    fun closeIn(undoLeft: Long?, undoWasOffered: Boolean, offering: Boolean, plain: Long): Long = when {
        // time to take up the offer, or to read what became of it
        offering -> maxOf(undoLeft ?: 0L, WINDOW_MS)
        undoLeft != null -> maxOf(undoLeft, 0L)
        undoWasOffered -> 0L
        else -> plain
    }

    /**
     * The undo of [action] on [device] (as it is before the command), or null when there is nothing to put back: a scene, a push
     * button, a blind that is not a percent one, a selector, a mixed group, a thing that is already as it will be.
     */
    @JvmStatic
    fun capture(device: DevicesInfo, key: VoiceKey, name: String, action: VoiceAction, facts: VoiceDeviceFacts): VoiceUndo? {
        val family = facts.family
        val pair: Pair<VoiceState, VoiceState> = when (family) {
            DeviceFamily.TOGGLE -> {
                val on = switchOn(action) ?: return null
                VoiceState.Switch(device.statusBoolean) to VoiceState.Switch(on)
            }
            DeviceFamily.GROUP -> {
                if (device.status.equals("Mixed", ignoreCase = true)) return null
                val on = switchOn(action) ?: return null
                VoiceState.Switch(device.statusBoolean) to VoiceState.Switch(on)
            }
            DeviceFamily.DIMMER, DeviceFamily.COLOR_LIGHT, DeviceFamily.BLINDS_PERCENT -> {
                val before = levelOf(device).let { if (family == DeviceFamily.BLINDS_PERCENT) it.copy(on = true) else it }
                val after = when (action) {
                    VoiceAction.On -> if (family == DeviceFamily.BLINDS_PERCENT) return null else VoiceState.Level(true, VoiceState.Level.UNKNOWN)
                    VoiceAction.Off -> if (family == DeviceFamily.BLINDS_PERCENT) return null else VoiceState.Level(false, VoiceState.Level.UNKNOWN)
                    is VoiceAction.Value -> {
                        if (VoiceValues.level(action.value.number) != null) return null
                        val raw = VoiceValues.levelRaw(action.value.number.toInt(), device.maxDimLevel)
                        // a percent blind counts as on whatever it reports (Open, Closed, Set Level): only its level is compared
                        VoiceState.Level(family == DeviceFamily.BLINDS_PERCENT || raw > 0, raw)
                    }
                }
                before to after
            }
            DeviceFamily.THERMOSTAT -> {
                if (action !is VoiceAction.Value || facts.evohomeZone || facts.setpoint == null || device.setPoint.isNaN()) return null
                VoiceState.Setpoint(BigDecimal.valueOf(device.setPoint)) to VoiceState.Setpoint(action.value.number)
            }
            else -> return null
        }
        if (same(pair.first, pair.second)) return null
        return VoiceUndo(key, name, family, pair.first, pair.second)
    }

    private fun switchOn(action: VoiceAction): Boolean? = when (action) {
        VoiceAction.On -> true
        VoiceAction.Off -> false
        is VoiceAction.Value -> null
    }

    private fun levelOf(device: DevicesInfo): VoiceState.Level =
        VoiceState.Level(device.statusBoolean, device.level.coerceIn(0, LevelSliderMath.sliderMax(device.maxDimLevel)))

    /** The state [device] is in now, in the shape of [like]; null when it has none of that shape. */
    @JvmStatic
    fun current(device: DevicesInfo, like: VoiceState): VoiceState? = when (like) {
        is VoiceState.Switch -> VoiceState.Switch(device.statusBoolean)
        is VoiceState.Level -> levelOf(device)
        is VoiceState.Setpoint -> if (device.setPoint.isNaN() || device.setPoint.isInfinite()) null else VoiceState.Setpoint(BigDecimal.valueOf(device.setPoint))
    }

    /** Two states of one shape are the same; a level that is off, or not known, is compared by on and off alone. */
    @JvmStatic
    fun same(a: VoiceState, b: VoiceState): Boolean = when {
        a is VoiceState.Switch && b is VoiceState.Switch -> a.on == b.on
        a is VoiceState.Level && b is VoiceState.Level ->
            a.on == b.on && (!a.on || a.raw == VoiceState.Level.UNKNOWN || b.raw == VoiceState.Level.UNKNOWN || a.raw == b.raw)
        a is VoiceState.Setpoint && b is VoiceState.Setpoint -> abs(a.value.toDouble() - b.value.toDouble()) < SETPOINT_TOLERANCE
        else -> false
    }

    /**
     * Whether and how to put [device] back. Order: refusal (lock, protected), a changed name, a changed family, then the state:
     * only a device that is as the command left it (or as it was) is touched, anything else is [VoiceSendDecision.Changed].
     */
    @JvmStatic
    fun decide(device: DevicesInfo, undo: VoiceUndo, facts: VoiceDeviceFacts, locale: Locale): VoiceSendDecision {
        VoiceSendGuard.refusal(device)?.let { return VoiceSendDecision.Refused(it) }
        if (VoiceText.fold(device.name, locale) != VoiceText.fold(undo.name, locale)) return VoiceSendDecision.Changed
        if (facts.family != undo.family) return VoiceSendDecision.Changed
        val now = (current(device, undo.after) ?: return VoiceSendDecision.Changed)
            .let { if (undo.family == DeviceFamily.BLINDS_PERCENT && it is VoiceState.Level) it.copy(on = true) else it }
        if (!same(now, undo.after) && !same(now, undo.before)) return VoiceSendDecision.Changed
        return VoiceSendDecision.Send(restore(device, undo) ?: return VoiceSendDecision.Changed)
    }

    private fun restore(device: DevicesInfo, undo: VoiceUndo): PlannedStep.Send? {
        val before = undo.before
        return when (before) {
            is VoiceState.Switch -> {
                val sceneOrGroup = undo.key.kind == VoiceTargetKind.SCENE || undo.key.kind == VoiceTargetKind.GROUP
                val command = SwitchCommandPlan.plan(
                    device.switchTypeVal, device.statusBoolean, sceneOrGroup,
                    if (sceneOrGroup) device.type else null, device.levelNames, if (before.on) 1 else 0, null,
                )
                PlannedStep.Send(command.jsonUrl, command.jsonAction, command.jsonValue)
            }
            is VoiceState.Level -> {
                val url = DomoticzValues.Json.Url.Set.SWITCHES
                // a blind is put back by its level only; a light that was off is switched off
                if (undo.family != DeviceFamily.BLINDS_PERCENT && !before.on) PlannedStep.Send(url, DomoticzValues.Device.Switch.Action.OFF, 0)
                else if (before.raw < 0) null
                else PlannedStep.Send(url, DomoticzValues.Device.Dimmer.Action.DIM_LEVEL, before.raw)
            }
            is VoiceState.Setpoint -> {
                if (device.setPoint.isNaN()) return null
                val v = before.value.toDouble()
                PlannedStep.Send(DomoticzValues.Json.Url.Set.TEMP, SetpointMath.action(device.setPoint, v), 0, v)
            }
        }
    }
}
