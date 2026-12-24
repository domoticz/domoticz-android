package nl.hnogames.domoticz.routines

import nl.hnogames.domoticz.speech.VoiceSendGuard
import nl.hnogames.domoticzapi.Containers.DevicesInfo

/** Why a scene or group is not switched by voice or a routine. */
enum class SceneBlock {
    /** A member is a lock, a security device or a protected device. */
    GUARDED,

    /** The members could not be read. */
    UNREADABLE,
}

/**
 * Switching a scene or group operates its members, so voice and routines hold each member to the rules of a single
 * device ([VoiceSendGuard.refusal]). The old trigger actions ran the scene the user configured and do not ask.
 */
object SceneMemberGuard {
    /** [devices] is what the server gave for [memberIds]; null for either means it could not be read. */
    fun refusal(memberIds: List<Int>?, devices: List<DevicesInfo>?): SceneBlock? {
        if (memberIds.isNullOrEmpty() || devices == null) return SceneBlock.UNREADABLE
        if (devices.any { VoiceSendGuard.refusal(it) != null }) return SceneBlock.GUARDED
        val seen = devices.mapTo(HashSet()) { it.idx }
        return if (memberIds.all { it in seen }) null else SceneBlock.UNREADABLE
    }

    /** Reads the members, then [send]s or reports why not. Nothing happens once [isDone] (the deadline passed). */
    internal fun sendChecked(
        isDone: () -> Boolean,
        readMembers: ((List<Int>?) -> Unit) -> Unit,
        readDevices: (List<Int>, (List<DevicesInfo>?) -> Unit) -> Unit,
        send: () -> Unit,
        blocked: (SceneBlock) -> Unit,
    ) {
        fun decide(ids: List<Int>?, devices: List<DevicesInfo>?) {
            if (isDone()) return
            val block = refusal(ids, devices)
            if (block == null) send() else blocked(block)
        }
        readMembers { ids ->
            if (isDone()) return@readMembers
            if (ids.isNullOrEmpty()) decide(ids, null)
            else readDevices(ids.distinct()) { devices -> decide(ids, devices) }
        }
    }
}
