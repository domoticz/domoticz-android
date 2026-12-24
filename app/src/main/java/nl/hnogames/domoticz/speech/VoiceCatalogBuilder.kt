package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.PlanInfo
import nl.hnogames.domoticzapi.Containers.SceneInfo
import nl.hnogames.domoticzapi.DomoticzValues

/** What the card model says of a device: its family, and whether it is shown as a light. */
data class VoiceCatalogFacts(
    val family: DeviceFamily, val light: Boolean, val quantities: List<VoiceQuantity> = emptyList(),
)

/** Pure: the speakable things of one server from what its API returned. */
object VoiceCatalogBuilder {
    const val MAX_CANDIDATES = 2000

    /** Room kept free for scenes and groups: devices stop this many short of [MAX_CANDIDATES] when there are that many. */
    const val SCENE_RESERVE = 200

    const val MAX_ROOMS = 200

    /** The speakable rooms of the server's plans: a hidden ("$") or unnamed plan is left out; at most [MAX_ROOMS]. */
    @JvmStatic
    fun rooms(plans: List<PlanInfo>): List<VoiceRoom> {
        val out = LinkedHashMap<Int, VoiceRoom>()
        for (p in plans) {
            val name = p.name
            if (out.size >= MAX_ROOMS || p.idx <= 0 || name.isNullOrBlank() || name.startsWith("$")) continue
            if (p.idx !in out) out[p.idx] = VoiceRoom(p.idx, name)
        }
        return out.values.toList()
    }

    /**
     * The rooms of a new catalog of [serverId]: those of the [fetched] plans, or, when they could not be read (null), the
     * ones the [previous] catalog of the same server had.
     */
    @JvmStatic
    fun rooms(fetched: List<PlanInfo>?, previous: VoiceCatalog?, serverId: String): List<VoiceRoom> =
        if (fetched != null) rooms(fetched) else previous?.takeIf { it.serverId == serverId }?.rooms.orEmpty()

    /**
     * A lock or security panel is kept, so that it is refused when named and not passed over; any other device (a protected
     * one too, which is refused) is kept when it can be switched on or off or given a value (a thermostat). The others, an
     * evohome zone among them, are [VoiceCatalog.sensors]: they are only asked about. Scene and group rows of the device
     * list are left to [scenes].
     * A device keeps the rooms it sits in that are among [rooms]; a scene or group has none.
     */
    @JvmStatic
    fun build(
        serverId: String,
        serverName: String?,
        devices: List<DevicesInfo>,
        scenes: List<SceneInfo>?,
        rooms: List<VoiceRoom>,
        facts: (DevicesInfo) -> VoiceCatalogFacts,
        now: Long,
    ): VoiceCatalog {
        val out = LinkedHashMap<VoiceKey, VoiceCandidate>()
        fun add(c: VoiceCandidate, limit: Int) {
            if (out.size < limit && c.key !in out) out[c.key] = c
        }
        val speakableScenes = scenes.orEmpty().count { !it.name.isNullOrBlank() && !it.name.startsWith("$") }
        val deviceLimit = MAX_CANDIDATES - minOf(speakableScenes, SCENE_RESERVE)
        val roomIds = rooms.map { it.idx }.toSet()
        val sensors = LinkedHashMap<VoiceKey, VoiceCandidate>()
        for (d in devices) {
            val type = d.type
            if (type == DomoticzValues.Scene.Type.SCENE || type == DomoticzValues.Scene.Type.GROUP) continue
            val name = d.name
            if (name.isNullOrBlank() || name.startsWith("$")) continue
            val refused = VoicePolicy.refusal(d.switchTypeVal, d.switchType, type, d.subType, d.isProtected)
            val fact = facts(d)
            val fam = fact.family
            val controllable = !VoicePolicy.evohomeZone(type, d.hardwareName) &&
                VoiceIntent.values().any { VoicePolicy.controllable(it, fam) }
            val key = VoiceKey(VoiceTargetKind.DEVICE, d.idx)
            val member = d.planIds.filter { it in roomIds }
            val candidate = VoiceCandidate(key, name, fam, refused, null, fact.light, member, fact.quantities)
            if (refused == VoiceRefusal.LOCK || controllable) add(candidate, deviceLimit)
            else if (sensors.size < MAX_CANDIDATES) sensors[key] = candidate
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
        return VoiceCatalog(serverId, out.values.toList(), now, serverName, rooms, sensors.values.toList())
    }
}
