package nl.hnogames.domoticz.routines.engine

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind
import java.io.StringReader

/** Why a stored routine cannot run. */
enum class RoutineProblem { DAMAGED, NEEDS_NEWER_VERSION }

/** One stored routine. */
sealed class RoutineEntry {
    /** The sources this entry names, as far as they can be read. */
    abstract val sources: List<RoutineSource>

    /** False when the entry may name sources that are not in [sources]. */
    abstract val sourcesComplete: Boolean

    data class Ready(val routine: Routine) : RoutineEntry() {
        override val sources get() = routine.starters.map { RoutineSource(it.kind.name, it.source) }
        override val sourcesComplete get() = true
        override fun toString() = "Ready($routine)"
    }

    /** Never runnable; [raw] is written back as it is. */
    data class Blocked(
        val raw: String,
        val problem: RoutineProblem,
        val id: String?,
        val name: String?,
        override val sources: List<RoutineSource>,
        override val sourcesComplete: Boolean,
    ) : RoutineEntry() {
        override fun toString() = "Blocked($problem)"
    }

    val runnable: Boolean get() = this is Ready && routine.enabled
}

/** The stored value of the routines key. */
sealed class RoutineList {
    object Missing : RoutineList()

    /** Present but not a routine list. [newer]: written by a newer version, so it is not to be overwritten. */
    data class Unreadable(val newer: Boolean) : RoutineList()

    /** [newer]: the file is of a newer version; every entry is blocked and nothing may be written. */
    data class Ok(val entries: List<RoutineEntry>, val newer: Boolean, val extra: JsonObject) : RoutineList() {
        override fun toString() = "Ok(${entries.size}, newer=$newer)"
    }
}

/**
 * Tolerant reading and writing of the routines, one routine at a time. Nothing here throws on bad input.
 *
 * Unknown fields are kept and otherwise ignored, so any new field that narrows a check or an action must bump
 * [VERSION] as the routine's schema: an older version would else run the routine without it.
 *
 * Schema 1 is what is written while no field of schema 2 is used ([Routine.usesSchema2]). A list holding a schema 2
 * routine is written as version 2, so a version that only knows schema 1 sees the whole list as newer. Schema 2
 * routines can be parsed ([parseSchema2]) but not run yet, so [readEntry] blocks them.
 */
object RoutineJson {
    /** The highest list version and routine schema that is read. */
    const val VERSION = 2
    private const val BASE_VERSION = 1

    private const val VERSION_KEY = "version"
    private const val ROUTINES = "routines"
    private const val SCHEMA = "schema"

    /** Deeper input is not read: handling it recurses and could overflow the stack. */
    private const val MAX_DEPTH = 64

    private val routineKeys = setOf(SCHEMA, "id", "name", "enabled", "server", "when", "checks", "actions")
    private val serverKeys = setOf("id", "name")
    private val starterKeys = setOf("kind", "source", "event")
    private val actionKeys = setOf("idx", "name", "scene", "command", "value", "color", "levelName")

    private val routineKeys2 = routineKeys + "note"
    private val serverKeys2 = serverKeys + "active"
    private val starterKeysSchema2 = setOf("kind", "source", "events", "name", "enabled", "data")
    private val actionKeys2 = actionKeys + setOf("exact", "id", "allowGuarded", "unconfirmed")

    private class Damaged : Exception()
    private class Newer : Exception()

    fun read(raw: String?): RoutineList {
        if (raw == null) return RoutineList.Missing
        val root = parseObject(raw) ?: return RoutineList.Unreadable(false)
        val version = intOrNull(root.get(VERSION_KEY))?.takeIf { it >= 1 } ?: return RoutineList.Unreadable(false)
        val newer = version > VERSION
        val array = root.get(ROUTINES)?.takeIf { it.isJsonArray }?.asJsonArray ?: return RoutineList.Unreadable(newer)
        val entries = array.map { if (newer) blocked(it, RoutineProblem.NEEDS_NEWER_VERSION, false) else readEntry(it) }
        return RoutineList.Ok(entries, newer, without(root, setOf(VERSION_KEY, ROUTINES)))
    }

    fun write(entries: List<RoutineEntry>, extra: JsonObject = JsonObject()): String {
        val root = extra.deepCopy()
        root.addProperty(VERSION_KEY, if (entries.any { isSchema2(it) }) VERSION else BASE_VERSION)
        val array = JsonArray()
        for (entry in entries) array.add(
            when (entry) {
                is RoutineEntry.Ready -> toJson(entry.routine)
                is RoutineEntry.Blocked -> JsonParser.parseString(entry.raw)
            }
        )
        root.add(ROUTINES, array)
        return root.toString()
    }

    fun readEntry(element: JsonElement): RoutineEntry {
        val obj = if (element.isJsonObject) element.asJsonObject else return blocked(element, RoutineProblem.DAMAGED, false)
        val schema = intOrNull(obj.get(SCHEMA))
        if (schema == VERSION) {
            // never trusted to name all its sources: the layout may hold more than is read here
            return try {
                RoutineEntry.Ready(readRoutine2(obj))
            } catch (e: Newer) {
                blocked(element, RoutineProblem.NEEDS_NEWER_VERSION, false)
            } catch (e: Exception) {
                blocked(element, RoutineProblem.DAMAGED, false)
            }
        }
        if (schema != null && schema > VERSION) return blocked(element, RoutineProblem.NEEDS_NEWER_VERSION, false)
        return try {
            if (schema != BASE_VERSION) throw Damaged()
            RoutineEntry.Ready(readRoutine(obj))
        } catch (e: Newer) {
            blocked(element, RoutineProblem.NEEDS_NEWER_VERSION, true)
        } catch (e: Exception) {
            blocked(element, RoutineProblem.DAMAGED, true)
        }
    }

    private fun isSchema2(entry: RoutineEntry): Boolean = when (entry) {
        is RoutineEntry.Ready -> entry.routine.usesSchema2
        is RoutineEntry.Blocked -> parseObject(entry.raw)?.let { intOrNull(it.get(SCHEMA)) } == VERSION
    }

    /** A schema 2 routine, or null when [o] is not one this version can read completely. */
    internal fun parseSchema2(o: JsonObject): Routine? = try {
        if (intOrNull(o.get(SCHEMA)) != VERSION) null else readRoutine2(o)
    } catch (e: Exception) {
        null
    }

    private fun readRoutine2(o: JsonObject): Routine {
        val server = obj(o.get("server"))
        val active = server.has("active") && boolean(server, "active")
        val serverId = optionalString(server, "id")
        val serverName = optionalString(server, "name")
        val named = !serverId.isNullOrEmpty() || !serverName.isNullOrEmpty()
        if (active == named) throw Damaged()
        val starters = array(o, "when").flatMap { readStartersSchema2(obj(it)) }
        val checks = array(o, "checks").map { readCheck(obj(it)) }
        val actions = array(o, "actions").map { element ->
            val action = obj(element)
            readAction(action).copy(
                extra = without(action, actionKeys2), exact = action.has("exact") && boolean(action, "exact"),
                id = if (action.has("id")) nonEmpty(action, "id") else null,
                allowGuarded = action.has("allowGuarded") && boolean(action, "allowGuarded"),
                unconfirmed = action.has("unconfirmed") && boolean(action, "unconfirmed"),
            )
        }
        val ids = actions.mapNotNull { it.id }
        if (ids.size != ids.toSet().size) throw Damaged()
        if (starters.isEmpty() || actions.size > Routine.MAX_ACTIONS) throw Damaged()
        return Routine(
            string(o, "name"), serverId, serverName, starters, checks, actions, boolean(o, "enabled"), nonEmpty(o, "id"),
            without(o, routineKeys2), without(server, serverKeys2), optionalString(o, "note"), active
        )
    }

    /** One stored starter lists its events; each becomes a RoutineStarter. */
    private fun readStartersSchema2(o: JsonObject): List<RoutineStarter> {
        val kind = known(StarterKind.values(), string(o, "kind"))
        val source = nonEmpty(o, "source")
        val name = optionalString(o, "name")
        val enabled = boolean(o, "enabled")
        val data = if (o.has("data")) obj(o.get("data")) else null
        val extra = without(o, starterKeysSchema2)
        val events = array(o, "events")
        if (events.isEmpty()) throw Damaged()
        return events.map {
            val event = known(StarterEvent.values(), stringOrNull(it) ?: throw Damaged())
            if (!fits(kind, event)) throw Damaged()
            RoutineStarter(kind, source, event, extra, name, enabled, data)
        }
    }

    private fun fits(kind: StarterKind, event: StarterEvent): Boolean = when (kind) {
        StarterKind.NFC, StarterKind.QR, StarterKind.SPEECH -> event == StarterEvent.FIRE
        StarterKind.GEOFENCE, StarterKind.BEACON -> event == StarterEvent.ENTER || event == StarterEvent.EXIT
        StarterKind.WIFI, StarterKind.BLUETOOTH -> event == StarterEvent.CONNECT || event == StarterEvent.DISCONNECT
    }

    /** [readSources]: false when the entry's layout is not known to be ours, so its sources may be incomplete. */
    private fun blocked(element: JsonElement, problem: RoutineProblem, readSources: Boolean): RoutineEntry.Blocked {
        val obj = if (element.isJsonObject) element.asJsonObject else null
        val starters = obj?.get("when")?.takeIf { it.isJsonArray }?.asJsonArray
        val sources = starters?.mapNotNull { sourceOf(it) }.orEmpty()
        val complete = readSources && starters != null && sources.isNotEmpty() && sources.size == starters.size()
        return RoutineEntry.Blocked(
            element.toString(), problem, stringOrNull(obj?.get("id")), stringOrNull(obj?.get("name")), sources, complete
        )
    }

    private fun sourceOf(element: JsonElement): RoutineSource? {
        if (!element.isJsonObject) return null
        val kind = stringOrNull(element.asJsonObject.get("kind")) ?: return null
        val source = stringOrNull(element.asJsonObject.get("source")) ?: return null
        return RoutineSource(kind, source)
    }

    private fun readRoutine(o: JsonObject): Routine {
        val server = obj(o.get("server"))
        val serverId = optionalString(server, "id")
        val serverName = optionalString(server, "name")
        if (serverId.isNullOrEmpty() && serverName.isNullOrEmpty()) throw Damaged()
        val starters = array(o, "when").map { readStarter(obj(it)) }
        val checks = array(o, "checks").map { readCheck(obj(it)) }
        val actions = array(o, "actions").map { readAction(obj(it)) }
        if (starters.isEmpty() || actions.isEmpty() || actions.size > Routine.MAX_ACTIONS) throw Damaged()
        val enabled = o.get("enabled")
        if (enabled == null || !enabled.isJsonPrimitive || !enabled.asJsonPrimitive.isBoolean) throw Damaged()
        return Routine(
            string(o, "name"), serverId, serverName, starters, checks, actions, enabled.asBoolean, nonEmpty(o, "id"),
            without(o, routineKeys), without(server, serverKeys)
        )
    }

    private fun readStarter(o: JsonObject): RoutineStarter {
        val kind = known(StarterKind.values(), string(o, "kind"))
        val event = known(StarterEvent.values(), string(o, "event"))
        if (!fits(kind, event)) throw Damaged()
        return RoutineStarter(kind, nonEmpty(o, "source"), event, without(o, starterKeys))
    }

    private fun readCheck(o: JsonObject): RoutineCheck = when (string(o, "type")) {
        "time" -> {
            val start = int(o, "start", 0..1439)
            val end = int(o, "end", 0..1439)
            if (start == end) throw Damaged()
            RoutineCheck.TimeWindow(start, end, without(o, setOf("type", "start", "end")))
        }
        "weekdays" -> {
            val days = array(o, "days").map { intOrNull(it)?.takeIf { d -> d in 1..7 } ?: throw Damaged() }
            if (days.isEmpty()) throw Damaged()
            RoutineCheck.Weekdays(days.toSet(), without(o, setOf("type", "days")))
        }
        "night" -> RoutineCheck.Night(
            int(o, "sunsetOffset", -720..720), int(o, "sunriseOffset", -720..720),
            without(o, setOf("type", "sunsetOffset", "sunriseOffset"))
        )
        "sensor" -> {
            val min = optionalNumber(o, "min")
            val max = optionalNumber(o, "max")
            if ((min == null && max == null) || (min != null && max != null && min > max)) throw Damaged()
            val maxAge = if (o.has("maxAge")) int(o, "maxAge", 1..Int.MAX_VALUE) else RoutineCheck.SensorRange.DEFAULT_MAX_AGE_SECONDS
            RoutineCheck.SensorRange(
                int(o, "idx", 1..Int.MAX_VALUE), string(o, "name"), nonEmpty(o, "field"), min, max, maxAge,
                without(o, setOf("type", "idx", "name", "field", "min", "max", "maxAge"))
            )
        }
        else -> throw Newer()
    }

    private fun readAction(o: JsonObject): RoutineAction {
        val command = known(RoutineCommand.values(), string(o, "command"))
        val scene = o.get("scene")
        if (scene == null || !scene.isJsonPrimitive || !scene.asJsonPrimitive.isBoolean) throw Damaged()
        val value = optionalNumber(o, "value")
        val color = optionalString(o, "color")
        val levelName = if (o.has("levelName")) nonEmpty(o, "levelName") else null
        val fits = when (command) {
            RoutineCommand.ON, RoutineCommand.OFF, RoutineCommand.TOGGLE, RoutineCommand.FOLLOW_TRIGGER -> true
            RoutineCommand.LEVEL -> !scene.asBoolean && value != null && value % 1.0 == 0.0 && value in 0.0..100.0
            RoutineCommand.SELECTOR_LEVEL ->
                !scene.asBoolean && value != null && value % 1.0 == 0.0 && value >= 0.0 && levelName != null
            RoutineCommand.SETPOINT -> !scene.asBoolean && value != null
            RoutineCommand.COLOR -> !scene.asBoolean && !color.isNullOrEmpty()
        }
        if (!fits) throw Damaged()
        return RoutineAction(
            int(o, "idx", 1..Int.MAX_VALUE), string(o, "name"), scene.asBoolean, command, value, color, levelName, without(o, actionKeys)
        )
    }

    fun toJson(r: Routine): JsonObject = if (r.usesSchema2) toJson2(r) else r.extra.deepCopy().apply {
        addProperty(SCHEMA, BASE_VERSION)
        addProperty("id", r.id)
        addProperty("name", r.name)
        addProperty("enabled", r.enabled)
        add("server", r.serverExtra.deepCopy().apply {
            r.serverId?.let { addProperty("id", it) }
            r.serverName?.let { addProperty("name", it) }
        })
        add("when", arrayOf(r.starters) { t ->
            t.extra.deepCopy().apply {
                addProperty("kind", t.kind.name)
                addProperty("source", t.source)
                addProperty("event", t.event.name)
            }
        })
        add("checks", arrayOf(r.checks, ::toJson))
        add("actions", arrayOf(r.actions, ::toJson))
    }

    private fun toJson2(r: Routine): JsonObject = without(r.extra, routineKeys2).apply {
        addProperty(SCHEMA, VERSION)
        addProperty("id", r.id)
        addProperty("name", r.name)
        addProperty("enabled", r.enabled)
        r.note?.let { addProperty("note", it) }
        add("server", without(r.serverExtra, serverKeys2).apply {
            if (r.activeServer) addProperty("active", true)
            r.serverId?.let { addProperty("id", it) }
            r.serverName?.let { addProperty("name", it) }
        })
        // neighbouring starters that differ in the event only are one starter
        val starters = ArrayList<MutableList<RoutineStarter>>()
        for (t in r.starters) {
            val last = starters.lastOrNull()
            if (last != null && last[0].copy(event = t.event) == t) last.add(t) else starters.add(mutableListOf(t))
        }
        add("when", arrayOf(starters) { events ->
            val t = events[0]
            without(t.extra, starterKeysSchema2).apply {
                addProperty("kind", t.kind.name)
                addProperty("source", t.source)
                add("events", arrayOf(events) { JsonPrimitive(it.event.name) })
                t.name?.let { addProperty("name", it) }
                addProperty("enabled", t.enabled)
                t.data?.let { add("data", it.deepCopy()) }
            }
        })
        add("checks", arrayOf(r.checks, ::toJson))
        add("actions", arrayOf(r.actions) { toJson(it.copy(extra = without(it.extra, actionKeys2))) })
    }

    internal fun toJson(a: RoutineAction): JsonObject = a.extra.deepCopy().apply {
        addProperty("idx", a.idx)
        addProperty("name", a.name)
        addProperty("scene", a.isSceneOrGroup)
        addProperty("command", a.command.name)
        a.value?.let { add("value", number(it)) }
        a.color?.let { addProperty("color", it) }
        a.levelName?.let { addProperty("levelName", it) }
        if (a.exact) addProperty("exact", true)
        a.id?.let { addProperty("id", it) }
        if (a.allowGuarded) addProperty("allowGuarded", true)
        if (a.unconfirmed) addProperty("unconfirmed", true)
    }

    internal fun toJson(c: RoutineCheck): JsonObject = c.extra.deepCopy().apply {
        when (c) {
            is RoutineCheck.TimeWindow -> {
                addProperty("type", "time")
                addProperty("start", c.startMinute)
                addProperty("end", c.endMinute)
            }
            is RoutineCheck.Weekdays -> {
                addProperty("type", "weekdays")
                add("days", arrayOf(c.days.sorted()) { JsonPrimitive(it) })
            }
            is RoutineCheck.Night -> {
                addProperty("type", "night")
                addProperty("sunsetOffset", c.sunsetOffsetMin)
                addProperty("sunriseOffset", c.sunriseOffsetMin)
            }
            is RoutineCheck.SensorRange -> {
                addProperty("type", "sensor")
                addProperty("idx", c.idx)
                addProperty("name", c.name)
                addProperty("field", c.field)
                c.min?.let { add("min", number(it)) }
                c.max?.let { add("max", number(it)) }
                addProperty("maxAge", c.maxAgeSeconds)
            }
        }
    }

    private fun number(v: Double) = JsonPrimitive(v)

    private fun <T> arrayOf(items: List<T>, map: (T) -> JsonElement): JsonArray =
        JsonArray().also { a -> items.forEach { a.add(map(it)) } }

    internal fun parseObject(raw: String): JsonObject? = try {
        if (tooDeep(raw)) null else JsonParser.parseString(raw).takeIf { it.isJsonObject }?.asJsonObject
    } catch (e: Exception) {
        null
    }

    /** Walks the tokens without recursion, with the same leniency as the parser. */
    private fun tooDeep(raw: String): Boolean {
        val reader = JsonReader(StringReader(raw))
        reader.isLenient = true
        var depth = 0
        while (true) {
            when (reader.peek()) {
                JsonToken.BEGIN_ARRAY -> { reader.beginArray(); depth++ }
                JsonToken.BEGIN_OBJECT -> { reader.beginObject(); depth++ }
                JsonToken.END_ARRAY -> { reader.endArray(); depth-- }
                JsonToken.END_OBJECT -> { reader.endObject(); depth-- }
                JsonToken.NAME -> reader.nextName()
                JsonToken.END_DOCUMENT -> return false
                else -> reader.skipValue()
            }
            if (depth > MAX_DEPTH) return true
        }
    }

    internal fun without(o: JsonObject, keys: Set<String>): JsonObject =
        JsonObject().also { out -> for ((k, v) in o.entrySet()) if (k !in keys) out.add(k, v) }

    internal fun stringOrNull(e: JsonElement?): String? =
        if (e != null && e.isJsonPrimitive && e.asJsonPrimitive.isString) e.asString else null

    /** A finite number; null for anything else, including infinity and NaN. */
    private fun numberOrNull(e: JsonElement?): Double? =
        if (e != null && e.isJsonPrimitive && e.asJsonPrimitive.isNumber) e.asDouble.takeIf { !it.isNaN() && !it.isInfinite() }
        else null

    internal fun intOrNull(e: JsonElement?): Int? =
        numberOrNull(e)?.takeIf { it % 1.0 == 0.0 && it >= Int.MIN_VALUE && it <= Int.MAX_VALUE }?.toInt()

    private fun <E : Enum<E>> known(values: Array<E>, name: String): E = values.firstOrNull { it.name == name } ?: throw Newer()

    private fun obj(e: JsonElement?): JsonObject = e?.takeIf { it.isJsonObject }?.asJsonObject ?: throw Damaged()

    private fun array(o: JsonObject, key: String): List<JsonElement> =
        o.get(key)?.takeIf { it.isJsonArray }?.asJsonArray?.toList() ?: throw Damaged()

    private fun boolean(o: JsonObject, key: String): Boolean =
        o.get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean ?: throw Damaged()

    private fun string(o: JsonObject, key: String): String = stringOrNull(o.get(key)) ?: throw Damaged()

    private fun nonEmpty(o: JsonObject, key: String): String = string(o, key).ifEmpty { throw Damaged() }

    private fun optionalString(o: JsonObject, key: String): String? = if (o.has(key)) string(o, key) else null

    private fun optionalNumber(o: JsonObject, key: String): Double? =
        if (o.has(key)) numberOrNull(o.get(key)) ?: throw Damaged() else null

    private fun int(o: JsonObject, key: String, range: IntRange): Int =
        intOrNull(o.get(key))?.takeIf { it in range } ?: throw Damaged()
}
