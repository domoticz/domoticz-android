package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.ui.device.DeviceFamily

/** What a spoken name can point at. */
enum class VoiceTargetKind { DEVICE, SCENE, GROUP, ROOM }

/** A target of the server's catalog: its kind and its idx on that server. */
data class VoiceKey(val kind: VoiceTargetKind, val idx: Int)

/** A room (plan) of the server. */
data class VoiceRoom(val idx: Int, val name: String)

/**
 * One thing that may be spoken. [refused] is set when voice never operates it; [roomName] is the room it sits in, if any.
 * [light] is set for a device the card shows as a light; [rooms] holds the idx of every room a device sits in.
 */
data class VoiceCandidate(
    val key: VoiceKey,
    val name: String,
    val family: DeviceFamily,
    val refused: VoiceRefusal?,
    val roomName: String?,
    val light: Boolean = false,
    val rooms: List<Int> = emptyList(),
    val quantities: List<VoiceQuantity> = emptyList(),
)

/** The speakable things of one server ([serverId] null: the active server), read at [loadedAt] (epoch ms). */
data class VoiceCatalog(
    val serverId: String?,
    val candidates: List<VoiceCandidate>,
    val loadedAt: Long,
    val serverName: String? = null,
    val rooms: List<VoiceRoom> = emptyList(),
    /** Devices that are only asked about: commands never look here. */
    val sensors: List<VoiceCandidate> = emptyList(),
)
