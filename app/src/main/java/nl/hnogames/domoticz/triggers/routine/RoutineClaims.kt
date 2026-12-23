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

    /**
     * The stored data cannot tell. Callers must treat this as: do not fire. This also holds for a new trigger that was
     * never converted, until the user resolves the state (RoutineStore.resolveUnknown).
     */
    UNKNOWN,
}

/** The stored value of the claims key. */
sealed class StoredClaims {
    object Missing : StoredClaims()
    object Unreadable : StoredClaims()

    /** Written by a newer version: it cannot be read and is not to be overwritten. */
    object Newer : StoredClaims()

    /** [incomplete]: sources may be claimed that are not in [claims]. */
    data class Ok(
        val claims: Map<RoutineSource, JsonObject>,
        val extra: JsonObject,
        val incomplete: Boolean = false,
    ) : StoredClaims() {
        override fun toString() = "Ok(${claims.size})"
    }
}

/** Pure decisions about claims. */
object RoutineClaims {
    private const val VERSION = 1
    private const val INCOMPLETE = "incomplete"

    /** On a claim that stays although no routine names it, until RoutineStore.release or an import of its kind. */
    private const val KEPT = "kept"

    fun read(raw: String?): StoredClaims {
        if (raw == null) return StoredClaims.Missing
        val root = RoutineJson.parseObject(raw) ?: return StoredClaims.Unreadable
        val version = RoutineJson.intOrNull(root.get("version")) ?: return StoredClaims.Unreadable
        if (version > VERSION) return StoredClaims.Newer
        if (version != VERSION) return StoredClaims.Unreadable
        val array = root.get("claims")?.takeIf { it.isJsonArray }?.asJsonArray ?: return StoredClaims.Unreadable
        val claims = LinkedHashMap<RoutineSource, JsonObject>()
        for (element in array) {
            val obj = element.takeIf { it.isJsonObject }?.asJsonObject ?: return StoredClaims.Unreadable
            val kind = RoutineJson.stringOrNull(obj.get("kind")) ?: return StoredClaims.Unreadable
            val source = RoutineJson.stringOrNull(obj.get("source")) ?: return StoredClaims.Unreadable
            claims[RoutineSource(kind, source)] = obj
        }
        return StoredClaims.Ok(
            claims, RoutineJson.without(root, setOf("version", "claims", INCOMPLETE)), isSet(root, INCOMPLETE)
        )
    }

    /** A flag that is there counts unless it is plainly false. */
    private fun isSet(o: JsonObject, key: String): Boolean {
        val value = o.get(key) ?: return false
        return !(value.isJsonPrimitive && value.asJsonPrimitive.isBoolean && !value.asBoolean)
    }

    /**
     * True when a source that nothing names may be claimed all the same. Kept claims cannot be rebuilt from the
     * routines, so claims that cannot be read, or are gone while routines are stored, always count.
     */
    fun cannotTell(routines: RoutineList, claims: StoredClaims): Boolean = when (claims) {
        is StoredClaims.Ok -> claims.incomplete
        StoredClaims.Newer -> true
        StoredClaims.Missing -> routines != RoutineList.Missing
        StoredClaims.Unreadable -> true
    }

    /** An imported file without claims is complete when its routines name all their sources. */
    private fun cannotTellImported(routines: RoutineList, claims: StoredClaims) =
        if (claims == StoredClaims.Missing) routines != RoutineList.Missing && !allReadable(routines)
        else cannotTell(routines, claims)

    private fun allReadable(routines: RoutineList) =
        routines is RoutineList.Ok && !routines.newer && routines.entries.all { it.sourcesComplete }

    private fun sourcesOf(routines: RoutineList) =
        (routines as? RoutineList.Ok)?.entries.orEmpty().flatMap { it.sources }

    /** A source that a stored routine names is claimed, whatever state the routine or the claims are in. */
    fun state(routines: RoutineList, claims: StoredClaims, kind: TriggerKind, sourceId: String): ClaimState {
        val source = RoutineSource(kind.name, sourceId)
        return when {
            source in sourcesOf(routines) -> ClaimState.CLAIMED
            claims is StoredClaims.Ok && source in claims.claims -> ClaimState.CLAIMED
            cannotTell(routines, claims) -> ClaimState.UNKNOWN
            else -> ClaimState.FREE
        }
    }

    /**
     * The claims to store next to [entries]. Every source they name is claimed. A claim nobody names is released only
     * when it is not a kept one and all entries are known to name all their sources. [allKnown] false: the stored
     * routines are missing or could not be read, so every unnamed claim becomes a kept one. [incomplete], or the marker
     * of [old], records that unnamed sources stay unknown.
     */
    fun next(old: StoredClaims, entries: List<RoutineEntry>, allKnown: Boolean, incomplete: Boolean = false): String {
        val before = old as? StoredClaims.Ok
        val named = entries.flatMap { it.sources }.toSet()
        val releasable = allKnown && entries.all { it.sourcesComplete }
        val keep = before?.claims.orEmpty().filter { !releasable || isSet(it.value, KEPT) }.keys
        val claims = LinkedHashMap<RoutineSource, JsonObject>()
        for (source in keep + named) {
            val claim = before?.claims?.get(source)?.deepCopy() ?: claim(source)
            if (source in named) claim.remove(KEPT)
            else if (!allKnown) claim.addProperty(KEPT, true)
            claims[source] = claim
        }
        return write(claims, before?.extra, incomplete || before?.incomplete == true)
    }

    /**
     * The claims to store after a settings import. [current] and [stored] are what is on the device, [incoming] and
     * [imported] what the file holds. [replaces] is false when the current routines stay. Current claims are dropped
     * only for the kinds in [replacedKinds], whose trigger lists the import replaces.
     */
    fun merge(
        current: RoutineList,
        stored: StoredClaims,
        incoming: RoutineList,
        imported: StoredClaims,
        replaces: Boolean,
        replacedKinds: Set<String>,
    ): String {
        val mine = (stored as? StoredClaims.Ok)?.claims.orEmpty()
        val theirs = (imported as? StoredClaims.Ok)?.claims.orEmpty()
        val after = if (replaces) incoming else current
        val fromCurrent = (mine.keys + sourcesOf(current)).filter { it.kind !in replacedKinds }.toSet()

        val claims = LinkedHashMap<RoutineSource, JsonObject>()
        for (source in fromCurrent) claims[source] = mine[source]?.deepCopy() ?: claim(source)
        for (source in theirs.keys + sourcesOf(incoming))
            claims[source] = theirs[source]?.deepCopy() ?: claims[source] ?: claim(source)

        val named = sourcesOf(after).toSet()
        val complete = allReadable(after)
        for ((source, claim) in claims) {
            if (source in named) claim.remove(KEPT)
            else if (!replaces || complete || source in fromCurrent) claim.addProperty(KEPT, true)
        }

        val extra = (imported as? StoredClaims.Ok)?.extra ?: (stored as? StoredClaims.Ok)?.extra
        return write(claims, extra, cannotTell(current, stored) || cannotTellImported(incoming, imported))
    }

    /** The claims that stay although no routine names them. */
    fun kept(claims: StoredClaims, routines: RoutineList): List<RoutineSource> {
        val named = sourcesOf(routines).toSet()
        return (claims as? StoredClaims.Ok)?.claims.orEmpty()
            .filter { isSet(it.value, KEPT) && it.key !in named }.keys.toList()
    }

    /** [claims] without [source]. */
    fun without(claims: StoredClaims.Ok, source: RoutineSource): String =
        write(claims.claims - source, claims.extra, claims.incomplete)

    private fun claim(source: RoutineSource) = JsonObject().apply {
        addProperty("kind", source.kind)
        addProperty("source", source.source)
    }

    private fun write(claims: Map<RoutineSource, JsonObject>, extra: JsonObject?, incomplete: Boolean): String {
        val array = JsonArray()
        claims.values.forEach { array.add(it) }
        val root = extra?.deepCopy() ?: JsonObject()
        root.addProperty("version", VERSION)
        root.add("claims", array)
        if (incomplete) root.addProperty(INCOMPLETE, true)
        return root.toString()
    }
}
