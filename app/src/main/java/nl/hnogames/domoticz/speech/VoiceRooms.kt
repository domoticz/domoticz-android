package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.DomoticzValues
import java.util.Locale

/** What of a room is switched: [LIGHTS] only the lights, [ALL] the plugs and other switches too. */
enum class VoiceRoomScope { ALL, LIGHTS }

/** What switching a room on or off comes to. */
sealed class VoiceRoomPlan {
    /** [skipped] counts the members that are left alone: protected devices, locks and security panels. */
    data class Ready(val room: VoiceRoom, val scope: VoiceRoomScope, val steps: List<VoiceStep>, val skipped: Int) : VoiceRoomPlan()

    /** There is something in the room, but all of it is refused. */
    data class Refused(val name: String, val reason: VoiceRefusal) : VoiceRoomPlan()

    /** Nothing in the room to switch; [noLights] when there are other switches, only no lights. */
    data class Empty(val name: String, val noLights: Boolean = false) : VoiceRoomPlan()

    /** More than [VoiceRooms.MAX_STEPS] members: nothing is switched. */
    data class TooMany(val name: String, val count: Int) : VoiceRoomPlan()

    /** A value was heard for a room; a room is only switched on or off. */
    data class NoValue(val name: String) : VoiceRoomPlan()
}

/**
 * Pure: who is a member of a room and what is switched. Only switches and dimmers (and colour lights), only on and off;
 * never scenes, groups, blinds, locks, security panels, thermostats, selectors, push buttons or sensors.
 */
object VoiceRooms {
    const val MAX_STEPS = 30

    /** A plug counts as a light when the card shows it as one ([light]), as with the default bulb icon. */
    @JvmStatic
    fun eligible(kind: VoiceTargetKind, family: DeviceFamily, light: Boolean, scope: VoiceRoomScope): Boolean =
        kind == VoiceTargetKind.DEVICE && when (family) {
            DeviceFamily.DIMMER, DeviceFamily.COLOR_LIGHT -> true
            DeviceFamily.TOGGLE -> light || scope == VoiceRoomScope.ALL
            else -> false
        }

    /** A member already in the wanted state is sent too, as a single command does: a reported state can be wrong. */
    @JvmStatic
    fun plan(catalog: VoiceCatalog, room: VoiceRoom, scope: VoiceRoomScope, on: Boolean): VoiceRoomPlan {
        val steps = ArrayList<VoiceStep>()
        var locked = 0
        var protected = 0
        var other = false
        val action = if (on) VoiceAction.On else VoiceAction.Off
        for (c in catalog.candidates) {
            if (c.key.kind != VoiceTargetKind.DEVICE || room.idx !in c.rooms) continue
            when {
                // a lock has a family of its own, so it is counted whatever the scope
                c.refused == VoiceRefusal.LOCK -> locked++
                !eligible(c.key.kind, c.family, c.light, scope) ->
                    if (c.refused == null && eligible(c.key.kind, c.family, c.light, VoiceRoomScope.ALL)) other = true
                c.refused != null -> protected++
                else -> steps.add(VoiceStep(c.key, c.name, action))
            }
        }
        return when {
            steps.size > MAX_STEPS -> VoiceRoomPlan.TooMany(room.name, steps.size)
            steps.isNotEmpty() -> VoiceRoomPlan.Ready(room, scope, steps, locked + protected)
            protected > 0 -> VoiceRoomPlan.Refused(room.name, VoiceRefusal.PROTECTED)
            locked > 0 -> VoiceRoomPlan.Refused(room.name, VoiceRefusal.LOCK)
            else -> VoiceRoomPlan.Empty(room.name, other)
        }
    }

    /**
     * The last check of one member, on the [device] as fetched: refusal first, then that it is still the device (not the
     * scene or group with the same idx), still of a kind a room switches and still in the room; then as a single command.
     */
    @JvmStatic
    fun decideMember(
        device: DevicesInfo, step: VoiceStep, roomIdx: Int, scope: VoiceRoomScope, facts: VoiceDeviceFacts, light: Boolean, locale: Locale,
    ): VoiceSendDecision {
        VoiceSendGuard.refusal(device)?.let { return VoiceSendDecision.Refused(it) }
        val intent = when (step.action) {
            VoiceAction.On -> VoiceIntent.ON
            VoiceAction.Off -> VoiceIntent.OFF
            is VoiceAction.Value -> return VoiceSendDecision.Changed
        }
        val type = device.type
        if (step.key.kind != VoiceTargetKind.DEVICE || device.idx != step.key.idx ||
            type == DomoticzValues.Scene.Type.SCENE || type == DomoticzValues.Scene.Type.GROUP ||
            !eligible(step.key.kind, facts.family, light, scope) || roomIdx !in device.planIds
        ) return VoiceSendDecision.Changed
        return VoiceSend.decide(device, step.key, step.name, intent, facts.family, locale)
    }
}
