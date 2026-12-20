package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.SceneInfo
import nl.hnogames.domoticzapi.DomoticzValues

/** Pure: the speakable things of one server from what its API returned. */
object VoiceCatalogBuilder {
    const val MAX_CANDIDATES = 2000

    /** Room kept free for scenes and groups: devices stop this many short of [MAX_CANDIDATES] when there are that many. */
    const val SCENE_RESERVE = 200

    /**
     * A lock or security panel is kept, so that it is refused when named and not passed over; any other device (a protected
     * one too, which is refused) is kept when it can be switched on or off or given a value (a thermostat); an evohome zone is left out. Scene and group rows of the device list are left to [scenes].
     */
    @JvmStatic
    fun build(
        serverId: String,
        serverName: String?,
        devices: List<DevicesInfo>,
        scenes: List<SceneInfo>?,
        family: (DevicesInfo) -> DeviceFamily,
        now: Long,
    ): VoiceCatalog {
        val out = LinkedHashMap<VoiceKey, VoiceCandidate>()
        fun add(c: VoiceCandidate, limit: Int) {
            if (out.size < limit && c.key !in out) out[c.key] = c
        }
        val speakableScenes = scenes.orEmpty().count { !it.name.isNullOrBlank() && !it.name.startsWith("$") }
        val deviceLimit = MAX_CANDIDATES - minOf(speakableScenes, SCENE_RESERVE)
        for (d in devices) {
            val type = d.type
            if (type == DomoticzValues.Scene.Type.SCENE || type == DomoticzValues.Scene.Type.GROUP) continue
            val name = d.name
            if (name.isNullOrBlank() || name.startsWith("$")) continue
            if (VoicePolicy.evohomeZone(type, d.hardwareName)) continue
            val refused = VoicePolicy.refusal(d.switchTypeVal, d.switchType, type, d.subType, d.isProtected)
            val fam = family(d)
            val controllable = VoiceIntent.values().any { VoicePolicy.controllable(it, fam) }
            if (refused != VoiceRefusal.LOCK && !controllable) continue
            add(VoiceCandidate(VoiceKey(VoiceTargetKind.DEVICE, d.idx), name, fam, refused, null), deviceLimit)
        }
        for (s in scenes.orEmpty()) {
            val name = s.name
            if (name.isNullOrBlank() || name.startsWith("$")) continue
            val group = s.type == DomoticzValues.Scene.Type.GROUP
            add(
                VoiceCandidate(
                    VoiceKey(if (group) VoiceTargetKind.GROUP else VoiceTargetKind.SCENE, s.idx), name,
                    if (group) DeviceFamily.GROUP else DeviceFamily.SCENE,
                    if (s.isProtected) VoiceRefusal.PROTECTED else null, null,
                ),
                MAX_CANDIDATES,
            )
        }
        return VoiceCatalog(serverId, out.values.toList(), now, serverName)
    }
}
