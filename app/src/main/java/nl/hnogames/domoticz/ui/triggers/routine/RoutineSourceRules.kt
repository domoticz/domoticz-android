package nl.hnogames.domoticz.ui.triggers.routine

import nl.hnogames.domoticz.speech.VoiceRefusal
import nl.hnogames.domoticz.speech.VoiceSendGuard
import nl.hnogames.domoticz.triggers.SceneBlock
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.ClaimState
import nl.hnogames.domoticz.ui.triggers.TriggerDraft
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.DomoticzValues

/** Whether a stored trigger can be added to a routine. */
object RoutineSourceRules {
    enum class Refusal {
        NO_ID,
        PASSWORD,
        LOCK,
        PROTECTED,

        /** The linked scene or group holds a lock, a security or a protected device. */
        MEMBER_GUARDED,
        MEMBERS_UNREADABLE,

        /** Another entry has the same source; the routine would take over both. */
        SHARED,

        /** An old entry without a server, while there are several: a routine is bound to one. */
        FOLLOWS_ACTIVE,

        /** Another routine holds the source. */
        USED,
        CLAIMS_UNREADABLE,

        /** The linked device cannot be read, so it may be a lock. */
        CANNOT_CHECK,
    }

    /**
     * @param sameSource how many entries of [kind] have the source of [trigger], itself included
     * @param owned true when the routine being edited already has the source
     * @param device the device linked to [trigger] as just read, null when there is none or it could not be read
     * @param members what SceneMemberGuard said when that device is a scene or group
     * @param followsActive true when [trigger] has no server of its own and there are several
     *   (refused only with a linked device: without one there is no action that follows the active server)
     * @param shared true when another routine may start on the same source, so a held one is not refused
     */
    fun refusal(
        kind: TriggerKind, trigger: TriggerDraft, sameSource: Int, claim: ClaimState, owned: Boolean, device: DevicesInfo?,
        members: SceneBlock?, followsActive: Boolean = false, shared: Boolean = false,
    ): Refusal? {
        if (owned) return null
        return when {
            trigger.runId.isNullOrEmpty() -> Refusal.NO_ID
            claim == ClaimState.CLAIMED && !shared -> Refusal.USED
            claim == ClaimState.UNKNOWN -> Refusal.CLAIMS_UNREADABLE
            trigger.password.isNotEmpty() -> Refusal.PASSWORD
            sameSource > 1 -> Refusal.SHARED
            !trigger.hasDevice -> null
            followsActive -> Refusal.FOLLOWS_ACTIVE
            device == null || device.idx != trigger.deviceIdx -> Refusal.CANNOT_CHECK
            else -> target(device, members, trigger.isSceneOrGroup)
        }
    }

    /** Whether the device of a trigger can be the target of a routine. */
    private fun target(device: DevicesInfo, members: SceneBlock?, linkedAsScene: Boolean): Refusal? {
        when (VoiceSendGuard.refusal(device)) {
            VoiceRefusal.LOCK -> return Refusal.LOCK
            VoiceRefusal.PROTECTED -> return Refusal.PROTECTED
            null -> Unit
        }
        val scene = device.type == DomoticzValues.Scene.Type.SCENE || device.type == DomoticzValues.Scene.Type.GROUP
        if (scene && members == SceneBlock.GUARDED) return Refusal.MEMBER_GUARDED
        if (scene && members == SceneBlock.UNREADABLE) return Refusal.MEMBERS_UNREADABLE
        // not what the trigger is linked to, so what it switches is not known
        return if (scene != linkedAsScene) Refusal.CANNOT_CHECK else null
    }
}
