package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.speech.VoiceRefusal
import nl.hnogames.domoticz.speech.VoiceSendGuard
import nl.hnogames.domoticz.triggers.SceneBlock
import nl.hnogames.domoticz.triggers.TriggerCommandPlan
import nl.hnogames.domoticz.triggers.TriggerDevice
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.ClaimState
import nl.hnogames.domoticz.triggers.routine.Routine
import nl.hnogames.domoticz.triggers.routine.RoutineAction
import nl.hnogames.domoticz.triggers.routine.RoutineCommand
import nl.hnogames.domoticz.triggers.routine.RoutineTrigger
import nl.hnogames.domoticz.ui.device.AndroidLabelSource
import nl.hnogames.domoticz.ui.device.LabelSource
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.DomoticzValues

/** Pure: whether a stored trigger can become a routine, and the routine that does exactly what the trigger does. */
object RoutineConversion {
    enum class Refusal {
        /** The stored routines cannot be read; the repair banner of the hub comes first. */
        LIST_UNREADABLE,
        SPEECH,
        NO_DEVICE,
        NO_ID,
        PASSWORD,
        /** A routine or a claim already holds the source. */
        USED,
        UNKNOWN_CLAIM,
        /** Another entry has the same source; the routine would take over both. */
        SHARED,
        SERVER_MISSING,
        /** An old entry without a server, while there are several: a routine is bound to one. */
        FOLLOWS_ACTIVE,
        DEVICE_UNREADABLE,
        /** The device or the trigger is not what it was when the conversion started. */
        CHANGED,
        LOCK,
        PROTECTED,
        MEMBER_GUARDED,
        MEMBERS_UNREADABLE,
        LEVEL_GONE,
        /** A level left over from another device that changes what the trigger sends. */
        OLD_VALUE,
    }

    sealed class Result {
        data class Done(val routine: Routine) : Result()
        data class Refused(val reason: Refusal) : Result()
    }

    fun events(kind: TriggerKind): List<TriggerEvent> = when (kind) {
        TriggerKind.NFC, TriggerKind.QR, TriggerKind.SPEECH -> listOf(TriggerEvent.FIRE)
        TriggerKind.WIFI, TriggerKind.BLUETOOTH -> listOf(TriggerEvent.CONNECT, TriggerEvent.DISCONNECT)
        TriggerKind.BEACON, TriggerKind.GEOFENCE -> listOf(TriggerEvent.ENTER, TriggerEvent.EXIT)
    }

    /**
     * What can be refused without asking the server. [sameSource] is how many entries of [kind] have the source of
     * [row], [row] included.
     */
    fun precheck(
        kind: TriggerKind, row: TriggerRow, sameSource: Int, claim: ClaimState, serverCount: Int, listUnreadable: Boolean = false,
    ): Refusal? {
        val d = row.draft
        return when {
            listUnreadable -> Refusal.LIST_UNREADABLE
            kind == TriggerKind.SPEECH -> Refusal.SPEECH
            claim == ClaimState.CLAIMED -> Refusal.USED
            claim == ClaimState.UNKNOWN -> Refusal.UNKNOWN_CLAIM
            d.runId.isNullOrEmpty() -> Refusal.NO_ID
            !d.hasDevice -> Refusal.NO_DEVICE
            d.password.isNotEmpty() -> Refusal.PASSWORD
            sameSource > 1 -> Refusal.SHARED
            row.serverMissing -> Refusal.SERVER_MISSING
            row.serverState == TriggerServerState.UnscopedFollowsActive && serverCount > 1 -> Refusal.FOLLOWS_ACTIVE
            else -> null
        }
    }

    /**
     * The routine for [draft], with [device] as just read from the server it is bound to. [members] is what
     * SceneMemberGuard said about a scene or group, null for a device. Call after [precheck] said nothing.
     */
    fun convert(
        kind: TriggerKind, draft: TriggerDraft, serverId: String?, serverName: String?,
        device: DevicesInfo, members: SceneBlock?, routineName: String, labels: LabelSource = AndroidLabelSource,
    ): Result {
        val source = draft.runId
        if (source.isNullOrEmpty()) return Result.Refused(Refusal.NO_ID)
        val scene = device.type == DomoticzValues.Scene.Type.SCENE || device.type == DomoticzValues.Scene.Type.GROUP
        val name = device.name
        if (scene != draft.isSceneOrGroup || name.isNullOrBlank()) return Result.Refused(Refusal.CHANGED)
        when (VoiceSendGuard.refusal(device)) {
            VoiceRefusal.LOCK -> return Result.Refused(Refusal.LOCK)
            null -> Unit
            else -> return Result.Refused(Refusal.PROTECTED)
        }
        if (scene && members != null) {
            return Result.Refused(if (members == SceneBlock.GUARDED) Refusal.MEMBER_GUARDED else Refusal.MEMBERS_UNREADABLE)
        }
        var level = draft.value?.takeIf { it.isNotEmpty() }
        if (level != null) {
            val selector = !scene && device.switchTypeVal == DomoticzValues.Device.Type.Value.SELECTOR
            if (selector) {
                if (labels.levelNames(device)?.contains(level) != true) return Result.Refused(Refusal.LEVEL_GONE)
            } else {
                // dropped only when the trigger sends the same with and without it
                if (!scene && !valueIgnored(kind, device, labels.levelNames(device), level)) return Result.Refused(Refusal.OLD_VALUE)
                level = null
            }
        }
        val action = RoutineAction(draft.deviceIdx, name, scene, RoutineCommand.FOLLOW_TRIGGER, levelName = level)
        return Result.Done(
            Routine(
                routineName, serverId, serverName, events(kind).map { RoutineTrigger(kind, source, it) },
                emptyList(), listOf(action),
            )
        )
    }

    private fun valueIgnored(kind: TriggerKind, device: DevicesInfo, levels: List<String>?, value: String): Boolean =
        events(kind).all { event ->
            listOf(true, false).all { on ->
                // "" stands for any other status: the device's own one may happen to be the value
                listOf(value, device.status, "").all { status ->
                    val facts = TriggerDevice(device.switchTypeVal, on, status, levels, null)
                    TriggerCommandPlan.plan(kind, event, facts, false, value) ==
                        TriggerCommandPlan.plan(kind, event, facts, false, null)
                }
            }
        }
}
