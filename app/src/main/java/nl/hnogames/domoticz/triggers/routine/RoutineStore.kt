package nl.hnogames.domoticz.triggers.routine

import android.content.Context
import androidx.preference.PreferenceManager
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.triggers.TriggerJson
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.ui.triggers.routine.RoutineStarters
import java.util.Locale
import java.util.UUID

/** The slice of SharedPreferences the store needs; lets tests run without Android. */
interface RoutinePrefs {
    fun getString(key: String): String?

    /** Writes all [values] and drops all [removals] in one edit and commits it. False when the commit failed. */
    fun commit(values: Map<String, String>, removals: Set<String> = emptySet()): Boolean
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

    /** Switching the routine on needs a confirmation that was not given; nothing was written. */
    UNCONFIRMED,

    /** A routine that is on already answers to one of its voice phrases; nothing was written. */
    PHRASE_TAKEN,

    /** A trigger that is not converted yet uses one of the starters: both would run. Nothing was written. */
    OLD_TRIGGER,

    COMMIT_FAILED,
}

/** What came of [RoutineStore.saveEdited]. A baseline is a stored routine as its JSON text, see [RoutineStore.baselineOf]. */
sealed class RoutineSave {
    /** [baseline] is what is stored now. */
    data class Saved(val baseline: String) : RoutineSave()

    /** The stored routine is not the one the edit started from; saving again with [current] as baseline overwrites it. */
    data class Changed(val current: String) : RoutineSave()

    /** The edited routine is not stored any more. */
    object Gone : RoutineSave()

    /** An added source is used by another routine, or it cannot be told whether it is. */
    object SourceUsed : RoutineSave()

    /** An old trigger that is not converted yet uses a starter of it; nothing was written. */
    object OldTrigger : RoutineSave()

    /** The stored list or this routine in it cannot be read; nothing was written. */
    object Unreadable : RoutineSave()

    /** Stored data is of a newer version; nothing was written. */
    object Newer : RoutineSave()

    object Invalid : RoutineSave()

    object CommitFailed : RoutineSave()
}

/** One routine of [RoutineStore.confirmAndEnableAll]. */
data class RoutineYes(
    val id: String,
    /** The [RoutineStore.baselineOf] the question was about. */
    val shown: String,
    /** The ids of the actions that the question showed as guarded. */
    val guarded: Set<String> = emptySet(),
) {
    // [shown] holds tag ids, network names and addresses
    override fun toString() = "RoutineYes(guarded=${guarded.size})"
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
    /** The passcodes of the deleted routine. */
    internal val codes: Map<String, RoutineCode>,
)

/**
 * The routines and their claims under their two keys, and the passcodes of actions under a third ([RoutineCodes]). A
 * change to the routines writes them in one commit;
 * [resolveUnknown] and [release] write only the claims. Reads never write. A value that cannot
 * be read is copied to "<key>_unparsed_backup" before it is overwritten; TriggerStore.isBackupKey keeps those out of
 * the settings export and import.
 *
 * [claimFree]: the old trigger actions are gone, so no claims are kept. The claims key is neither read nor written and
 * routines may share a tag, code, network, device, beacon or place.
 */
class RoutineStore(private val prefs: RoutinePrefs, private val claimFree: Boolean = false) {

    private fun claims(): StoredClaims =
        if (claimFree) RoutineClaims.read(NO_CLAIMS) else RoutineClaims.read(prefs.getString(CLAIMS_KEY))

    fun list(): RoutineList = RoutineJson.read(prefs.getString(KEY))

    fun snapshot(): RoutineSnapshot = RoutineSnapshot(list(), claims())

    /** The ids of the routines that have a code. */
    internal fun routinesWithCode(): Set<String> =
        RoutineCodes.read(prefs.getString(CODES_KEY)).orEmpty().filterValues { it.isNotEmpty() }.keys

    /** The routines that can be read, switched on or not. */
    internal fun ready(): List<Routine> = (list() as? RoutineList.Ok)?.entries.orEmpty()
        .filterIsInstance<RoutineEntry.Ready>().map { it.routine }

    /**
     * [WifiMemories.change] against what is stored, with the new memory written before it is returned, so before anything
     * is sent. Next to a routine that cannot be read nothing remembered is sent, then or later, as it may be that one's
     * to decide; a repair item says so.
     */
    internal fun changeWifi(ssid: String, activeId: String?, activeName: String?): WifiUpdate = synchronized(lock) {
        val list = list()
        if (list is RoutineList.Unreadable || list is RoutineList.Ok && list.newer) return@synchronized WifiUpdate.Unreadable
        val last = WifiMemories.read(prefs.getString(WifiMemories.KEY), prefs.getString(WifiMemories.CODES_KEY))
        val codes = RoutineCodes.read(prefs.getString(CODES_KEY)).orEmpty()
        var change = WifiMemories.change(ready(), codes, ssid, last, activeId, activeName)
        var repair = emptyMap<String, String>()
        // codes of a newer version are left as they are, and it cannot be told which action needs one of them
        val newerCodes = RoutineCodes.isNewer(prefs.getString(WifiMemories.CODES_KEY))
        if (newerCodes || (list as? RoutineList.Ok)?.entries?.any { it is RoutineEntry.Blocked } == true) {
            if (change.off.isNotEmpty()) {
                val skipped = MigrationRepair(TriggerKind.WIFI, -1, RepairProblem.LEAVING_NOT_SENT)
                repair = RoutineRepairs.add(prefs.getString(RoutineRepairs.KEY), listOf(skipped), RepairOrigin.RUN)
            }
            change = change.copy(off = emptyList())
        }
        if (change.stores || repair.isNotEmpty()) {
            val (values, removals) =
                if (change.stores) WifiMemories.write(change.next) else emptyMap<String, String>() to emptySet()
            val kept = if (newerCodes) setOf(WifiMemories.CODES_KEY) else emptySet()
            if (!prefs.commit(values - kept + repair, removals - kept)) return@synchronized WifiUpdate.NotStored
        }
        WifiUpdate.Changed(change)
    }

    fun isClaimed(kind: TriggerKind, sourceId: String): ClaimState = snapshot().isClaimed(kind, sourceId)

    /** See [RoutineSnapshot.keptClaims]. */
    fun keptClaims(): List<RoutineSource> = snapshot().keptClaims()

    /** See [RoutineSnapshot.cannotTell]. */
    fun cannotTell(): Boolean = snapshot().cannotTell()

    /** See [RoutineSnapshot.isNewer]. */
    fun isNewer(): Boolean = snapshot().isNewer()

    /** The passcode to send with [action] of [routine] to the server [serverId] / [serverName]. */
    internal fun code(
        routine: Routine, action: RoutineAction, serverId: String? = routine.serverId, serverName: String? = routine.serverName,
    ): CodeLookup {
        val id = action.id ?: return CodeLookup.None
        val stored = RoutineCodes.read(prefs.getString(CODES_KEY))?.get(routine.id)?.get(id) ?: return CodeLookup.None
        return stored.lookup(routine, action, serverId, serverName)
    }

    /**
     * Stores the passcode of [action], or removes it when [code] is null or empty. An action needs an id to have one. For a
     * routine of the active server, [activeId] and [activeName] name the server that is active while the code is entered:
     * the code is only ever sent to that one.
     */
    fun setCode(
        routine: Routine, action: RoutineAction, code: String?, activeId: String? = null, activeName: String? = null,
    ): RoutineWrite = synchronized(lock) {
        val id = action.id ?: return@synchronized RoutineWrite.INVALID
        if (!code.isNullOrEmpty() && routine.activeServer && activeId.isNullOrEmpty() && activeName.isNullOrEmpty()) {
            return@synchronized RoutineWrite.INVALID
        }
        val serverId = if (routine.activeServer) activeId else routine.serverId
        val serverName = if (routine.activeServer) activeName else routine.serverName
        val raw = prefs.getString(CODES_KEY)
        if (RoutineCodes.isNewer(raw)) return@synchronized RoutineWrite.NEWER_VERSION
        val stored = RoutineCodes.read(raw)
        // removing one code is no reason to replace codes that cannot be read
        if (stored == null && code.isNullOrEmpty()) return@synchronized RoutineWrite.BLOCKED
        val next = stored.orEmpty().toMutableMap()
        val actions = next[routine.id].orEmpty().toMutableMap()
        if (code.isNullOrEmpty()) actions.remove(id)
        else actions[id] = RoutineCode(action.idx, action.isSceneOrGroup, serverId, serverName, code)
        next[routine.id] = actions
        val values = LinkedHashMap<String, String>()
        if (stored == null) backUp(values, CODES_KEY, raw, prefs.getString(backupKey(CODES_KEY)))
        values[CODES_KEY] = RoutineCodes.write(next)
        commit(values)
    }

    /** The name of the server the stored code of [action] is for; null when there is no code. */
    fun codeServer(routine: Routine, action: RoutineAction): String? = synchronized(lock) {
        RoutineCodes.read(prefs.getString(CODES_KEY))?.get(routine.id)?.get(action.id)
            ?.takeIf { it.fits(routine, action) }?.serverName
    }

    /** Whether a code is stored for [action] as [routine] has it. The code itself stays here. */
    fun hasCode(routine: Routine, action: RoutineAction): Boolean = synchronized(lock) {
        RoutineCodes.read(prefs.getString(CODES_KEY))?.get(routine.id)?.get(action.id)?.fits(routine, action) == true
    }

    /** The source ids of [kind] that a stored routine names or a claim holds. */
    fun usedSources(kind: TriggerKind): Set<String> {
        val named = (list() as? RoutineList.Ok)?.entries.orEmpty().flatMap { it.sources }
        val claimed = (claims() as? StoredClaims.Ok)?.claims?.keys.orEmpty()
        return (named + claimed).filter { it.kind == kind.name }.map { it.source }.toSet()
    }

    /** True when a source of [entry] would still not be free after [delete]: the old action would stay suppressed. */
    fun heldAfterDelete(entry: RoutineEntry): Boolean {
        if (claimFree) return false
        val ok = list() as? RoutineList.Ok ?: return true
        val rest = ok.entries.toMutableList().also { remove(it, entry) }
        return stillClaimed(ok, rest, entry.sources).isNotEmpty()
    }

    /**
     * Ask before [saveEdited]: the sources that [routine] no longer names and that would not be free after the save,
     * because another routine or a blocked entry keeps them claimed.
     */
    fun heldAfterSave(routine: Routine): List<RoutineSource> {
        if (claimFree) return emptyList()
        val ok = list() as? RoutineList.Ok ?: return emptyList()
        val at = ok.entries.indexOfFirst { idOf(it) == routine.id }
        val before = ok.entries.getOrNull(at) as? RoutineEntry.Ready ?: return emptyList()
        val after = RoutineEntry.Ready(routine)
        val rest = ok.entries.toMutableList().also { it[at] = after }
        return stillClaimed(ok, rest, before.sources.distinct() - after.sources.toSet())
    }

    /** Which of [sources] are not free once [rest] is stored instead of [list]. */
    private fun stillClaimed(list: RoutineList.Ok, rest: List<RoutineEntry>, sources: List<RoutineSource>): List<RoutineSource> {
        val claims = claims()
        val after = RoutineClaims.read(RoutineClaims.next(claims, rest, true, RoutineClaims.cannotTell(list, claims)))
        val left = RoutineList.Ok(rest, list.newer, list.extra)
        return sources.filter { source ->
            val kind = TriggerKind.values().firstOrNull { it.name == source.kind } ?: return@filter false
            RoutineClaims.state(left, after, kind, source.source) != ClaimState.FREE
        }
    }

    /**
     * Saves an edit that started from [baseline], null for a new routine. Reading, comparing and writing happen under
     * one lock. Whether the routine is on is not part of the comparison, and the stored choice stays, so the switch of
     * the hub is neither a conflict nor undone. Routine and claims are written in one commit.
     *
     * [schema2]: the edit holds the schema 2 fields. One that does not would drop them, so it is refused.
     * [shareStarters]: routines have starters of their own, so another routine may start on the same tag, code, network,
     * device, beacon or place. A voice phrase stays with one routine.
     */
    fun saveEdited(
        routine: Routine, baseline: String?, schema2: Boolean = false, shareStarters: Boolean = false,
        normalize: (String?) -> String = SpeechMatcher("", "", Locale.getDefault())::normalize,
    ): RoutineSave = saveEditedWithCodes(routine, baseline, schema2, shareStarters, normalize, emptyMap())

    /** [saveEdited] that stores [codes], by action id, in the same commit as the routine; null removes a code. */
    internal fun saveEditedWithCodes(
        routine: Routine, baseline: String?, schema2: Boolean, shareStarters: Boolean, normalize: (String?) -> String,
        codes: Map<String, RoutineCode?>,
    ): RoutineSave = synchronized(lock) {
        val draft = (RoutineJson.readEntry(RoutineJson.toJson(routine)) as? RoutineEntry.Ready)?.routine
            ?.takeUnless { it.usesSchema2 && !schema2 }
            ?: return@synchronized RoutineSave.Invalid
        val stored = snapshot()
        if (stored.isNewer()) return@synchronized RoutineSave.Newer
        if (stored.list is RoutineList.Unreadable) return@synchronized RoutineSave.Unreadable
        val current = (stored.list as? RoutineList.Ok)?.entries.orEmpty().firstOrNull { idOf(it) == draft.id }
        if (current is RoutineEntry.Blocked) {
            return@synchronized if (current.problem == RoutineProblem.NEEDS_NEWER_VERSION) RoutineSave.Newer else RoutineSave.Unreadable
        }
        val before = (current as RoutineEntry.Ready?)?.routine
        if (before?.usesSchema2 == true && !schema2) return@synchronized RoutineSave.Newer
        if (before == null && baseline != null) return@synchronized RoutineSave.Gone
        if (before != null) {
            val now = content(before)
            if (now == content(draft) && codes.isEmpty()) return@synchronized RoutineSave.Saved(baselineOf(before))
            if (baseline == null || content(baseline) != now) return@synchronized RoutineSave.Changed(baselineOf(before))
        }
        val owned = before?.let { RoutineEntry.Ready(it).sources }.orEmpty().toSet()
        val taken = !claimFree && draft.triggers.any {
            if (it.source.isEmpty() || RoutineSource(it.kind.name, it.source) in owned) return@any false
            val state = stored.isClaimed(it.kind, it.source)
            // when it cannot be told who holds a source, it is not shared either
            val shared = shareStarters && it.kind != TriggerKind.SPEECH && state == ClaimState.CLAIMED
            state != ClaimState.FREE && !shared
        }
        if (taken) return@synchronized RoutineSave.SourceUsed
        // a phrase or alias belongs to one routine; the claim above only sees the phrase a starter is stored under
        val others = (stored.list as? RoutineList.Ok)?.entries.orEmpty().filterIsInstance<RoutineEntry.Ready>()
            .map { it.routine }.filter { it.id != draft.id }
        if ((shareStarters || claimFree) && StarterMatch.newPhraseTaken(before, draft, others, normalize) != null) {
            return@synchronized RoutineSave.SourceUsed
        }
        val next = if (before == null) draft else draft.copy(
            enabled = before.enabled,
            note = draft.note.takeUnless { before.enabled && RoutineNotes.lookOnly(it) },
        )
        when (put(next, codes, normalize)) {
            RoutineWrite.OK -> RoutineSave.Saved(baselineOf(next))
            RoutineWrite.INVALID -> RoutineSave.Invalid
            RoutineWrite.BLOCKED -> RoutineSave.Unreadable
            RoutineWrite.NEWER_VERSION -> RoutineSave.Newer
            RoutineWrite.UNCONFIRMED -> RoutineSave.Invalid
            RoutineWrite.PHRASE_TAKEN -> RoutineSave.SourceUsed
            RoutineWrite.OLD_TRIGGER -> RoutineSave.OldTrigger
            RoutineWrite.COMMIT_FAILED -> RoutineSave.CommitFailed
        }
    }

    /** Turns the stored routine [id] on or off and leaves the rest of it as stored. */
    fun setEnabled(
        id: String, enabled: Boolean, normalize: (String?) -> String = SpeechMatcher("", "", Locale.getDefault())::normalize,
    ): RoutineWrite = change { entries ->
        val at = entries.indexOfFirst { idOf(it) == id }
        if (at < 0) return@change RoutineWrite.INVALID
        val entry = entries[at] as? RoutineEntry.Ready ?: return@change RoutineWrite.BLOCKED
        if (enabled && entry.routine.actions.any { it.unconfirmed }) return@change RoutineWrite.UNCONFIRMED
        if (enabled && phraseTaken(entry.routine, entries, normalize)) return@change RoutineWrite.PHRASE_TAKEN
        val note = entry.routine.note.takeUnless { enabled && RoutineNotes.lookOnly(it) }
        entries[at] = RoutineEntry.Ready(entry.routine.copy(enabled = enabled, note = note))
        RoutineWrite.OK
    }

    /**
     * The yes to the confirmation for an unconfirmed routine: its actions are allowed as shown, and it is switched on.
     * [shown] is the [baselineOf] the question was about; a routine that differs by now is not touched. [guarded] says
     * which actions the question was about as locks or protected devices; only those are allowed to do more than the
     * guard lets through.
     */
    fun confirmAndEnable(
        id: String, shown: String, guarded: (RoutineAction) -> Boolean = { true },
        normalize: (String?) -> String = SpeechMatcher("", "", Locale.getDefault())::normalize,
    ): RoutineWrite = change { entries ->
        val at = entries.indexOfFirst { idOf(it) == id }
        if (at < 0) return@change RoutineWrite.INVALID
        val routine = (entries[at] as? RoutineEntry.Ready)?.routine ?: return@change RoutineWrite.BLOCKED
        if (baselineOf(routine) != shown) return@change RoutineWrite.INVALID
        if (phraseTaken(routine, entries, normalize)) return@change RoutineWrite.PHRASE_TAKEN
        entries[at] = RoutineEntry.Ready(confirmed(routine, guarded))
        RoutineWrite.OK
    }

    /**
     * [confirmAndEnable] for several routines in one commit, with one outcome per item in their order. An item whose
     * routine differs from what was shown is refused and the others go on. Only an action listed as guarded is allowed
     * to do more than the guard lets through.
     */
    fun confirmAndEnableAll(
        items: List<RoutineYes>, normalize: (String?) -> String = SpeechMatcher("", "", Locale.getDefault())::normalize,
    ): List<RoutineWrite> = synchronized(lock) {
        val outcomes = MutableList(items.size) { RoutineWrite.OK }
        var edited = false
        val written = change { entries ->
            edited = true
            items.forEachIndexed { i, item ->
                val at = entries.indexOfFirst { idOf(it) == item.id }
                val routine = (entries.getOrNull(at) as? RoutineEntry.Ready)?.routine
                when {
                    at < 0 -> outcomes[i] = RoutineWrite.INVALID
                    routine == null -> outcomes[i] = RoutineWrite.BLOCKED
                    baselineOf(routine) != item.shown -> outcomes[i] = RoutineWrite.INVALID
                    // [entries] holds the ones already switched on by this call
                    phraseTaken(routine, entries, normalize) -> outcomes[i] = RoutineWrite.PHRASE_TAKEN
                    else -> entries[at] = RoutineEntry.Ready(confirmed(routine) { it.id != null && it.id in item.guarded })
                }
            }
            if (RoutineWrite.OK in outcomes) RoutineWrite.OK else RoutineWrite.INVALID
        }
        // refused as a whole, or not stored: nothing that looked fine took place
        if (written != RoutineWrite.OK && (!edited || RoutineWrite.OK in outcomes)) {
            outcomes.replaceAll { if (it == RoutineWrite.OK) written else it }
        }
        outcomes
    }

    /** Whether switching [routine] on would give two routines that are on the same phrase or alias. */
    private fun phraseTaken(routine: Routine, entries: List<RoutineEntry>, normalize: (String?) -> String): Boolean {
        if (routine.enabled) return false
        val others = entries.filterIsInstance<RoutineEntry.Ready>().map { it.routine }
            .filter { it.id != routine.id && it.enabled }
        return StarterMatch.sharesPhrase(routine, others, normalize)
    }

    /** [routine] switched on with its unconfirmed actions confirmed; [guarded] says which of them may be allowed. */
    private fun confirmed(routine: Routine, guarded: (RoutineAction) -> Boolean) = routine.copy(
        enabled = true,
        note = routine.note.takeUnless { RoutineNotes.lookOnly(it) },
        actions = routine.actions.map {
            // an exact action that repeats its trigger passes the guard as it is, so it is given no more
            val asConverted = it.exact && it.command == RoutineCommand.FOLLOW_TRIGGER
            when {
                !it.unconfirmed -> it
                else -> it.copy(unconfirmed = false, allowGuarded = guarded(it) && (it.allowGuarded || !asConverted))
            }
        },
    )

    /** Without what the switch of the hub changes: whether it is on, and a note that turning it on clears. */
    private fun content(routine: Routine): JsonObject =
        RoutineJson.toJson(if (RoutineNotes.lookOnly(routine.note)) routine.copy(note = null) else routine)
            .apply { remove("enabled") }

    /** Null when [baseline] is not a routine, which equals no stored one. */
    private fun content(baseline: String): JsonObject? {
        val json = runCatching { JsonParser.parseString(baseline) }.getOrNull() ?: return null
        val entry = RoutineJson.readEntry(json) as? RoutineEntry.Ready ?: return null
        return content(entry.routine)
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
    fun resolveUnknown(): RoutineWrite = synchronized(lock) {
        val list = list()
        val rawClaims = prefs.getString(CLAIMS_KEY)
        val claims = claims()
        if (isNewer(list, claims)) return@synchronized RoutineWrite.NEWER_VERSION
        if (!RoutineClaims.cannotTell(list, claims)) return@synchronized RoutineWrite.OK
        val values = LinkedHashMap<String, String>()
        if (claims == StoredClaims.Unreadable) backUp(values, CLAIMS_KEY, rawClaims, prefs.getString(backupKey(CLAIMS_KEY)))
        val old = if (claims is StoredClaims.Ok) claims.copy(incomplete = false) else claims
        val entries = (list as? RoutineList.Ok)?.entries.orEmpty()
        values[CLAIMS_KEY] = RoutineClaims.next(old, entries, list is RoutineList.Ok)
        commit(values)
    }

    /** Only after the user confirms: frees one of [keptClaims]. */
    fun release(kind: TriggerKind, sourceId: String): RoutineWrite = synchronized(lock) {
        val list = list()
        val claims = claims()
        if (isNewer(list, claims)) return@synchronized RoutineWrite.NEWER_VERSION
        val source = RoutineSource(kind.name, sourceId)
        if (claims !is StoredClaims.Ok || source !in RoutineClaims.kept(claims, list)) return@synchronized RoutineWrite.INVALID
        commit(mapOf(CLAIMS_KEY to RoutineClaims.without(claims, source)))
    }

    /** Adds [routine], or replaces the one with its id. */
    fun save(
        routine: Routine, normalize: (String?) -> String = SpeechMatcher("", "", Locale.getDefault())::normalize,
    ): RoutineWrite = put(routine, emptyMap(), normalize)

    /**
     * Whether a starter of [routine] is one of a trigger list entry that is still to be converted. Such an entry runs its
     * own action after the conversion, without the checks of this routine. One whose source a stored claim holds is not:
     * the conversion gives it to the routine that has it, or leaves it off. Only with routines owning their starters.
     */
    private fun usesOldTrigger(routine: Routine, normalize: (String?) -> String): Boolean {
        if (!claimFree) return false
        val claimed = (RoutineClaims.read(prefs.getString(CLAIMS_KEY)) as? StoredClaims.Ok)?.claims?.keys.orEmpty()
        return routine.triggers.filter { it.source.isNotEmpty() }.groupBy { it.kind }.any { (kind, mine) ->
            val list = prefs.getString(kind.prefKey)?.let { TriggerJson.parseArray(it) } ?: return@any false
            list.any { element ->
                // one that cannot be read is not converted either
                val old = runCatching {
                    RoutineMigration.starters(kind, element.asJsonObject, emptySet(), normalize)
                }.getOrDefault(emptyList())
                old.any { entry ->
                    RoutineSource(kind.name, entry.source) !in claimed &&
                        mine.any { StarterMatch.collides(it, entry, normalize) }
                }
            }
        }
    }

    private fun put(
        routine: Routine, codes: Map<String, RoutineCode?>, normalize: (String?) -> String,
    ): RoutineWrite {
        val entry = RoutineJson.readEntry(RoutineJson.toJson(routine))
        if (entry !is RoutineEntry.Ready) return RoutineWrite.INVALID
        return change(codeEdits = routine.id to codes) { entries ->
            if (usesOldTrigger(entry.routine, normalize)) return@change RoutineWrite.OLD_TRIGGER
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
    fun deleteForUndo(entry: RoutineEntry): Pair<RoutineWrite, RoutineRemoved?> = synchronized(lock) {
        val before = prefs.getString(KEY)
        val claimsBefore = prefs.getString(CLAIMS_KEY).takeUnless { claimFree }
        val index = (RoutineJson.read(before) as? RoutineList.Ok)?.entries.orEmpty().indexOfFirst { same(it, entry) }
        if (before == null || index < 0) return@synchronized RoutineWrite.INVALID to null
        val codes = idOf(entry)?.let { RoutineCodes.read(prefs.getString(CODES_KEY))?.get(it) }.orEmpty()
        val result = delete(entry)
        if (result != RoutineWrite.OK) return@synchronized result to null
        val claimsAfter = prefs.getString(CLAIMS_KEY).takeUnless { claimFree }
        result to RoutineRemoved(entry, index, before, claimsBefore, prefs.getString(KEY), claimsAfter, codes)
    }

    /**
     * Brings a deleted routine back. When nothing changed since, both stored values are exactly as before; otherwise
     * the routine is put back at its place among what is stored now. Doing it twice changes nothing. BLOCKED when
     * another version with its id is stored by now, or one of its sources went to another routine since; without claims
     * only when another routine took one of its voice phrases.
     */
    fun restore(
        removed: RoutineRemoved, normalize: (String?) -> String = SpeechMatcher("", "", Locale.getDefault())::normalize,
    ): RoutineWrite = synchronized(lock) {
        val returning = (removed.entry as? RoutineEntry.Ready)?.routine
        if (returning != null && usesOldTrigger(returning, normalize)) return@synchronized RoutineWrite.OLD_TRIGGER
        val claims = removed.claimsBefore
        val codes = idOf(removed.entry)?.takeIf { removed.codes.isNotEmpty() }?.let { mapOf(it to removed.codes) }.orEmpty()
        val sameClaims = claimFree || claims != null && prefs.getString(CLAIMS_KEY) == removed.claimsAfter
        if (sameClaims && prefs.getString(KEY) == removed.routinesAfter) {
            val values = mutableMapOf(KEY to removed.routinesBefore)
            if (!claimFree && claims != null) values[CLAIMS_KEY] = claims
            val stored = RoutineCodes.read(prefs.getString(CODES_KEY))
            if (stored != null && codes.isNotEmpty()) values[CODES_KEY] = RoutineCodes.write(codes + stored)
            return@synchronized commit(values)
        }
        change(restored = codes) { entries ->
            if (removed.entry in entries) return@change RoutineWrite.OK
            val id = idOf(removed.entry)
            if (id != null && entries.any { idOf(it) == id }) return@change RoutineWrite.BLOCKED
            if (claimFree) {
                val back = (removed.entry as? RoutineEntry.Ready)?.routine
                val others = entries.filterIsInstance<RoutineEntry.Ready>().map { it.routine }
                if (back != null && StarterMatch.newPhraseTaken(null, back, others, normalize) != null) {
                    return@change RoutineWrite.BLOCKED
                }
                entries.add(removed.index.coerceIn(0, entries.size), removed.entry)
                return@change RoutineWrite.OK
            }
            val shared = (RoutineJson.read(removed.routinesBefore) as? RoutineList.Ok)?.entries.orEmpty()
                .filterNot { same(it, removed.entry) }.flatMap { it.sources }.toSet()
            val taken = removed.entry.sources.toSet() - shared
            if (entries.any { entry -> entry.sources.any { it in taken } }) return@change RoutineWrite.BLOCKED
            entries.add(removed.index.coerceIn(0, entries.size), removed.entry)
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

    /** [restored] are the codes of a routine that [edit] brings back. */
    private fun change(
        discarding: Boolean = false, restored: RoutineCodeMap = emptyMap(),
        codeEdits: Pair<String, Map<String, RoutineCode?>>? = null, edit: (MutableList<RoutineEntry>) -> RoutineWrite,
    ): RoutineWrite = synchronized(lock) {
        val raw = prefs.getString(KEY)
        val list = RoutineJson.read(raw)
        val rawClaims = prefs.getString(CLAIMS_KEY)
        val claims = claims()
        if (isNewer(list, claims)) return@synchronized RoutineWrite.NEWER_VERSION
        if (list is RoutineList.Unreadable && !discarding) return@synchronized RoutineWrite.BLOCKED
        val ok = list as? RoutineList.Ok
        val entries = ok?.entries.orEmpty().toMutableList()
        val result = edit(entries)
        if (result != RoutineWrite.OK) return@synchronized result

        val unreadable = list is RoutineList.Unreadable
        val values = LinkedHashMap<String, String>()
        if (unreadable) backUp(values, KEY, raw, prefs.getString(backupKey(KEY)))
        if (claims == StoredClaims.Unreadable) backUp(values, CLAIMS_KEY, rawClaims, prefs.getString(backupKey(CLAIMS_KEY)))
        values[KEY] = RoutineJson.write(entries, ok?.extra ?: JsonObject())
        // judged on what was stored: rewriting must not turn "cannot tell" into "free"
        if (!claimFree) {
            values[CLAIMS_KEY] = RoutineClaims.next(claims, entries, ok != null, RoutineClaims.cannotTell(list, claims))
        }
        val rawCodes = prefs.getString(CODES_KEY)
        val entered = codeEdits?.second.orEmpty()
        if (entered.isNotEmpty() && RoutineCodes.isNewer(rawCodes)) return@synchronized RoutineWrite.NEWER_VERSION
        val readable = RoutineCodes.read(rawCodes)
        // codes that cannot be read stay as they are, unless a new one has to be stored
        val stored = readable ?: if (entered.values.any { it != null }) emptyMap() else null
        if (stored != null) {
            val left = entries.mapNotNull { idOf(it) }.toSet()
            val deleted = ok?.entries.orEmpty().mapNotNull { idOf(it) }.toSet() - left
            val merged = ((restored.filterKeys { it in left } + stored) - deleted).toMutableMap()
            if (codeEdits != null && entered.isNotEmpty()) {
                val actions = merged[codeEdits.first].orEmpty().toMutableMap()
                entered.forEach { (action, code) -> if (code == null) actions.remove(action) else actions[action] = code }
                merged[codeEdits.first] = actions
            }
            val codes = RoutineCodes.prune(merged, entries).filterValues { it.isNotEmpty() }
            if (codes != readable) {
                if (readable == null) backUp(values, CODES_KEY, rawCodes, prefs.getString(backupKey(CODES_KEY)))
                values[CODES_KEY] = RoutineCodes.write(codes)
            }
        }
        commit(values)
    }

    /**
     * A failed commit is tried once more: SharedPreferences has the values in memory by then, so only the file is behind.
     */
    private fun commit(values: Map<String, String>) =
        if (prefs.commit(values) || prefs.commit(values)) RoutineWrite.OK else RoutineWrite.COMMIT_FAILED

    /** What a migration or import could not carry over, until the user dismisses it. */
    internal fun repairs(): List<StoredRepair> = RoutineRepairs.read(prefs.getString(RoutineRepairs.KEY))

    internal fun dismissRepair(repair: StoredRepair): RoutineWrite = synchronized(lock) {
        val left = RoutineRepairs.without(prefs.getString(RoutineRepairs.KEY), repair)
            ?: return@synchronized RoutineWrite.INVALID
        commit(mapOf(RoutineRepairs.KEY to left))
    }

    companion object {
        /** One lock for all instances: they share the preferences. */
        private val lock = Any()

        /** For another writer of the same keys. */
        internal fun <T> locked(block: () -> T): T = synchronized(lock, block)

        /** The baseline of an edit of [routine], for [saveEdited]. */
        fun baselineOf(routine: Routine): String = RoutineJson.toJson(routine).toString()

        const val KEY = "routines"
        const val CLAIMS_KEY = "routine_claims"
        const val CODES_KEY = "routine_codes"

        private const val NO_CLAIMS = """{"version":1,"claims":[]}"""

        /** For the backup of codes of a newer version, which must not replace the one of unreadable codes. */
        private const val NEWER_CODES = CODES_KEY + "_newer"
        private const val NEWER_WIFI_CODES = WifiMemories.CODES_KEY + "_newer"

        /** The keys of the server settings, as ServerUtil names them. */
        private const val SERVERS_KEY = "remote_servers"
        private const val ACTIVE_KEY = "active_server"

        fun backupKey(key: String) = key + "_unparsed_backup"

        @JvmStatic
        fun isRoutineKey(key: String?): Boolean = key == KEY || key == CLAIMS_KEY || key == CODES_KEY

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
         * What a settings import writes for the routine keys. Codes only come in with the routines of the same file,
         * see [importCodes]. An export without routines leaves the current ones
         * and their claims in place; claims or the incomplete marker in it are still added. The current routines are also kept when the imported ones cannot be read or either
         * side is of a newer version; the claims are then only added to. Claims of a kind whose trigger list is not
         * imported are never dropped. Current claims of a newer version are not touched; the routines are then only
         * switched off, when their server moves.
         * Unreadable current values are backed up before they are replaced.
         *
         * [currentServers] and [currentActive] are the stored server settings. A code of this device is only kept when
         * its server has the same address after the import, and a routine with a guarded action only stays on then.
         * With [claimFree] the claims of neither side are read, and none are written.
         *
         * [currentWifi] and [currentWifiCodes] are the Wi-Fi memory, which no file brings. A leaving action of it whose
         * server moves is removed, and so is a code.
         *
         * [loss] is told why codes were removed or routines switched off; such a routine is off with its guarded actions
         * unconfirmed. Codes of a newer version cannot be checked, so changed server settings move them to a backup.
         * Routines of a newer version are not rewritten; [loss] is then told that they could not be switched off.
         */
        @JvmStatic
        @JvmOverloads
        fun importValues(
            imported: Map<String, *>, current: String?, currentClaims: String?, currentCodes: String? = null,
            currentServers: String? = null, currentActive: String? = null, claimFree: Boolean = false,
            currentWifiCodes: String? = null, currentWifi: String? = null, loss: CodeLoss = CodeLoss {},
        ): Map<String, String> {
            val claimsNow = currentClaims.takeUnless { claimFree }
            val before = RoutineServerAddresses.read(currentServers, currentActive)
            val after = RoutineServerAddresses.read(
                imported[SERVERS_KEY] as? String ?: currentServers, imported[ACTIVE_KEY] as? String ?: currentActive,
            )
            val why = if (before == null || after == null) LostCodes.SERVERS_UNREADABLE else LostCodes.ADDRESS_CHANGED
            val stays = { code: RoutineCode -> before != null && after != null && before.sameFor(code, after) }
            // told at the end: what to say depends on whether the routines could be switched off
            val told = LinkedHashSet<LostCodes>()
            val tell = { reason: LostCodes -> told.add(reason) }
            val settingsSame = (imported[SERVERS_KEY] as? String)?.let { it != currentServers } != true &&
                (imported[ACTIVE_KEY] as? String)?.let { it != currentActive } != true
            val newer = !settingsSame && RoutineCodes.isNewer(currentCodes)
            val codes = currentCodes.takeUnless { newer }
            // ids of the routines that lost a code, which tells the user about them already
            val lostCode = HashSet<String>()
            val values = LinkedHashMap(
                routineValues(imported, current, claimsNow, claimFree, codes, stays) { ids, fits ->
                    lostCode.addAll(ids)
                    tell(if (fits) why else LostCodes.NOT_FITTING)
                },
            )
            // the current routines stay, but the server settings may not
            if (KEY !in values) {
                dropMovedCodes(values, current, codes, stays) { ids ->
                    lostCode.addAll(ids)
                    tell(why)
                }
            }
            moveWifi(values, currentWifiCodes, currentWifi, settingsSame, before, after)?.let { tell(it) }
            if (newer) {
                values[backupKey(NEWER_CODES)] = currentCodes!!
                if (CODES_KEY !in values) values[CODES_KEY] = RoutineCodes.write(emptyMap())
                tell(LostCodes.NEWER_CODES)
            }
            val result = RoutineJson.read(values[KEY] ?: current)
            // a list of a newer version is never rewritten
            val fixed = isNewer(result)
            var notSwitched = fixed && told.isNotEmpty()
            val list = result as? RoutineList.Ok
            if (!settingsSame && list != null) {
                val left = offMovedGuarded(list.entries) { id, name ->
                    before != null && after != null && before.same(id, name, after)
                }
                if (left != list.entries) {
                    if (fixed) {
                        notSwitched = true
                    } else {
                        values[KEY] = RoutineJson.write(left, list.extra)
                        val switched = left.indices.filter { left[it] != list.entries[it] }
                        if (switched.any { idOf(left[it]) !in lostCode }) tell(LostCodes.GUARDED_MOVED)
                    }
                }
            }
            // the other reasons ask to turn routines on again, which were never off here
            if (notSwitched) loss.lost(LostCodes.ROUTINES_NOT_CHANGED) else told.forEach { loss.lost(it) }
            return values
        }

        /**
         * The Wi-Fi memory, which no file brings, after an import: a code and a leaving action whose server moves are
         * added to [values] as removed. Returns why a code was, null when none was. Codes of a newer version cannot be
         * checked, so a change of server settings backs them up and removes them.
         */
        internal fun moveWifi(
            values: MutableMap<String, String>, currentWifiCodes: String?, currentWifi: String?, settingsSame: Boolean,
            before: RoutineServerAddresses?, after: RoutineServerAddresses?,
        ): LostCodes? {
            val newer = !settingsSame && RoutineCodes.isNewer(currentWifiCodes)
            val wifi = currentWifiCodes?.let { RoutineCodes.read(it) }.orEmpty()
            val wifiLeft = wifi.mapValues { (_, actions) ->
                actions.filterValues { before != null && after != null && before.sameFor(it, after) }
            }
            if (wifiLeft != wifi) values[WifiMemories.CODES_KEY] = RoutineCodes.write(wifiLeft)
            val memory = if (settingsSame) null else WifiMemories.read(currentWifi, null)?.let { last ->
                val codesByPlace = wifiLeft[WifiMemories.SLOT].orEmpty()
                WifiMemories.without(last.copy(codes = codesByPlace)) {
                    before != null && after != null && before.same(it.serverId, it.serverName, after)
                }
            }
            if (memory != null) {
                values.putAll(WifiMemories.write(memory).first)
                // no codes left: the stored ones are by the old places
                if (memory.codes.isEmpty()) values[WifiMemories.CODES_KEY] = RoutineCodes.write(emptyMap())
            }
            if (newer) {
                values[backupKey(NEWER_WIFI_CODES)] = currentWifiCodes!!
                values[WifiMemories.CODES_KEY] = RoutineCodes.write(emptyMap())
                return LostCodes.NEWER_CODES
            }
            if (wifiLeft == wifi) return null
            return if (before == null || after == null) LostCodes.SERVERS_UNREADABLE else LostCodes.ADDRESS_CHANGED
        }

        /**
         * A routine with a guarded action whose server does not stay where it was ([stays], with neither id nor name for
         * the active one) is switched off and has to be confirmed again. Of one that cannot be read here the server is
         * not known, so it counts as moved.
         */
        internal fun offMovedGuarded(
            entries: List<RoutineEntry>, stays: (String?, String?) -> Boolean,
        ): List<RoutineEntry> = entries.map { entry ->
            when (entry) {
                is RoutineEntry.Ready -> {
                    val r = entry.routine
                    val moved = RoutineMigration.needsConfirmation(r) &&
                        !(if (r.activeServer) stays(null, null) else stays(r.serverId, r.serverName))
                    if (moved) RoutineEntry.Ready(RoutineMigration.unconfirmed(r)) else entry
                }
                is RoutineEntry.Blocked -> if (isGuarded(entry)) off(entry) else entry
            }
        }

        private fun isGuarded(entry: RoutineEntry.Blocked): Boolean =
            RoutineJson.parseObject(entry.raw)?.get("actions")?.takeIf { it.isJsonArray }?.asJsonArray?.any { element ->
                val action = element.takeIf { it.isJsonObject }?.asJsonObject
                action != null && (action.has("exact") || action.has("allowGuarded"))
            } == true

        private fun routineValues(
            imported: Map<String, *>, current: String?, currentClaims: String?, claimFree: Boolean, currentCodes: String?,
            stays: (RoutineCode) -> Boolean, lost: (Set<String>, Boolean) -> Unit,
        ): Map<String, String> {
            val routines = imported[KEY] as? String
            val theirs = RoutineClaims.read((imported[CLAIMS_KEY] as? String).takeUnless { claimFree })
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
            var result = incoming
            if (replaces && routines != null) {
                if (now is RoutineList.Unreadable) backUp(values, KEY, current, null)
                val file = incoming as RoutineList.Ok
                val own = distinctIds(file.entries)
                val refused = changedBlocked(own, now)
                var kept = keepOff(own, now)
                val moved = importCodes(
                    values, file.copy(entries = kept), now, imported[CODES_KEY] as? String, currentCodes, refused, stays,
                )
                val gone = moved.first + moved.second
                if (gone.isNotEmpty()) {
                    kept = withoutCodes(kept, gone)
                    if (moved.first.isNotEmpty()) lost(moved.first, true)
                    if (moved.second.isNotEmpty()) lost(moved.second, false)
                }
                values[KEY] = if (kept == file.entries) routines else RoutineJson.write(kept, file.extra)
                result = file.copy(entries = kept)
            }
            if (!claimFree) values[CLAIMS_KEY] = RoutineClaims.merge(now, stored, result, theirs, replaces, replacedKinds)
            return values
        }

        private fun idOf(entry: RoutineEntry) = when (entry) {
            is RoutineEntry.Ready -> entry.routine.id
            is RoutineEntry.Blocked -> entry.id
        }

        /**
         * Two entries of a file with one id would be switched, confirmed and given codes as one. A later one gets an id
         * of its own, the same at every import, and arrives switched off as a duplicate, so it has no code either.
         */
        internal fun distinctIds(entries: List<RoutineEntry>): List<RoutineEntry> {
            val seen = HashSet<String>()
            return entries.map { entry ->
                val id = idOf(entry) ?: return@map entry
                if (seen.add(id)) return@map entry
                var n = 1
                var new: String
                do {
                    new = UUID.nameUUIDFromBytes("$id|duplicate|${n++}".toByteArray(Charsets.UTF_8)).toString()
                } while (!seen.add(new))
                when (entry) {
                    is RoutineEntry.Ready -> {
                        val note = entry.routine.note?.takeUnless { it == RoutineMigration.NOTE_IMPORTED }
                        val routine = entry.routine.copy(
                            id = new, enabled = false, note = note ?: RoutineMigration.NOTE_DUPLICATE,
                        )
                        RoutineEntry.Ready(
                            if (RoutineMigration.needsConfirmation(routine)) RoutineMigration.unconfirmed(routine) else routine,
                        )
                    }
                    is RoutineEntry.Blocked -> {
                        val o = RoutineJson.parseObject(entry.raw) ?: return@map entry
                        o.addProperty("id", new)
                        o.addProperty("enabled", false)
                        entry.copy(raw = o.toString(), id = new)
                    }
                }
            }
        }

        /** The routines [ids], which lost a code: off, and with nothing confirmed. */
        internal fun withoutCodes(entries: List<RoutineEntry>, ids: Set<String>): List<RoutineEntry> = entries.map { entry ->
            if (idOf(entry) !in ids) entry else when (entry) {
                is RoutineEntry.Ready -> RoutineEntry.Ready(RoutineMigration.unconfirmed(entry.routine))
                is RoutineEntry.Blocked -> off(entry)
            }
        }

        /**
         * The codes of routines that an import leaves as they are, when their server does not stay as it is. Routines of
         * a newer version are not rewritten.
         */
        private fun dropMovedCodes(
            values: MutableMap<String, String>, current: String?, currentCodes: String?,
            stays: (RoutineCode) -> Boolean, lost: (Set<String>) -> Unit,
        ) {
            if (RoutineCodes.isNewer(currentCodes)) return
            val mine = RoutineCodes.read(currentCodes) ?: return
            val kept = mine.mapValues { (_, actions) -> actions.filterValues(stays) }
            val moved = mine.keys.filter { kept.getValue(it).size != mine.getValue(it).size }.toSet()
            if (moved.isEmpty()) return
            values[CODES_KEY] = RoutineCodes.write(kept)
            lost(moved)
            val now = RoutineJson.read(current) as? RoutineList.Ok ?: return
            if (isNewer(now)) return
            values[KEY] = RoutineJson.write(withoutCodes(now.entries, moved), now.extra)
        }

        /** The ids of the file's routines that cannot be read here and are not exactly what the device holds. */
        private fun changedBlocked(incoming: List<RoutineEntry>, now: RoutineList): Set<String> {
            val mine = (now as? RoutineList.Ok)?.entries.orEmpty().filterIsInstance<RoutineEntry.Blocked>()
                .map { json(it.raw) }.toSet()
            return incoming.filterIsInstance<RoutineEntry.Blocked>().filter { json(it.raw) !in mine }.mapNotNull { it.id }
                .toSet()
        }

        private fun json(raw: String): JsonElement? = runCatching { JsonParser.parseString(raw) }.getOrNull()

        /**
         * An entry of the file that cannot be read may be readable after an update. It is stored switched off, with its
         * guarded actions unconfirmed, so that it does not start then by itself.
         */
        private fun off(entry: RoutineEntry.Blocked): RoutineEntry.Blocked {
            val o = RoutineJson.parseObject(entry.raw) ?: return entry
            o.addProperty("enabled", false)
            var guarded = false
            o.get("actions")?.takeIf { it.isJsonArray }?.asJsonArray?.forEach { element ->
                val action = element.takeIf { it.isJsonObject }?.asJsonObject ?: return@forEach
                if (listOf("exact", "allowGuarded").any { action.has(it) }) {
                    action.addProperty("unconfirmed", true)
                    guarded = true
                }
            }
            if (guarded && !o.has("note") && (RoutineJson.intOrNull(o.get("schema")) ?: 0) >= RoutineJson.VERSION) {
                o.addProperty("note", RoutineMigration.NOTE_IMPORTED)
            }
            return entry.copy(raw = o.toString())
        }

        /**
         * An import never switches on a routine or a starter that is switched off on this device, and brings no
         * confirmation of its own: a routine with an exact or allowed action arrives off and unconfirmed, unless this
         * device has the same one switched on.
         */
        private fun keepOff(incoming: List<RoutineEntry>, now: RoutineList): List<RoutineEntry> {
            val mine = (now as? RoutineList.Ok)?.entries.orEmpty()
            val before = ready(now)
            val blockedMine = mine.filterIsInstance<RoutineEntry.Blocked>()
            val offHere = blockedMine.filter { entry ->
                runCatching { JsonParser.parseString(entry.raw).asJsonObject.get("enabled").asBoolean }.getOrNull() == false
            }.mapNotNull { it.id }.toSet()
            val changed = changedBlocked(incoming, now)
            return incoming.map { entry ->
                if (entry is RoutineEntry.Blocked) {
                    val same = entry.id !in changed && blockedMine.any { json(it.raw) == json(entry.raw) }
                    return@map if (same) entry else off(entry)
                }
                val after = (entry as RoutineEntry.Ready).routine
                val old = before[after.id]
                val triggers = if (old == null) after.triggers else after.triggers.map { t ->
                    val same = old.triggers.filter { it.kind == t.kind && it.source == t.source }
                    val wasOff = same.any { it.event == t.event && !it.enabled } ||
                        same.isNotEmpty() && same.none { it.enabled }
                    if (t.enabled && wasOff) t.copy(enabled = false) else t
                }
                val enabled = after.enabled && old?.enabled != false && after.id !in offHere
                var result = after.copy(enabled = enabled, triggers = triggers)
                if (RoutineMigration.needsConfirmation(result)) {
                    val confirmedHere = old != null && old.enabled && old.actions.none { it.unconfirmed } &&
                        sameRun(old, result)
                    result = if (confirmedHere) result.copy(actions = result.actions.map { it.copy(unconfirmed = false) })
                    else RoutineMigration.unconfirmed(result)
                }
                // switched off by the user, on the exporting phone or on this one: never switched on in bulk
                val userOff = after.id in offHere || !after.enabled && after.note != RoutineMigration.NOTE_IMPORTED ||
                    old != null && !old.enabled && old.note != RoutineMigration.NOTE_IMPORTED
                val note = result.note
                if (!result.enabled && (note == null || note == RoutineMigration.NOTE_IMPORTED ||
                        note == RoutineMigration.NOTE_WAS_OFF)
                ) {
                    if (userOff && (note != null || RoutineMigration.needsConfirmation(result))) {
                        result = result.copy(note = RoutineMigration.NOTE_WAS_OFF)
                    } else if (!userOff && note == RoutineMigration.NOTE_WAS_OFF && after.note != note) {
                        result = result.copy(note = RoutineMigration.NOTE_IMPORTED)
                    }
                }
                if (result == after) entry else RoutineEntry.Ready(result)
            }
        }

        /**
         * The codes that go with the imported routines: the file's own, else the current one of the same routine and
         * action, but only while the import leaves what starts the routine, what it checks, what it does and its server
         * as they are. A code entered for one routine must not serve a changed one. A current code is also removed when
         * its server does not stay as it is ([stays]). Returns the ids of the routines that lost one that way, and of
         * those that lost one to a code of the file which does not fit them.
         */
        private fun importCodes(
            values: MutableMap<String, String>, incoming: RoutineList.Ok, now: RoutineList, imported: String?,
            current: String?, refused: Set<String>, stays: (RoutineCode) -> Boolean,
        ): Pair<Set<String>, Set<String>> {
            val none = emptySet<String>() to emptySet<String>()
            if (RoutineCodes.isNewer(current)) return none
            val theirs = RoutineCodes.read(imported).orEmpty() - refused
            val mine = RoutineCodes.read(current)
            if (mine == null && theirs.isEmpty()) return none
            val ids = incoming.entries.mapNotNull {
                when (it) {
                    is RoutineEntry.Ready -> it.routine.id
                    is RoutineEntry.Blocked -> it.id
                }
            }.toSet()
            val before = ready(now)
            val after = ready(incoming)
            val blockedBefore = blocked(now)
            val blockedAfter = blocked(incoming)
            val unchanged = ids.filter { id ->
                sameRun(before[id], after[id]) || blockedBefore[id] != null && blockedBefore[id] == blockedAfter[id]
            }.toSet()
            val owned = ids.associateWith { id -> mine?.get(id)?.takeIf { id in unchanged }.orEmpty() }
            val merged = ids.associateWith { id ->
                owned.getValue(id).filterValues(stays) + theirs[id].orEmpty()
            }.filterValues { it.isNotEmpty() }
            val next = RoutineCodes.prune(merged, incoming.entries)
            // one that the file brings itself is not lost, but only if it is still there after the pruning
            val moved = HashSet<String>()
            val unfit = HashSet<String>()
            for ((id, own) in owned) {
                val gone = own.filterKeys { it !in next[id].orEmpty() }.values
                if (gone.any { !stays(it) }) moved.add(id) else if (gone.isNotEmpty()) unfit.add(id)
            }
            if (mine == null) backUp(values, CODES_KEY, current, null)
            if (current != null || next.isNotEmpty()) values[CODES_KEY] = RoutineCodes.write(next)
            return moved to unfit
        }

        private fun ready(list: RoutineList): Map<String, Routine> = (list as? RoutineList.Ok)?.entries.orEmpty()
            .filterIsInstance<RoutineEntry.Ready>()
            .associate { it.routine.id to it.routine }

        private fun blocked(list: RoutineList): Map<String?, String> = (list as? RoutineList.Ok)?.entries.orEmpty()
            .filterIsInstance<RoutineEntry.Blocked>()
            .associate { it.id to it.raw }

        /** Whether both start, check and do the same on the same server, confirmed or not. */
        internal fun sameRun(a: Routine?, b: Routine?): Boolean {
            if (a == null || b == null) return false
            fun json(r: Routine) = RoutineJson.toJson(r.copy(actions = r.actions.map { it.copy(unconfirmed = false) }))
            val one = json(a)
            val other = json(b)
            return listOf("server", "when", "checks", "actions").all { one.get(it) == other.get(it) }
        }

        /** Whether a stored routine holds a source, read at each call. */
        fun claimedBy(context: Context): (TriggerKind, String) -> Boolean {
            val app = context.applicationContext
            return claimedBy { of(app) }
        }

        /** False also when the claims cannot be told. */
        fun claimedBy(store: () -> RoutineStore): (TriggerKind, String) -> Boolean =
            { kind, source -> store().isClaimed(kind, source) == ClaimState.CLAIMED }

        /**
         * The store on the default preferences. With routines owning their starters the trigger lists are converted
         * first, should the caller come before [RoutineUpgrade.atStart].
         */
        @JvmStatic
        fun of(context: Context): RoutineStore {
            if (RoutineStarters.OWN_STARTERS) RoutineUpgrade.ensure(context.applicationContext)
            return unconverted(context)
        }

        /** [of] without converting, for what the conversion itself calls. */
        internal fun unconverted(context: Context): RoutineStore {
            val prefs = PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
            return RoutineStore(SharedRoutinePrefs(prefs), claimFree = RoutineStarters.OWN_STARTERS)
        }
    }
}
