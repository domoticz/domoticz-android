package nl.hnogames.domoticz.triggers.routine

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind

/** A starter that is on, of a routine that is on. [source] is the network, the region or the id of the place. */
internal data class StarterKey(
    val routineId: String,
    val kind: TriggerKind,
    val source: String,
    val event: TriggerEvent,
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
 * A network: the next check of the network leaves it out. A beacon: the first detection within [BEACON_SETTLE_MS] of the
 * registration of its region, so that someone who comes home later is still told.
 */
internal object RoutineFresh {
    const val KEY = "routine_fresh_starters"

    /** Two scan cycles of 40 s and a little: a beacon that is in range is found in the first. */
    const val BEACON_SETTLE_MS = 90_000L

    /** The starters of [list] that can start something, of the kinds that are [on]. */
    fun active(list: RoutineList, on: (TriggerKind) -> Boolean): Set<StarterKey> {
        val routines = (list as? RoutineList.Ok)?.entries.orEmpty()
            .filterIsInstance<RoutineEntry.Ready>().map { it.routine }.filter { it.enabled }
        val keys = LinkedHashSet<StarterKey>()
        for (routine in routines) for (t in routine.triggers) {
            if (!t.enabled || !on(t.kind)) continue
            var source = t.source
            var beacon: BeaconRegistration? = null
            if (t.kind == TriggerKind.BEACON) {
                beacon = RoutineRegistrations.beacon(t) ?: continue
                source = beacon.region
            }
            keys.add(StarterKey(routine.id, t.kind, source, t.event, beacon))
        }
        return keys
    }

    private data class Note(val routine: String, val source: String, val event: TriggerEvent, val since: Long? = null) {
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
                    TriggerEvent.valueOf(o.get("event").asString), o.get("since")?.asLong)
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
        raw: String?, started: Set<StarterKey>, ssid: String?,
        monitored: (BeaconRegistration) -> Boolean = { false },
    ): String? {
        val old = read(raw)
        fun has(note: Note, kind: TriggerKind) = started.any {
            it.kind == kind && it.routineId == note.routine && it.source == note.source && it.event == note.event
        }
        val wifi = started.filter {
            it.kind == TriggerKind.WIFI && when (it.event) {
                // joined already, or that cannot be told
                TriggerEvent.CONNECT -> ssid == null || ssid == it.source
                // left already
                TriggerEvent.DISCONNECT -> ssid != null && ssid != it.source
                else -> false
            }
        }.map { Note(it.routineId, it.source, it.event) }
        val beacon = started.filter {
            it.kind == TriggerKind.BEACON && it.event == TriggerEvent.ENTER && it.beacon != null && !monitored(it.beacon)
        }.map { Note(it.routineId, it.source, it.event) }
        return write(Notes(
            old.wifi.filterNot { has(it, TriggerKind.WIFI) } + wifi,
            old.beacon.filterNot { has(it, TriggerKind.BEACON) } + beacon,
        ))
    }

    /**
     * What to leave out of a change from [left] (null when none is left) to [ssid], and what to keep: every note of a
     * network is used up by the first check.
     */
    fun wifi(raw: String?, ssid: String, left: String?): Pair<FreshWifi, String?> {
        val notes = read(raw)
        fun ids(source: String?, event: TriggerEvent) =
            notes.wifi.filter { it.source == source && it.event == event }.map { it.routine }.toSet()
        return FreshWifi(ids(ssid, TriggerEvent.CONNECT), ids(left, TriggerEvent.DISCONNECT)) to
            write(notes.copy(wifi = emptyList()))
    }

    fun hasWifi(raw: String?) = read(raw).wifi.isNotEmpty()

    /** [raw] with the settle time of [region] started at [now]; null when nothing changes. */
    fun registered(raw: String?, region: String, now: Long): String? {
        val notes = read(raw)
        if (notes.beacon.none { it.source == region && it.since == null }) return null
        return write(notes.copy(beacon = notes.beacon.map {
            if (it.source == region && it.since == null) it.copy(since = now) else it
        }))
    }

    /**
     * The routines to leave out of the report of [region] at [now], and what to keep. Null when there is nothing to
     * change. A note without a time is of a region that was registered before, whose report is a real one.
     */
    fun beacon(raw: String?, region: String, event: TriggerEvent, now: Long): Pair<Set<String>, String?>? {
        val notes = read(raw)
        val mine = notes.beacon.filter { it.source == region }
        if (mine.isEmpty()) return null
        val skip = mine.filter {
            it.event == event && it.since != null && now - it.since in 0..BEACON_SETTLE_MS
        }.map { it.routine }.toSet()
        return skip to write(notes.copy(beacon = notes.beacon - mine.toSet()))
    }
}
