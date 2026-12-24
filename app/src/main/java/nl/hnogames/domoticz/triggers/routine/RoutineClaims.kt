package nl.hnogames.domoticz.triggers.routine

import com.google.gson.JsonObject
import nl.hnogames.domoticz.triggers.TriggerKind

/** A trigger source. [kind] is a [TriggerKind] name, or one this version does not know. */
data class RoutineSource(val kind: String, val source: String) {
    override fun toString() = "RoutineSource($kind)"
}

/** Whether a routine had taken a source over from its old trigger action, as the conversion finds it. */
enum class ClaimState {
    CLAIMED,
    FREE,

    /** The stored data cannot tell, so the old action must not be taken to have run. */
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

/** Reads the claims that older versions stored. Only the conversion and the import of old data use them. */
object RoutineClaims {
    private const val VERSION = 1
    private const val INCOMPLETE = "incomplete"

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
}
