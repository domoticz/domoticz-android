package nl.hnogames.domoticz.triggers.routine

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import nl.hnogames.domoticz.triggers.TriggerKind

/** A trigger source. [kind] is a [TriggerKind] name, or one this version does not know. */
data class RoutineSource(val kind: String, val source: String) {
    override fun toString() = "RoutineSource($kind)"
}

/** Whether the old action of a source is suppressed because a routine took the source over. */
enum class ClaimState {
    CLAIMED,
    FREE,

    /** The stored data cannot tell. Callers must treat this as: do not fire. */
    UNKNOWN,
}

/** The stored value of the claims key. */
sealed class StoredClaims {
    object Missing : StoredClaims()
    object Unreadable : StoredClaims()
    data class Ok(val claims: Map<RoutineSource, JsonObject>, val extra: JsonObject) : StoredClaims() {
        override fun toString() = "Ok(${claims.size})"
    }
}

/** Pure decisions about claims. */
object RoutineClaims {
    private const val VERSION = 1

    fun read(raw: String?): StoredClaims {
        if (raw == null) return StoredClaims.Missing
        val root = RoutineJson.parseObject(raw) ?: return StoredClaims.Unreadable
        if (RoutineJson.intOrNull(root.get("version")) != VERSION) return StoredClaims.Unreadable
        val array = root.get("claims")?.takeIf { it.isJsonArray }?.asJsonArray ?: return StoredClaims.Unreadable
        val claims = LinkedHashMap<RoutineSource, JsonObject>()
        for (element in array) {
            val obj = element.takeIf { it.isJsonObject }?.asJsonObject ?: return StoredClaims.Unreadable
            val kind = RoutineJson.stringOrNull(obj.get("kind")) ?: return StoredClaims.Unreadable
            val source = RoutineJson.stringOrNull(obj.get("source")) ?: return StoredClaims.Unreadable
            claims[RoutineSource(kind, source)] = obj
        }
        return StoredClaims.Ok(claims, RoutineJson.without(root, setOf("version", "claims")))
    }

    /** A source that a stored routine names is claimed, whatever state the routine or the claims are in. */
    fun state(routines: RoutineList, claims: StoredClaims, kind: TriggerKind, sourceId: String): ClaimState {
        val source = RoutineSource(kind.name, sourceId)
        val entries = (routines as? RoutineList.Ok)?.entries.orEmpty()
        if (entries.any { source in it.sources }) return ClaimState.CLAIMED
        if (claims is StoredClaims.Ok) return if (source in claims.claims) ClaimState.CLAIMED else ClaimState.FREE
        if (claims == StoredClaims.Missing && routines == RoutineList.Missing) return ClaimState.FREE
        val readable = routines is RoutineList.Ok && (entries.isEmpty() || entries.any { it.sources.isNotEmpty() })
        return if (readable) ClaimState.FREE else ClaimState.UNKNOWN
    }

    /**
     * The claims to store next to [entries]. Every source they name is claimed. A claim nobody names is released only
     * when all entries are known to name all their sources ([allKnown] false: something stored could not be read).
     */
    fun next(old: StoredClaims, entries: List<RoutineEntry>, allKnown: Boolean): String {
        val before = old as? StoredClaims.Ok
        val named = entries.flatMap { it.sources }
        val keep = if (allKnown && entries.all { it.sourcesComplete }) emptyList() else before?.claims?.keys.orEmpty().toList()
        val array = JsonArray()
        for (source in (keep + named).distinct()) array.add(
            before?.claims?.get(source) ?: JsonObject().apply {
                addProperty("kind", source.kind)
                addProperty("source", source.source)
            }
        )
        val root = before?.extra?.deepCopy() ?: JsonObject()
        root.addProperty("version", VERSION)
        root.add("claims", array)
        return root.toString()
    }
}
