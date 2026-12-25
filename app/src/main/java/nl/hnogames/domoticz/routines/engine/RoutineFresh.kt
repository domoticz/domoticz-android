package nl.hnogames.domoticz.routines.engine

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind

/** A starter that is on, of a routine that is on. [source] is the network, the region or the id of the place. */
internal data class StarterKey(
    val routineId: String,
    val kind: StarterKind,
    val source: String,
    val event: StarterEvent,
    /** What is registered for a beacon: other identifiers are another region. */
    val beacon: BeaconRegistration? = null,
) {
    override fun toString() = "StarterKey($kind, $event)"
}

/** The routines to leave out of the leaving and the joining of one change of network. */
internal data class FreshWifi(val join: Set<String>, val leave: Set<String>)

/**
 * Pure: saving a routine never starts it. A starter that becomes active while what it waits for is already so is noted
 * here, and the report of the phone that would say so again leaves its routine out, once. Kept on this device only.
 *
 * A network: the next check of the network leaves it out, when it comes within [WIFI_LIMIT_MS]; later, as when the
 * permission is granted days after the save, a join is a real one. A beacon: the first detection within
 * [BEACON_SETTLE_MS] of the registration of its region, so that someone who comes home later is still told.
 */
internal object RoutineFresh {
    const val KEY = "routine_fresh_starters"

    /** Two scan cycles of 40 s and a little: a beacon that is in range is found in the first. */
    const val BEACON_SETTLE_MS = 90_000L

    /** The network is checked every minute; this leaves room for a check that is late. */
    const val WIFI_LIMIT_MS = 5 * 60_000L

    /** A region registered again this soon, as after the process died, still has its first report to come. */
    const val BEACON_RESTART_MS = 5 * 60_000L

    /** The starters of [list] that can start something, of the kinds that are [on]. */
    fun active(list: RoutineList, on: (StarterKind) -> Boolean): Set<StarterKey> {
        val routines = (list as? RoutineList.Ok)?.entries.orEmpty()
            .filterIsInstance<RoutineEntry.Ready>().map { it.routine }.filter { it.enabled }
        val keys = LinkedHashSet<StarterKey>()
        for (routine in routines) for (t in routine.starters) {
            if (!t.enabled || !on(t.kind)) continue
            var source = t.source
            var beacon: BeaconRegistration? = null
            if (t.kind == StarterKind.BEACON) {
                beacon = RoutineRegistrations.beacon(t) ?: continue
                source = beacon.region
            }
            keys.add(StarterKey(routine.id, t.kind, source, t.event, beacon))
        }
        return keys
    }

    private data class Note(val routine: String, val source: String, val event: StarterEvent, val since: Long? = null) {
        override fun toString() = "Note($event)"
    }

    private data class Notes(val wifi: List<Note> = emptyList(), val beacon: List<Note> = emptyList())

    private fun read(raw: String?): Notes {
        if (raw == null) return Notes()
        return try {
            val root = JsonParser.parseString(raw).asJsonObject
            fun list(name: String) = root.getAsJsonArray(name)?.map {
                val o = it.asJsonObject
                Note(o.get("routine").asString, o.get("source").asString,
                    StarterEvent.valueOf(o.get("event").asString), o.get("since")?.asLong)
            }.orEmpty()
            Notes(list("wifi"), list("beacon"))
        } catch (e: Exception) {
            Notes()
        }
    }

    private fun write(notes: Notes): String? {
        if (notes.wifi.isEmpty() && notes.beacon.isEmpty()) return null
        fun array(list: List<Note>) = JsonArray().also { array ->
            list.forEach { note ->
                array.add(JsonObject().apply {
                    addProperty("routine", note.routine)
                    addProperty("source", note.source)
                    addProperty("event", note.event.name)
                    note.since?.let { addProperty("since", it) }
                })
            }
        }
        return JsonObject().apply {
            add("wifi", array(notes.wifi))
            add("beacon", array(notes.beacon))
        }.toString()
    }

    /**
     * [raw] with the starters that became active noted; null when nothing is to be kept. [ssid] is the network now, null
     * when it cannot be read. A beacon whose region is [monitored] already is not reported again, so it needs no note.
     */
    fun arm(
        raw: String?, started: Set<StarterKey>, ssid: String?, now: Long,
        monitored: (BeaconRegistration) -> Boolean = { false },
    ): String? {
        val old = read(raw)
        fun has(note: Note, kind: StarterKind) = started.any {
            it.kind == kind && it.routineId == note.routine && it.source == note.source && it.event == note.event
        }
        val wifi = started.filter {
            it.kind == StarterKind.WIFI && when (it.event) {
                // joined already, or that cannot be told
                StarterEvent.CONNECT -> ssid == null || ssid == it.source
                // left already, or that cannot be told
                StarterEvent.DISCONNECT -> ssid == null || ssid != it.source
                else -> false
            }
        }.map { Note(it.routineId, it.source, it.event, now) }
        val beacon = started.filter {
            it.kind == StarterKind.BEACON && it.event == StarterEvent.ENTER && it.beacon != null && !monitored(it.beacon)
        }.map { Note(it.routineId, it.source, it.event) }
        return write(Notes(
            old.wifi.filterNot { has(it, StarterKind.WIFI) } + wifi,
            old.beacon.filterNot { has(it, StarterKind.BEACON) } + beacon,
        ))
    }

    /**
     * What to leave out of a change from [left] (null when none is left) to [ssid], and what to keep: every note of a
     * network is used up by the first check, and one older than [WIFI_LIMIT_MS] leaves nothing out.
     */
    fun wifi(raw: String?, ssid: String, left: String?, now: Long): Pair<FreshWifi, String?> {
        val notes = read(raw)
        val recent = notes.wifi.filter { it.since != null && now - it.since in 0..WIFI_LIMIT_MS }
        fun ids(source: String?, event: StarterEvent) =
            recent.filter { it.source == source && it.event == event }.map { it.routine }.toSet()
        return FreshWifi(ids(ssid, StarterEvent.CONNECT), ids(left, StarterEvent.DISCONNECT)) to
            write(notes.copy(wifi = emptyList()))
    }

    fun hasWifi(raw: String?) = read(raw).wifi.isNotEmpty()

    /**
     * [raw] with the settle time of [region] started at [now], again for one that started less than
     * [BEACON_RESTART_MS] ago and has no report yet; null when nothing changes.
     */
    fun registered(raw: String?, region: String, now: Long): String? {
        val notes = read(raw)
        fun starts(note: Note) =
            note.source == region && (note.since == null || now - note.since in 1..BEACON_RESTART_MS)
        if (notes.beacon.none(::starts)) return null
        return write(notes.copy(beacon = notes.beacon.map { if (starts(it)) it.copy(since = now) else it }))
    }

    /** [raw] without the notes of routines that are not in [routines]; null when nothing is left. */
    fun prune(raw: String?, routines: Set<String>): String? {
        val notes = read(raw)
        val left = Notes(notes.wifi.filter { it.routine in routines }, notes.beacon.filter { it.routine in routines })
        return if (left == notes) raw else write(left)
    }

    /**
     * The routines to leave out of the report of [region] at [now], and what to keep. Null when there is nothing to
     * change. A note without a time is of a region that was registered before, whose report is a real one.
     */
    fun beacon(raw: String?, region: String, event: StarterEvent, now: Long): Pair<Set<String>, String?>? {
        val notes = read(raw)
        val mine = notes.beacon.filter { it.source == region }
        if (mine.isEmpty()) return null
        val skip = mine.filter {
            it.event == event && it.since != null && now - it.since in 0..BEACON_SETTLE_MS
        }.map { it.routine }.toSet()
        return skip to write(notes.copy(beacon = notes.beacon - mine.toSet()))
    }
}
