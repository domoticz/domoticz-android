package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.ui.device.DeviceFamily

/** How a stored catalog relates to the server that is active now. */
enum class VoiceFreshness { FRESH, STALE, WRONG_SERVER, NONE }

/** Pure: the stored form of a [VoiceCatalog] (what Gson reads and writes) and its freshness. Tolerant of whatever was stored. */
object VoiceCatalogDisk {
    const val VERSION = 2
    const val FRESH_MS = 600_000L
    const val MAX_ITEMS = 2000
    const val MAX_NAME = 200

    data class Item(val kind: String?, val idx: Int, val name: String?, val family: String?, val refused: String?)

    data class Disk(val v: Int, val serverId: String?, val serverName: String?, val loadedAt: Long, val items: List<Item?>?)

    @JvmStatic
    fun key(serverId: String): String = "VoiceCatalog:$serverId"

    @JvmStatic
    fun toDisk(catalog: VoiceCatalog): Disk = Disk(
        VERSION, catalog.serverId, catalog.serverName, catalog.loadedAt,
        catalog.candidates.map { Item(it.key.kind.name, it.key.idx, it.name, it.family.name, it.refused?.name) },
    )

    /** Null when [d] is null, of another version or of another server. An item with no name, a name over [MAX_NAME] characters or an unknown value is dropped; at most [MAX_ITEMS] are read. */
    @JvmStatic
    fun fromDisk(d: Disk?, expectedServerId: String): VoiceCatalog? {
        if (d == null || d.v != VERSION || d.serverId != expectedServerId) return null
        val candidates = ArrayList<VoiceCandidate>()
        for (i in d.items.orEmpty()) {
            if (candidates.size >= MAX_ITEMS) break
            if (i == null) continue
            val name = i.name ?: continue
            if (name.length > MAX_NAME) continue
            val kind = enumOrNull<VoiceTargetKind>(i.kind) ?: continue
            val family = enumOrNull<DeviceFamily>(i.family) ?: continue
            val refused = if (i.refused == null) null else (enumOrNull<VoiceRefusal>(i.refused) ?: continue)
            candidates.add(VoiceCandidate(VoiceKey(kind, i.idx), name, family, refused, null))
        }
        return VoiceCatalog(d.serverId, candidates, d.loadedAt, d.serverName)
    }

    @JvmStatic
    fun freshness(c: VoiceCatalog?, activeId: String, now: Long): VoiceFreshness = when {
        c == null -> VoiceFreshness.NONE
        c.serverId != activeId -> VoiceFreshness.WRONG_SERVER
        now - c.loadedAt in 0 until FRESH_MS -> VoiceFreshness.FRESH
        else -> VoiceFreshness.STALE
    }

    private inline fun <reified E : Enum<E>> enumOrNull(name: String?): E? =
        if (name == null) null else enumValues<E>().firstOrNull { it.name == name }
}
