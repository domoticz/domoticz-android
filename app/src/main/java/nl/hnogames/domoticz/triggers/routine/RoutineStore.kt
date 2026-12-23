package nl.hnogames.domoticz.triggers.routine

import android.content.Context
import androidx.preference.PreferenceManager
import com.google.gson.JsonObject
import nl.hnogames.domoticz.triggers.TriggerKind

/** The slice of SharedPreferences the store needs; lets tests run without Android. */
interface RoutinePrefs {
    fun getString(key: String): String?

    /** Writes all [values] in one edit and commits it. False when the commit failed. */
    fun commit(values: Map<String, String>): Boolean
}

/** What came of saving or deleting a routine. */
enum class RoutineWrite {
    OK,

    /** The routine is not valid, or the claim cannot be released; nothing was written. */
    INVALID,

    /**
     * The stored routine with this id is damaged or of a newer version and cannot be replaced; delete it first. Also
     * when the whole list cannot be read: only [RoutineStore.discardUnreadable] may rewrite it.
     */
    BLOCKED,

    /** The stored routines or claims are of a newer version; nothing was written. */
    NEWER_VERSION,

    COMMIT_FAILED,
}

/** The routines and claims as read at one moment, to answer many questions without reading again. */
class RoutineSnapshot internal constructor(val list: RoutineList, private val claims: StoredClaims) {
    fun isClaimed(kind: TriggerKind, sourceId: String): ClaimState = RoutineClaims.state(list, claims, kind, sourceId)

    /** The claims that no routine names, left by an import. [RoutineStore.release] frees one. */
    fun keptClaims(): List<RoutineSource> = RoutineClaims.kept(claims, list)

    /** True when sources that nothing names are [ClaimState.UNKNOWN]. */
    fun cannotTell(): Boolean = RoutineClaims.cannotTell(list, claims)

    /** True when the stored routines or claims are of a newer version, so nothing can be written. */
    fun isNewer(): Boolean = claims == StoredClaims.Newer ||
        (list as? RoutineList.Ok)?.newer == true || (list as? RoutineList.Unreadable)?.newer == true
}

/** A deleted routine with what [RoutineStore.restore] needs: where it was and both stored values before and after. */
class RoutineRemoved internal constructor(
    internal val entry: RoutineEntry,
    internal val index: Int,
    internal val routinesBefore: String,
    internal val claimsBefore: String?,
    internal val routinesAfter: String?,
    internal val claimsAfter: String?,
)

/**
 * The routines and their claims under their two keys. A change to the routines writes both in one commit;
 * [resolveUnknown] and [release] write only the claims. Reads never write. A value that cannot
 * be read is copied to "<key>_unparsed_backup" before it is overwritten; TriggerStore.isBackupKey keeps those out of
 * the settings export and import.
 */
class RoutineStore(private val prefs: RoutinePrefs) {

    fun list(): RoutineList = RoutineJson.read(prefs.getString(KEY))

    fun snapshot(): RoutineSnapshot = RoutineSnapshot(list(), RoutineClaims.read(prefs.getString(CLAIMS_KEY)))

    fun isClaimed(kind: TriggerKind, sourceId: String): ClaimState = snapshot().isClaimed(kind, sourceId)

    /** See [RoutineSnapshot.keptClaims]. */
    fun keptClaims(): List<RoutineSource> = snapshot().keptClaims()

    /** See [RoutineSnapshot.cannotTell]. */
    fun cannotTell(): Boolean = snapshot().cannotTell()

    /** See [RoutineSnapshot.isNewer]. */
    fun isNewer(): Boolean = snapshot().isNewer()

    /** The source ids of [kind] that a stored routine names or a claim holds. */
    fun usedSources(kind: TriggerKind): Set<String> {
        val named = (list() as? RoutineList.Ok)?.entries.orEmpty().flatMap { it.sources }
        val claimed = (RoutineClaims.read(prefs.getString(CLAIMS_KEY)) as? StoredClaims.Ok)?.claims?.keys.orEmpty()
        return (named + claimed).filter { it.kind == kind.name }.map { it.source }.toSet()
    }

    /** True when a source of [entry] would still not be free after [delete]: the old action would stay suppressed. */
    fun heldAfterDelete(entry: RoutineEntry): Boolean {
        val list = list()
        val claims = RoutineClaims.read(prefs.getString(CLAIMS_KEY))
        val ok = list as? RoutineList.Ok ?: return true
        val rest = ok.entries.toMutableList().also { remove(it, entry) }
        val after = RoutineClaims.read(RoutineClaims.next(claims, rest, true, RoutineClaims.cannotTell(list, claims)))
        val left = RoutineList.Ok(rest, ok.newer, ok.extra)
        return entry.sources.any { source ->
            val kind = TriggerKind.values().firstOrNull { it.name == source.kind } ?: return@any false
            RoutineClaims.state(left, after, kind, source.source) != ClaimState.FREE
        }
    }

    /**
     * Only after the user confirms: drops stored routines that cannot be read. They are kept in the backup key, and
     * every claim stays, as one [release] can free.
     */
    fun discardUnreadable(): RoutineWrite =
        if (list() is RoutineList.Unreadable) change(discarding = true) { RoutineWrite.OK } else RoutineWrite.INVALID

    /**
     * Only after the user confirms that the old actions may run again: clears the marker that makes unnamed sources
     * [ClaimState.UNKNOWN]. Sources that are named or claimed stay claimed. Nothing calls this automatically.
     */
    fun resolveUnknown(): RoutineWrite {
        val list = list()
        val rawClaims = prefs.getString(CLAIMS_KEY)
        val claims = RoutineClaims.read(rawClaims)
        if (isNewer(list, claims)) return RoutineWrite.NEWER_VERSION
        if (!RoutineClaims.cannotTell(list, claims)) return RoutineWrite.OK
        val values = LinkedHashMap<String, String>()
        if (claims == StoredClaims.Unreadable) backUp(values, CLAIMS_KEY, rawClaims, prefs.getString(backupKey(CLAIMS_KEY)))
        val old = if (claims is StoredClaims.Ok) claims.copy(incomplete = false) else claims
        val entries = (list as? RoutineList.Ok)?.entries.orEmpty()
        values[CLAIMS_KEY] = RoutineClaims.next(old, entries, list is RoutineList.Ok)
        return commit(values)
    }

    /** Only after the user confirms: frees one of [keptClaims]. */
    fun release(kind: TriggerKind, sourceId: String): RoutineWrite {
        val list = list()
        val claims = RoutineClaims.read(prefs.getString(CLAIMS_KEY))
        if (isNewer(list, claims)) return RoutineWrite.NEWER_VERSION
        val source = RoutineSource(kind.name, sourceId)
        if (claims !is StoredClaims.Ok || source !in RoutineClaims.kept(claims, list)) return RoutineWrite.INVALID
        return commit(mapOf(CLAIMS_KEY to RoutineClaims.without(claims, source)))
    }

    /** Adds [routine], or replaces the one with its id. */
    fun save(routine: Routine): RoutineWrite {
        val entry = RoutineJson.readEntry(RoutineJson.toJson(routine))
        if (entry !is RoutineEntry.Ready) return RoutineWrite.INVALID
        return change { entries ->
            val at = entries.indexOfFirst { idOf(it) == routine.id }
            when {
                at < 0 -> entries.add(entry)
                entries[at] is RoutineEntry.Blocked -> return@change RoutineWrite.BLOCKED
                else -> entries[at] = entry
            }
            RoutineWrite.OK
        }
    }

    /** Removes [entry]: a ready one by its id, a blocked one by its stored text. */
    fun delete(entry: RoutineEntry): RoutineWrite = change { entries ->
        remove(entries, entry)
        RoutineWrite.OK
    }

    /** [delete], with what [restore] needs; null when nothing was deleted. */
    fun deleteForUndo(entry: RoutineEntry): Pair<RoutineWrite, RoutineRemoved?> {
        val before = prefs.getString(KEY)
        val claimsBefore = prefs.getString(CLAIMS_KEY)
        val index = (RoutineJson.read(before) as? RoutineList.Ok)?.entries.orEmpty().indexOfFirst { same(it, entry) }
        if (before == null || index < 0) return RoutineWrite.INVALID to null
        val result = delete(entry)
        if (result != RoutineWrite.OK) return result to null
        return result to RoutineRemoved(entry, index, before, claimsBefore, prefs.getString(KEY), prefs.getString(CLAIMS_KEY))
    }

    /**
     * Brings a deleted routine back. When nothing changed since, both stored values are exactly as before; otherwise
     * the routine is put back at its place among what is stored now. Doing it twice changes nothing.
     */
    fun restore(removed: RoutineRemoved): RoutineWrite {
        val claims = removed.claimsBefore
        if (claims != null && prefs.getString(KEY) == removed.routinesAfter && prefs.getString(CLAIMS_KEY) == removed.claimsAfter) {
            return commit(mapOf(KEY to removed.routinesBefore, CLAIMS_KEY to claims))
        }
        return change { entries ->
            if (entries.none { same(it, removed.entry) }) entries.add(removed.index.coerceIn(0, entries.size), removed.entry)
            RoutineWrite.OK
        }
    }

    private fun same(a: RoutineEntry, b: RoutineEntry) =
        if (a is RoutineEntry.Ready && b is RoutineEntry.Ready) a.routine.id == b.routine.id else a == b

    private fun remove(entries: MutableList<RoutineEntry>, entry: RoutineEntry) {
        when (entry) {
            is RoutineEntry.Ready -> entries.removeAll { it is RoutineEntry.Ready && it.routine.id == entry.routine.id }
            is RoutineEntry.Blocked -> entries.remove(entry)
        }
    }

    private fun idOf(entry: RoutineEntry) = when (entry) {
        is RoutineEntry.Ready -> entry.routine.id
        is RoutineEntry.Blocked -> entry.id
    }

    private fun change(discarding: Boolean = false, edit: (MutableList<RoutineEntry>) -> RoutineWrite): RoutineWrite {
        val raw = prefs.getString(KEY)
        val list = RoutineJson.read(raw)
        val rawClaims = prefs.getString(CLAIMS_KEY)
        val claims = RoutineClaims.read(rawClaims)
        if (isNewer(list, claims)) return RoutineWrite.NEWER_VERSION
        if (list is RoutineList.Unreadable && !discarding) return RoutineWrite.BLOCKED
        val ok = list as? RoutineList.Ok
        val entries = ok?.entries.orEmpty().toMutableList()
        val result = edit(entries)
        if (result != RoutineWrite.OK) return result

        val unreadable = list is RoutineList.Unreadable
        val values = LinkedHashMap<String, String>()
        if (unreadable) backUp(values, KEY, raw, prefs.getString(backupKey(KEY)))
        if (claims == StoredClaims.Unreadable) backUp(values, CLAIMS_KEY, rawClaims, prefs.getString(backupKey(CLAIMS_KEY)))
        values[KEY] = RoutineJson.write(entries, ok?.extra ?: JsonObject())
        // judged on what was stored: rewriting must not turn "cannot tell" into "free"
        values[CLAIMS_KEY] = RoutineClaims.next(claims, entries, ok != null, RoutineClaims.cannotTell(list, claims))
        return commit(values)
    }

    private fun commit(values: Map<String, String>) =
        if (prefs.commit(values)) RoutineWrite.OK else RoutineWrite.COMMIT_FAILED

    companion object {
        const val KEY = "routines"
        const val CLAIMS_KEY = "routine_claims"

        fun backupKey(key: String) = key + "_unparsed_backup"

        @JvmStatic
        fun isRoutineKey(key: String?): Boolean = key == KEY || key == CLAIMS_KEY

        private fun backUp(values: MutableMap<String, String>, key: String, old: String?, backup: String?) {
            if (old != null && old != "null" && old.isNotBlank() && old != backup) values[backupKey(key)] = old
        }

        private fun isNewer(list: RoutineList, claims: StoredClaims) = claims == StoredClaims.Newer || isNewer(list)

        private fun isNewer(list: RoutineList) =
            (list as? RoutineList.Ok)?.newer == true || (list as? RoutineList.Unreadable)?.newer == true

        /** A trigger list of another type than text is not imported, so the current list stays. */
        @JvmStatic
        fun isWrongTypeTriggerList(key: String?, value: Any?): Boolean =
            value !is String && TriggerKind.values().any { it.prefKey == key }

        /**
         * What a settings import writes for the two routine keys. An export without routines leaves the current ones
         * and their claims in place; claims or the incomplete marker in it are still added. The current routines are also kept when the imported ones cannot be read or either
         * side is of a newer version; the claims are then only added to. Claims of a kind whose trigger list is not
         * imported are never dropped. Current claims of a newer version are not touched, nor are the routines then.
         * Unreadable current values are backed up before they are replaced.
         */
        @JvmStatic
        fun importValues(imported: Map<String, *>, current: String?, currentClaims: String?): Map<String, String> {
            val routines = imported[KEY] as? String
            val theirs = RoutineClaims.read(imported[CLAIMS_KEY] as? String)
            val saysNothing = theirs == StoredClaims.Missing ||
                (theirs is StoredClaims.Ok && theirs.claims.isEmpty() && !theirs.incomplete)
            if (routines == null && saysNothing) return emptyMap()
            val stored = RoutineClaims.read(currentClaims)
            if (stored == StoredClaims.Newer) return emptyMap()
            val now = RoutineJson.read(current)
            val incoming = RoutineJson.read(routines)
            val replaces = incoming is RoutineList.Ok && !incoming.newer && !isNewer(now)
            val replacedKinds =
                if (replaces) TriggerKind.values().filter { imported[it.prefKey] is String }.map { it.name }.toSet()
                else emptySet()

            val values = LinkedHashMap<String, String>()
            if (stored == StoredClaims.Unreadable) backUp(values, CLAIMS_KEY, currentClaims, null)
            if (replaces && routines != null) {
                if (now is RoutineList.Unreadable) backUp(values, KEY, current, null)
                values[KEY] = routines
            }
            values[CLAIMS_KEY] = RoutineClaims.merge(now, stored, incoming, theirs, replaces, replacedKinds)
            return values
        }

        /** The store on the default preferences. */
        @JvmStatic
        fun of(context: Context): RoutineStore {
            val prefs = PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
            return RoutineStore(object : RoutinePrefs {
                override fun getString(key: String): String? = prefs.getString(key, null)
                override fun commit(values: Map<String, String>): Boolean {
                    val editor = prefs.edit()
                    for ((key, value) in values) editor.putString(key, value)
                    return editor.commit()
                }
            })
        }
    }
}
