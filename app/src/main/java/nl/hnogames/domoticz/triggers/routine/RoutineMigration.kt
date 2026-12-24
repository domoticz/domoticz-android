package nl.hnogames.domoticz.triggers.routine

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import nl.hnogames.domoticz.speech.SpeechClaimKey
import nl.hnogames.domoticz.triggers.BluetoothMatch
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerJson
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerMigration
import nl.hnogames.domoticz.triggers.TriggerOutcome
import nl.hnogames.domoticz.triggers.TriggerRunCodec
import nl.hnogames.domoticz.triggers.TriggerRunId
import java.util.UUID

/** Everything the migration reads, as stored. Nothing is changed by reading it. */
internal class MigrationInput(
    /** The raw text of the trigger lists that are stored. */
    val lists: Map<TriggerKind, String>,
    val claims: String? = null,
    val routines: String? = null,
    val codes: String? = null,
    /** The backups already on the device, by key. */
    val backups: Map<String, String> = emptyMap(),
    /** The stored last runs of the list entries, by their key in [TriggerRunCodec]. */
    val runs: Map<String, String> = emptyMap(),
    val activeServer: TriggerMigration.Server? = null,
    /** How voice phrases are compared. */
    val normalize: (String?) -> String,
    /** The stored "remote_servers" and "active_server" values; an import compares where codes would go. */
    val serverList: String? = null,
    val activeJson: String? = null,
) {
    override fun toString() = "MigrationInput(${lists.size})"
}

/** Why nothing is converted; everything stays as it is. */
internal enum class MigrationWait { NOTHING_TO_MIGRATE, ROUTINES_UNREADABLE, NEWER }

internal enum class RepairProblem {
    /** The whole list cannot be read; only its backup holds it. */
    LIST_UNREADABLE,

    /** One entry cannot be read. */
    ENTRY_UNREADABLE,

    /** The entry does not make a routine that can be stored. */
    ENTRY_UNUSABLE,

    /** The entry follows the active server and none is known: its passcode is kept but never sent. */
    CODE_SERVER_UNKNOWN,

    /** An import only: a routine of the file cannot be read here, so neither it nor its codes are added. */
    ROUTINE_UNREADABLE,

    /** An import only: the codes of the device cannot be read, so none of the file's are stored. */
    CODES_UNREADABLE,

    /** A run only: a switch-off on leaving a network was dropped, as a stored routine cannot be read. */
    LEAVING_NOT_SENT,

    /** The remembered switch-off on leaving a network was not taken over; only a backup holds it. */
    WIFI_ACTION_DROPPED,
}

/** [position] is the place in the stored list, -1 for the list itself; [kind] is null when it is about no list. */
internal data class MigrationRepair(val kind: TriggerKind?, val position: Int, val problem: RepairProblem, val name: String? = null) {
    override fun toString() = "MigrationRepair($kind, $position, $problem)"
}

internal enum class PlacedAs {
    /** A routine of its own. */
    NEW,

    /** A routine of its own that is off, because another one took its starter over. */
    EXTRA_OFF,

    /** Nothing new: the routine that took it over does the same. */
    EXISTING,

    /** An import only: the device has a routine with this id, which stays as it is. */
    SKIPPED,
}

/** Where one list entry went. */
internal data class Placement(val kind: TriggerKind, val position: Int, val routineId: String, val how: PlacedAs)

internal sealed class MigrationResult {
    data class Wait(val reason: MigrationWait) : MigrationResult()

    /** [values] are written and [remove] is removed in one commit; [runs] go to the routine run log. */
    data class Done(
        val values: Map<String, String>,
        val remove: Set<String>,
        val repairs: List<MigrationRepair>,
        val runs: Map<String, RoutineRunRecord>,
        val placements: List<Placement>,
        /** An import only: the ids of the file's routines that the device has already; nothing of them is taken. */
        val skipped: Set<String> = emptySet(),
        /** An import only: why codes were not kept or not taken; null when none was lost. */
        val lostCodes: LostCodes? = null,
        /** An import only: guarded routines of the device were switched off, as their server has another address. */
        val guardedOff: Boolean = false,
    ) : MigrationResult() {
        // the values hold passcodes
        override fun toString() = "Done(placed=${placements.size}, repairs=${repairs.size})"
    }
}

/**
 * Pure conversion of the seven trigger lists into routines. The same input always gives the same result, and converting
 * again what was already converted adds nothing. No passcode goes anywhere but into the codes and the raw backups.
 * Nothing calls it yet.
 */
internal object RoutineMigration {
    /** Stored in [Routine.note]; the screens put it into words. */
    const val NOTE_DUPLICATE = "duplicate"
    const val NOTE_NO_ID = "no_id"
    const val NOTE_BEACON_OFF = "beacon_off"
    const val NOTE_DAMAGED_LIST = "damaged_list"
    const val NOTE_UNKNOWN = "unknown"
    const val NOTE_REPLACED = "replaced"

    /** Followed by a colon and the id of the routine that took the starter over. */
    const val NOTE_REPLACED_BY = "replaced_by"

    const val NOTE_STARTER_IN_USE = "starter_in_use"

    /** Came from an import and is off until confirmed, see [RoutineAction.unconfirmed]. */
    const val NOTE_IMPORTED = "imported"

    /** An import brought or left it switched off because the user had switched it off. */
    const val NOTE_WAS_OFF = "was_off"

    /** [NOTE_WAS_OFF] and [NOTE_STARTER_IN_USE] at once. */
    const val NOTE_OFF_IN_USE = "off_starter_in_use"

    /** [NOTE_WAS_OFF], and a routine on the device cannot be read, so it may use the same starter. */
    const val NOTE_OFF_UNKNOWN = "off_starter_unknown"

    private val OFF_NOTES = setOf(null, NOTE_WAS_OFF, NOTE_BEACON_OFF)
    private val LOOK_NOTES = setOf(NOTE_IMPORTED, NOTE_DAMAGED_LIST, NOTE_UNKNOWN)

    private const val BACKUP = "_before_routines"
    private const val MIGRATED_RUN = "migrated"
    private val SECRET = Regex("pass|pwd|pin|secret", RegexOption.IGNORE_CASE)
    private val gson = Gson()

    /** One list entry; [o] is what the app reads it as, [raw] what is stored. */
    private class Entry(val kind: TriggerKind, val position: Int, val raw: JsonObject, val o: JsonObject, val damaged: Boolean) {
        val id: String? = text(o, kind.idField)
        val name: String? = text(o, "name")
        val enabled = flag(o, "enabled")
        val idx: Int = int(o, "switchIdx")
        val password: String = text(o, "switchPassword").orEmpty()
        val serverId: String? = text(o, "serverId")?.ifEmpty { null }
        val serverName: String? = text(o, "serverName")?.ifEmpty { null }

        /** What the last run and the claims of the entry are stored under; null when it has none. */
        var source: String? = null

        /** The source its routine starts on, when that is not [source]. */
        var starter: String? = null

        /** Why it does not act today, or must not; null when it counts. */
        var lost: String? = null

        val follows get() = serverId == null && serverName == null
    }

    private fun text(o: JsonObject, key: String): String? = o.get(key)?.takeIf { it.isJsonPrimitive }?.asString

    private fun flag(o: JsonObject, key: String): Boolean =
        o.get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean == true

    private fun int(o: JsonObject, key: String): Int = text(o, key)?.toIntOrNull() ?: 0

    /** Whether every stored routine names all the sources it has. */
    fun namesAll(stored: RoutineList): Boolean = (stored as? RoutineList.Ok)?.entries?.all { it.sourcesComplete } == true

    fun migrate(input: MigrationInput): MigrationResult {
        if (input.lists.isEmpty() && input.claims == null) return MigrationResult.Wait(MigrationWait.NOTHING_TO_MIGRATE)
        val stored = RoutineJson.read(input.routines)
        // a claim-free store never writes the claims: nothing is unknown when the routines name all their sources
        val claims = if (input.claims == null && namesAll(stored)) StoredClaims.Ok(emptyMap(), JsonObject())
        else RoutineClaims.read(input.claims)
        if (stored is RoutineList.Unreadable) {
            return MigrationResult.Wait(if (stored.newer) MigrationWait.NEWER else MigrationWait.ROUTINES_UNREADABLE)
        }
        if ((stored as? RoutineList.Ok)?.newer == true || claims == StoredClaims.Newer || RoutineCodes.isNewer(input.codes)) {
            return MigrationResult.Wait(MigrationWait.NEWER)
        }
        val existing = (stored as? RoutineList.Ok)?.entries.orEmpty()
        val ready = existing.filterIsInstance<RoutineEntry.Ready>().map { it.routine }

        val repairs = ArrayList<MigrationRepair>()
        val entries = TriggerKind.values().associateWith { read(it, input.lists[it], repairs) }
        val claimed = existing.flatMap { it.sources }.toSet() + (claims as? StoredClaims.Ok)?.claims?.keys.orEmpty()
        for ((kind, list) in entries) {
            for (e in list) e.source = source(e, input.normalize, claimed)
            settle(kind, list, input.normalize, claimed.filter { it.kind == kind.name }.map { it.source }.toSet())
        }

        val codes = RoutineCodes.read(input.codes).orEmpty().mapValues { LinkedHashMap(it.value) }.toMutableMap()
        val added = ArrayList<Routine>()
        val runs = LinkedHashMap<String, RoutineRunRecord>()
        val placements = ArrayList<Placement>()
        val taken = existing.mapNotNull { (it as? RoutineEntry.Ready)?.routine?.id ?: (it as RoutineEntry.Blocked).id }.toSet()

        for ((kind, list) in entries) {
            val occurrences = HashMap<String?, Int>()
            for (e in list) {
                val occurrence = occurrences.getOrDefault(e.source, 0)
                occurrences[e.source] = occurrence + 1
                val id = UUID.nameUUIDFromBytes("${kind.name}|${e.source}|$occurrence".toByteArray(Charsets.UTF_8)).toString()
                // converted before, and the entry may have been changed since by an older version of the app
                var free = id
                var copy = 0
                var same: String? = null
                while (free in taken && same == null) {
                    val there = ready.firstOrNull { it.id == free }
                    if (there != null && does(there, e, codes[there.id])) same = there.id
                    else free = UUID.nameUUIDFromBytes("$id|${++copy}".toByteArray(Charsets.UTF_8)).toString()
                }
                if (same != null) {
                    placements += Placement(kind, e.position, same, PlacedAs.EXISTING)
                    continue
                }
                val state = e.source?.let { RoutineClaims.state(stored, claims, kind, it) } ?: ClaimState.FREE
                val named = existing.filter { entry -> RoutineSource(kind.name, e.source.orEmpty()) in entry.sources }
                if (state == ClaimState.CLAIMED) {
                    val holder = named.filterIsInstance<RoutineEntry.Ready>().firstOrNull { does(it.routine, e) }
                    if (holder != null) {
                        placements += Placement(kind, e.position, holder.routine.id, PlacedAs.EXISTING)
                        continue
                    }
                }
                val claimNote = if (free != id) "$NOTE_REPLACED_BY:$id" else when (state) {
                    ClaimState.FREE -> null
                    ClaimState.UNKNOWN -> NOTE_UNKNOWN
                    ClaimState.CLAIMED -> named.firstNotNullOfOrNull {
                        (it as? RoutineEntry.Ready)?.routine?.id ?: (it as RoutineEntry.Blocked).id
                    }?.let { "$NOTE_REPLACED_BY:$it" } ?: NOTE_REPLACED
                }
                // the system keeps the last place registered under an id
                val place = if (kind == TriggerKind.GEOFENCE && e.lost == null) {
                    list.lastOrNull { it.source == e.source && it.enabled && hasPosition(it.raw) }?.raw
                } else null
                // that another one does what it does counts for more than the damage: such a routine is not offered
                val note = claimNote ?: e.lost?.takeIf { it == NOTE_DUPLICATE }
                    ?: if (e.damaged) NOTE_DAMAGED_LIST else e.lost
                val routine = routine(e, free, note, place)
                if (RoutineJson.readEntry(RoutineJson.toJson(routine)) !is RoutineEntry.Ready) {
                    repairs += MigrationRepair(kind, e.position, RepairProblem.ENTRY_UNUSABLE, e.name)
                    continue
                }
                added += routine
                placements += Placement(kind, e.position, free, if (claimNote == null) PlacedAs.NEW else PlacedAs.EXTRA_OFF)
                val action = routine.actions.firstOrNull()
                if (action != null && e.password.isNotEmpty()) {
                    val server = if (e.follows) input.activeServer?.takeIf { it.usable } else null
                    val serverId = if (e.follows) server?.id?.ifEmpty { null } else e.serverId
                    val serverName = if (e.follows) server?.name?.ifEmpty { null } else e.serverName
                    if (serverId == null && serverName == null) {
                        repairs += MigrationRepair(kind, e.position, RepairProblem.CODE_SERVER_UNKNOWN, e.name)
                    }
                    codes.getOrPut(free) { LinkedHashMap() }[action.id!!] =
                        RoutineCode(e.idx, action.isSceneOrGroup, serverId, serverName, e.password)
                }
                if (e.lost != NOTE_DUPLICATE && free == id) lastRun(input, e)?.let { runs[id] = it }
            }
        }

        val values = LinkedHashMap<String, String>()
        for ((kind, raw) in input.lists) backUp(values, input, kind.prefKey, raw)
        input.claims?.let { backUp(values, input, RoutineStore.CLAIMS_KEY, it) }
        input.routines?.let { backUp(values, input, RoutineStore.KEY, it) }
        input.codes?.let { backUp(values, input, RoutineStore.CODES_KEY, it) }

        val kept = existing.map { entry ->
            if (entry is RoutineEntry.Ready) RoutineEntry.Ready(describe(entry.routine, entries, input.lists.isNotEmpty())) else entry
        }
        val all = kept + added.map { RoutineEntry.Ready(it) }
        if (all.isNotEmpty()) {
            values[RoutineStore.KEY] = RoutineJson.write(all, (stored as? RoutineList.Ok)?.extra ?: JsonObject())
        }
        if (codes.isNotEmpty()) values[RoutineStore.CODES_KEY] = RoutineCodes.write(codes)

        val remove = input.lists.keys.map { it.prefKey }.toMutableSet()
        if (input.claims != null) remove += RoutineStore.CLAIMS_KEY
        return MigrationResult.Done(values, remove, repairs, runs, placements)
    }

    /**
     * The conversion of an export that still holds the trigger lists, merged into what is on the device. [file] holds the
     * lists, claims, routines and codes of the export, [device] the routines, codes and backups that are stored. A routine
     * of the device stays as it is, with its code, also when the file has one with the same id. One that is added arrives
     * off when the device has a routine, on or off, with the same starter. One with an exact or allowed action always
     * arrives off and unconfirmed. A routine of the file that cannot be read is only reported. No list is ever written
     * back. With routines or codes of a newer version it waits: the caller must then not store the server settings of
     * the file either, as the codes were not checked against them.
     */
    fun importOld(file: MigrationInput, device: MigrationInput): MigrationResult {
        if (file.lists.isEmpty()) return MigrationResult.Wait(MigrationWait.NOTHING_TO_MIGRATE)
        val current = RoutineJson.read(device.routines)
        if (current is RoutineList.Unreadable) {
            return MigrationResult.Wait(if (current.newer) MigrationWait.NEWER else MigrationWait.ROUTINES_UNREADABLE)
        }
        if ((current as? RoutineList.Ok)?.newer == true || RoutineCodes.isNewer(device.codes)) {
            return MigrationResult.Wait(MigrationWait.NEWER)
        }
        val fileRoutines = RoutineJson.read(file.routines)
        // without claims a file is complete when its routines name all their sources
        val complete = fileRoutines == RoutineList.Missing ||
            (fileRoutines as? RoutineList.Ok)?.entries?.all { it.sourcesComplete } == true
        val claims = file.claims ?: """{"version":1,"claims":[]}""".takeIf { complete }
        val converted = migrate(
            MigrationInput(
                file.lists, claims, file.routines, file.codes, activeServer = file.activeServer, normalize = file.normalize,
            )
        )
        if (converted !is MigrationResult.Done) return converted

        val mine = (current as? RoutineList.Ok)?.entries.orEmpty()
        val theirs = RoutineStore.distinctIds(
            (RoutineJson.read(converted.values[RoutineStore.KEY]) as? RoutineList.Ok)?.entries.orEmpty(),
        )
        val there = mine.mapNotNull { idOf(it) }.toSet()
        // what the device has stays as it is, only what it does not know is added
        val unknown = theirs.filter { entry -> idOf(entry)?.let { it !in there } ?: (entry !in mine) }
        val added = unknown.filterIsInstance<RoutineEntry.Ready>()
        val unreadable = unknown.filterIsInstance<RoutineEntry.Blocked>()
            .map { MigrationRepair(null, -1, RepairProblem.ROUTINE_UNREADABLE, it.name) }
        val skipped = theirs.mapNotNull { idOf(it) }.filter { it in there }.toSet()
        val starters = mine.map { if (it is RoutineEntry.Ready) it.routine.triggers else startersOf(it as RoutineEntry.Blocked) }
        val used = starters.flatMap { it.orEmpty() }
        // one that cannot be compared may use any starter
        val unknownStarters = starters.any { it == null }
        val arriving = added.map { entry ->
            val r = entry.routine
            // also for one that is off: a single yes would switch it on next to the one that has the starter
            val inUse = r.triggers.any { t ->
                t.enabled && used.any { StarterMatch.collides(t, it, file.normalize) }
            }
            val wasOff = !r.enabled && r.note in OFF_NOTES
            val off = when {
                inUse && wasOff -> r.copy(note = NOTE_OFF_IN_USE)
                inUse && (r.enabled || r.note in LOOK_NOTES) -> r.copy(enabled = false, note = NOTE_STARTER_IN_USE)
                r.enabled && unknownStarters -> r.copy(enabled = false, note = NOTE_UNKNOWN)
                wasOff && unknownStarters -> r.copy(note = NOTE_OFF_UNKNOWN)
                else -> r
            }
            RoutineEntry.Ready(if (needsConfirmation(off)) unconfirmed(off) else off)
        }

        val myCodes = RoutineCodes.read(device.codes)
        val fileCodes = RoutineCodes.read(converted.values[RoutineStore.CODES_KEY]).orEmpty()
        val codes = LinkedHashMap(myCodes.orEmpty())
        // A code only goes to the address it was entered for. The settings of the file replace those of the device, so
        // a code of either side is checked against what will be stored afterwards.
        val before = RoutineServerAddresses.read(device.serverList, device.activeJson)
        val theirAddresses = RoutineServerAddresses.read(file.serverList, file.activeJson)
        val after = RoutineServerAddresses.read(file.serverList ?: device.serverList, file.activeJson ?: device.activeJson)
        fun stays(from: RoutineServerAddresses?, code: RoutineCode) =
            from != null && after != null && from.sameFor(code, after)
        var unreadServers = false
        val arrivingIds = arriving.map { it.routine.id }
        codes.keys.removeAll(arrivingIds.toSet())
        val movedHere = codes.filterValues { actions -> actions.values.any { !stays(before, it) } }.keys.toSet()
        if (movedHere.isNotEmpty()) unreadServers = before == null || after == null
        for (id in movedHere) {
            val kept = codes.getValue(id).filterValues { stays(before, it) }
            if (kept.isEmpty()) codes.remove(id) else codes[id] = kept
        }
        val movedThere = HashSet<String>()
        for (id in arrivingIds) {
            val own = fileCodes[id] ?: continue
            val kept = own.filterValues { stays(theirAddresses, it) }
            if (kept.size != own.size) {
                movedThere += id
                if (theirAddresses == null || after == null) unreadServers = true
            }
            if (kept.isNotEmpty()) codes[id] = kept
        }
        val settingsSame = (file.serverList == null || file.serverList == device.serverList) &&
            (file.activeJson == null || file.activeJson == device.activeJson)
        val kept = RoutineStore.withoutCodes(mine, movedHere)
        val left = if (settingsSame) kept else RoutineStore.offMovedGuarded(kept) { id, name ->
            before != null && after != null && before.same(id, name, after)
        }
        val lostWhy = when {
            movedHere.isEmpty() && movedThere.isEmpty() -> null
            unreadServers -> LostCodes.SERVERS_UNREADABLE
            else -> LostCodes.ADDRESS_CHANGED
        }

        val values = LinkedHashMap<String, String>()
        device.routines?.let { backUp(values, device, RoutineStore.KEY, it) }
        device.codes?.let { backUp(values, device, RoutineStore.CODES_KEY, it) }
        // the lists of the file are not written back, so this keeps what was in them
        for ((kind, raw) in file.lists) backUp(values, device, kind.prefKey, raw)
        if (arriving.isNotEmpty() || movedHere.isNotEmpty() || left != kept) {
            // a routine that lost a code is off and confirms nothing
            values[RoutineStore.KEY] = RoutineJson.write(
                left + RoutineStore.withoutCodes(arriving, movedThere),
                (current as? RoutineList.Ok)?.extra ?: JsonObject(),
            )
        }
        // codes that cannot be read stay as they are
        if (myCodes != null && codes != myCodes) values[RoutineStore.CODES_KEY] = RoutineCodes.write(codes)
        val placements = converted.placements.map { if (it.routineId in skipped) it.copy(how = PlacedAs.SKIPPED) else it }
        val repairs = converted.repairs.filter { repair ->
            repair.problem != RepairProblem.CODE_SERVER_UNKNOWN || placements.none {
                it.how == PlacedAs.SKIPPED && it.kind == repair.kind && it.position == repair.position
            }
        }
        val lost = if (myCodes == null) listOf(MigrationRepair(null, -1, RepairProblem.CODES_UNREADABLE)) else emptyList()
        return converted.copy(
            values = values, remove = emptySet(), runs = emptyMap(), placements = placements,
            repairs = repairs + unreadable + lost, skipped = skipped, lostCodes = lostWhy, guardedOff = left != kept,
        )
    }

    /** True when an import of [routine] may only switch it on after a confirmation. */
    fun needsConfirmation(routine: Routine): Boolean = routine.actions.any { it.exact || it.allowGuarded || it.unconfirmed }

    /** [routine] as an import brings it when the device does not have it: off, and with nothing confirmed. */
    fun unconfirmed(routine: Routine): Routine = routine.copy(
        enabled = false,
        actions = routine.actions.map { if (it.exact || it.allowGuarded) it.copy(unconfirmed = true) else it },
        note = routine.note ?: if (routine.enabled) NOTE_IMPORTED else NOTE_WAS_OFF,
    )

    /** What a stored routine that cannot be read starts on, as far as it can be compared; null when it cannot. */
    fun startersOf(entry: RoutineEntry.Blocked): List<RoutineTrigger>? {
        val root = RoutineJson.parseObject(entry.raw)
        // something that is no object never becomes a routine
            ?: return emptyList<RoutineTrigger>().takeIf { !entry.raw.trimStart().startsWith("{") }
        val array = root.get("when")?.takeIf { it.isJsonArray }?.asJsonArray ?: return null
        return array.map { element ->
            val o = element.takeIf { it.isJsonObject }?.asJsonObject ?: return null
            val kind = TriggerKind.values().firstOrNull { it.name == RoutineJson.stringOrNull(o.get("kind")) } ?: return null
            val source = RoutineJson.stringOrNull(o.get("source")) ?: return null
            RoutineTrigger(
                kind, source, TriggerEvent.FIRE, name = RoutineJson.stringOrNull(o.get("name")),
                data = o.get("data")?.takeIf { it.isJsonObject }?.asJsonObject,
            )
        }
    }

    private fun idOf(entry: RoutineEntry) = when (entry) {
        is RoutineEntry.Ready -> entry.routine.id
        is RoutineEntry.Blocked -> entry.id
    }

    /** A backup is never written over one that holds something else. */
    private fun backUp(values: MutableMap<String, String>, input: MigrationInput, key: String, raw: String) {
        var n = 1
        while (true) {
            val name = RoutineStore.backupKey(key + BACKUP + if (n == 1) "" else "_$n")
            val there = input.backups[name]
            if (there == raw) return
            if (there == null) {
                values[name] = raw
                return
            }
            n++
        }
    }

    private fun read(kind: TriggerKind, raw: String?, repairs: MutableList<MigrationRepair>): List<Entry> {
        if (raw == null || raw.isBlank() || raw.trim() == "null") return emptyList()
        val array = TriggerJson.parseArray(raw)
        if (array == null) {
            repairs += MigrationRepair(kind, -1, RepairProblem.LIST_UNREADABLE)
            return emptyList()
        }
        // the app reads nothing of a list with one bad entry, so none of its entries acts today
        val damaged = TriggerJson.parse(gson, raw, kind.dtoClass) !is TriggerJson.Parsed.Ok
        return array.mapIndexedNotNull { position, element ->
            if (element.isJsonNull) return@mapIndexedNotNull null
            val read = element.takeIf { it.isJsonObject }?.let { asApp(it, kind) }
            if (read == null) {
                repairs += MigrationRepair(kind, position, RepairProblem.ENTRY_UNREADABLE)
                null
            } else Entry(kind, position, element.asJsonObject, read, damaged)
        }
    }

    private fun asApp(element: JsonElement, kind: TriggerKind): JsonObject? = try {
        gson.toJsonTree(gson.fromJson<Any>(element, kind.dtoClass)).asJsonObject
    } catch (e: Exception) {
        null
    }

    /**
     * The starters for one entry as the add flow captured it, one per event, derived as the conversion derives them.
     * Empty when it has no id. [used] are the sources that are taken, which only matters for a voice phrase.
     */
    fun starters(kind: TriggerKind, entry: Any, used: Set<RoutineSource>, normalize: (String?) -> String): List<RoutineTrigger> {
        val raw = gson.toJsonTree(entry).asJsonObject
        val e = Entry(kind, 0, raw, raw, false)
        val source = source(e, normalize, used) ?: return emptyList()
        val data = data(e)
        return events(kind).map { RoutineTrigger(kind, source, it, name = e.name.orEmpty(), data = data) }
    }

    private fun source(e: Entry, normalize: (String?) -> String, claimed: Set<RoutineSource>): String? = when (e.kind) {
        TriggerKind.BEACON -> TriggerRunId.beacon(e.id, int(e.o, "major"), int(e.o, "minor"))
        TriggerKind.GEOFENCE -> int(e.o, "id").toString()
        TriggerKind.SPEECH -> SpeechClaimKey.of(e.id, normalize) {
            claimed.filter { it.kind == TriggerKind.SPEECH.name }.map { it.source }.toSet()
        }
        else -> e.id
    }?.ifEmpty { null }

    /** Marks the entries that lose against another one, by the rules the firing points of [kind] have. */
    private fun settle(kind: TriggerKind, list: List<Entry>, normalize: (String?) -> String, claimed: Set<String>) {
        for (e in list) if (e.source == null) e.lost = NOTE_NO_ID
        when (kind) {
            TriggerKind.NFC, TriggerKind.QR, TriggerKind.WIFI -> lastWins(list) { it.source }
            TriggerKind.BLUETOOTH -> {
                lastWins(list.filter { BluetoothMatch.storedAddress(it.id) != null }) { BluetoothMatch.storedAddress(it.id)!!.lowercase() }
                val named = list.filter { BluetoothMatch.storedAddress(it.id) == null }
                val later = HashSet<String>()
                val ids = HashSet<String>()
                for (e in named.asReversed()) {
                    val keys = listOfNotNull(e.name, e.id).filter { it.isNotEmpty() }
                    if (e.source == null) continue
                    // the second test: two routines on one source would both run
                    if (later.containsAll(keys) || e.source in ids) e.lost = NOTE_DUPLICATE
                    later += keys
                    ids += e.source!!
                }
            }
            TriggerKind.BEACON -> {
                for (e in list) if (e.name.isNullOrEmpty()) e.lost = NOTE_NO_ID
                // grouped before the entries without an id are left out: the first one of a name hides the later ones
                for (group in list.filter { !it.name.isNullOrEmpty() }.groupBy { it.name }.values) {
                    val first = group.first()
                    // the list shows the first one as off, so it arrives off
                    if (first.lost == null && !first.enabled) first.lost = NOTE_BEACON_OFF
                    group.drop(1).forEach { if (it.lost == null) it.lost = NOTE_DUPLICATE }
                }
            }
            TriggerKind.GEOFENCE -> for (group in list.filter { it.source != null }.groupBy { it.source }.values) {
                group.drop(1).forEach { it.lost = NOTE_DUPLICATE }
            }
            TriggerKind.SPEECH -> {
                val held = HashSet<String>()
                val sources = HashSet<String>()
                for (e in list) {
                    if (e.source == null || !e.enabled) continue
                    val keys = listOf(normalize(e.id), normalize(e.name)).filter { it.isNotEmpty() }
                    // another key must not be one a routine already holds
                    val free = (listOf(e.source!!) + keys.filter { it !in claimed }).firstOrNull { it !in sources }
                    if (held.containsAll(keys) || free == null) e.lost = NOTE_DUPLICATE
                    else {
                        if (free != e.source) e.starter = free
                        sources += free
                        held += keys
                    }
                }
            }
        }
    }

    private fun lastWins(list: List<Entry>, key: (Entry) -> String?) {
        val last = list.filter { it.source != null }.associateBy { key(it) }
        for (e in list) if (e.source != null && last[key(e)] !== e) e.lost = NOTE_DUPLICATE
    }

    private fun hasPosition(raw: JsonObject) = raw.get("latLng")?.isJsonObject == true

    /**
     * Whether [routine] does what the entry does. A passcode is never moved into an existing routine: one with a passcode
     * does the same only when [codes], those of the routine, hold it already.
     */
    private fun does(routine: Routine, e: Entry, codes: Map<String, RoutineCode>? = null): Boolean {
        if (e.idx <= 0) return true
        val server = if (routine.activeServer) e.follows
        else routine.serverId?.ifEmpty { null } == e.serverId && routine.serverName?.ifEmpty { null } == e.serverName
        val level = text(e.o, "value")?.ifEmpty { null }
        return server && routine.actions.any {
            it.idx == e.idx && it.isSceneOrGroup == flag(e.o, "isSceneOrGroup") &&
                it.command == RoutineCommand.FOLLOW_TRIGGER && it.levelName == level &&
                (e.password.isEmpty() || codes?.get(it.id)?.code == e.password)
        }
    }

    private fun routine(e: Entry, id: String, note: String?, place: JsonObject?): Routine {
        val source = e.starter ?: e.source
        val on = note == null && source != null
        val actions = if (e.idx <= 0) emptyList() else listOf(
            RoutineAction(
                e.idx, text(e.o, "switchName").orEmpty(), flag(e.o, "isSceneOrGroup"), RoutineCommand.FOLLOW_TRIGGER,
                levelName = text(e.o, "value")?.ifEmpty { null }, exact = true, id = "$id-a",
            )
        )
        val data = data(e, place)
        val triggers = events(e.kind).map {
            RoutineTrigger(e.kind, source ?: "legacy:$id", it, name = e.name.orEmpty(), enabled = source != null, data = data)
        }
        return Routine(
            e.name.orEmpty(), e.serverId, e.serverName, triggers, emptyList(), actions, on && e.enabled, id,
            note = note, activeServer = e.follows,
        )
    }

    private fun events(kind: TriggerKind) = when (kind) {
        TriggerKind.NFC, TriggerKind.QR, TriggerKind.SPEECH -> listOf(TriggerEvent.FIRE)
        TriggerKind.WIFI, TriggerKind.BLUETOOTH -> listOf(TriggerEvent.CONNECT, TriggerEvent.DISCONNECT)
        TriggerKind.BEACON, TriggerKind.GEOFENCE -> listOf(TriggerEvent.ENTER, TriggerEvent.EXIT)
    }

    /** What registering or matching the starter needs, plus the fields of a newer version. */
    private fun data(e: Entry, place: JsonObject? = null): JsonObject? {
        val data = JsonObject()
        fun copy(from: JsonObject, key: String, to: String = key) = from.get(key)?.let { data.add(to, it.deepCopy()) }
        when (e.kind) {
            TriggerKind.NFC, TriggerKind.QR -> Unit
            TriggerKind.WIFI -> copy(e.o, "ssid")
            TriggerKind.BLUETOOTH -> {
                val address = BluetoothMatch.storedAddress(e.id)
                if (address != null) data.addProperty("address", address)
                else {
                    copy(e.o, "id")
                    copy(e.o, "name")
                }
            }
            TriggerKind.BEACON -> {
                copy(e.o, "id", "uuid")
                copy(e.o, "major")
                copy(e.o, "minor")
                copy(e.o, "name", "region")
            }
            TriggerKind.GEOFENCE -> {
                val from = place ?: e.raw
                copy(from, "radius")
                from.get("latLng")?.takeIf { it.isJsonObject }?.asJsonObject?.let {
                    copy(it, "latitude")
                    copy(it, "longitude")
                }
                copy(from, "address")
            }
            TriggerKind.SPEECH -> {
                copy(e.o, "id", "phrase")
                copy(e.o, "name", "alias")
            }
        }
        val known = TriggerJson.knownFields(e.kind.dtoClass)
        val legacy = JsonObject()
        for ((key, value) in e.raw.entrySet()) {
            if (key !in known && !SECRET.containsMatchIn(key)) withoutSecrets(value, e.password)?.let { legacy.add(key, it) }
        }
        if (legacy.size() > 0) data.add("legacy", legacy)
        return data.takeIf { it.size() > 0 }
    }

    private fun withoutSecrets(value: JsonElement, password: String): JsonElement? = when {
        value.isJsonObject -> JsonObject().also { out ->
            for ((key, v) in value.asJsonObject.entrySet()) {
                if (!SECRET.containsMatchIn(key)) withoutSecrets(v, password)?.let { out.add(key, it) }
            }
        }
        value.isJsonArray -> JsonArray().also { out ->
            value.asJsonArray.forEach { v -> withoutSecrets(v, password)?.let { out.add(it) } }
        }
        value.isJsonPrimitive && password.isNotEmpty() && password in value.asString -> null
        else -> value.deepCopy()
    }

    /**
     * The starters of a stored routine with what only the lists know: name, data and whether the entry is on. A starter
     * without an entry is switched off, unless no list is stored at all: then the lists say nothing about it.
     */
    private fun describe(routine: Routine, entries: Map<TriggerKind, List<Entry>>, anyList: Boolean): Routine = routine.copy(
        triggers = routine.triggers.map { t ->
            if (t.data != null || t.name != null) return@map t
            val list = entries.getValue(t.kind).filter { it.source == t.source }
            val winner = list.firstOrNull { it.lost == null && it.enabled } ?: list.firstOrNull { it.lost == null }
                ?: list.firstOrNull { it.lost != NOTE_DUPLICATE }
                ?: list.lastOrNull()
            if (winner == null) {
                if (!anyList) return@map t
                return@map t.copy(enabled = false, data = JsonObject().apply { addProperty("missing", true) })
            }
            // the system keeps the last place registered under an id
            val place = if (t.kind == TriggerKind.GEOFENCE) list.lastOrNull { it.enabled && hasPosition(it.raw) }?.raw else null
            t.copy(
                name = winner.name.orEmpty(), data = data(winner, place),
                enabled = winner.enabled && !winner.damaged && winner.lost == null,
            )
        }
    )

    private fun lastRun(input: MigrationInput, e: Entry): RoutineRunRecord? {
        val key = TriggerRunCodec.key(e.kind, e.source) ?: return null
        val run = TriggerRunCodec.decode(input.runs[key]) ?: return null
        val status = when (run.outcome) {
            TriggerOutcome.SENT -> ActionStatus.SENT
            TriggerOutcome.NOTHING_TO_SEND -> ActionStatus.ALREADY
            TriggerOutcome.FAILED -> ActionStatus.NO_ANSWER
            TriggerOutcome.SERVER_MISSING -> ActionStatus.SERVER_MISSING
            else -> ActionStatus.REFUSED
        }
        return RoutineRunRecord(
            MIGRATED_RUN, run.epochMs, run.event, RunState.DONE,
            if (e.idx > 0) listOf(ActionRecord(status)) else emptyList(),
        )
    }
}
