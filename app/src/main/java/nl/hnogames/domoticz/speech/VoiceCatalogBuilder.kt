package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.SceneInfo
import nl.hnogames.domoticzapi.DomoticzValues

/** Pure: the speakable things of one server from what its API returned. */
object VoiceCatalogBuilder {
    const val MAX_CANDIDATES = 2000

    /**
     * A refused thing (lock, security panel, protected) is kept, so that it is refused when named and not passed over; any
     * other device is kept when it can be switched on or off. Scene and group rows of the device list are left to [scenes].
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
        fun add(c: VoiceCandidate) {
            if (out.size < MAX_CANDIDATES && c.key !in out) out[c.key] = c
        }
        for (d in devices) {
            val type = d.type
            if (type == DomoticzValues.Scene.Type.SCENE || type == DomoticzValues.Scene.Type.GROUP) continue
            val name = d.name
            if (name.isNullOrBlank() || name.startsWith("$")) continue
            val refused = VoicePolicy.refusal(d.switchTypeVal, d.switchType, type, d.subType, d.isProtected)
            val fam = family(d)
            if (refused == null && !VoicePolicy.controllable(VoiceIntent.ON, fam) && !VoicePolicy.controllable(VoiceIntent.OFF, fam)) continue
            add(VoiceCandidate(VoiceKey(VoiceTargetKind.DEVICE, d.idx), name, fam, refused, null))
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
                )
            )
        }
        return VoiceCatalog(serverId, out.values.toList(), now, serverName)
    }
}
