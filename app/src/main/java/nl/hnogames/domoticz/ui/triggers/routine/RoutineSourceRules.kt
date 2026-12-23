package nl.hnogames.domoticz.ui.triggers.routine

import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.ClaimState
import nl.hnogames.domoticz.ui.triggers.TriggerDraft
import nl.hnogames.domoticz.ui.triggers.VoiceTargets
import nl.hnogames.domoticzapi.Containers.DevicesInfo

/** Whether a stored trigger can be added to a routine. */
object RoutineSourceRules {
    enum class Refusal {
        SPEECH,
        NO_ID,
        PASSWORD,
        LOCK,

        /** Another entry has the same source; the routine would take over both. */
        SHARED,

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
     */
    fun refusal(
        kind: TriggerKind, trigger: TriggerDraft, sameSource: Int, claim: ClaimState, owned: Boolean, device: DevicesInfo?,
    ): Refusal? {
        if (owned) return null
        return when {
            kind == TriggerKind.SPEECH -> Refusal.SPEECH
            trigger.runId.isNullOrEmpty() -> Refusal.NO_ID
            claim == ClaimState.CLAIMED -> Refusal.USED
            claim == ClaimState.UNKNOWN -> Refusal.CLAIMS_UNREADABLE
            trigger.password.isNotEmpty() -> Refusal.PASSWORD
            sameSource > 1 -> Refusal.SHARED
            !trigger.hasDevice -> null
            device == null || device.idx != trigger.deviceIdx -> Refusal.CANNOT_CHECK
            !VoiceTargets.allowed(device.switchTypeVal, device.switchType, device.type, device.subType) -> Refusal.LOCK
            else -> null
        }
    }
}
