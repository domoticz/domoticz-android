package nl.hnogames.domoticz.ui.triggers.routine

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.RoutineAction
import nl.hnogames.domoticz.triggers.routine.RoutineCheck
import nl.hnogames.domoticz.triggers.routine.RoutineCommand
import nl.hnogames.domoticz.triggers.routine.RoutineJson

/**
 * A draft as one String, for SavedStateHandle. Unlike [RoutineJson] it reads an incomplete routine. The unknown fields
 * of a row are part of its JSON.
 */
object RoutineDraftJson {
    fun write(d: RoutineDraft): String = JsonObject().apply {
        d.baseline?.let { addProperty("baseline", it) }
        addProperty("id", d.id)
        addProperty("name", d.name)
        d.serverId?.let { addProperty("serverId", it) }
        d.serverName?.let { addProperty("serverName", it) }
        addProperty("enabled", d.enabled)
        add("sources", array(d.sources.map { source(it) }))
        add("checks", array(d.checks.map { check(it) }))
        add("actions", array(d.actions.map { action(it) }))
        add("extra", d.extra)
        add("serverExtra", d.serverExtra)
        addProperty("nextKey", d.nextKey)
        d.note?.let { addProperty("note", it) }
        if (d.activeServer) addProperty("activeServer", true)
        d.removed?.let { removed ->
            add("removed", when (removed) {
                is RemovedRow.Source -> source(removed.row).apply { addProperty("of", "source") }
                is RemovedRow.Check -> check(removed.row).apply { addProperty("of", "check") }
                is RemovedRow.Action -> action(removed.row).apply { addProperty("of", "action") }
            }.apply { addProperty("at", removed.index) })
        }
    }.toString()

    /** Null when [raw] is not a draft. */
    fun read(raw: String?): RoutineDraft? = try {
        val o = JsonParser.parseString(raw!!).asJsonObject
        RoutineDraft(
            o.string("baseline"), o.string("id")!!, o.string("name")!!, o.string("serverId"), o.string("serverName"),
            o.get("enabled").asBoolean,
            o.rows("sources", ::readSource), o.rows("checks", ::readCheck), o.rows("actions", ::readAction),
            o.getAsJsonObject("extra"), o.getAsJsonObject("serverExtra"), o.get("nextKey").asInt,
            o.getAsJsonObject("removed")?.let {
                val at = it.get("at").asInt
                when (it.string("of")) {
                    "source" -> RemovedRow.Source(at, readSource(it))
                    "check" -> RemovedRow.Check(at, readCheck(it))
                    else -> RemovedRow.Action(at, readAction(it))
                }
            },
            o.string("note"), o.has("activeServer"),
        )
    } catch (e: Exception) {
        null
    }

    private fun array(items: List<JsonObject>) = JsonArray().also { a -> items.forEach(a::add) }

    private fun JsonObject.string(name: String): String? = get(name)?.asString

    private fun JsonObject.number(name: String): Double? = get(name)?.asDouble

    private fun <T> JsonObject.rows(name: String, read: (JsonObject) -> T): List<T> =
        getAsJsonArray(name).map { read(it.asJsonObject) }

    private fun source(row: SourceRow) = JsonObject().apply {
        addProperty("key", row.key)
        addProperty("kind", row.kind.name)
        addProperty("source", row.source)
        row.name?.let { addProperty("name", it) }
        if (!row.enabled) addProperty("off", true)
        row.data?.let { add("data", it) }
        add("events", array(row.events.map { e ->
            JsonObject().apply {
                addProperty("event", e.event.name)
                add("extra", e.extra)
            }
        }))
    }

    private fun readSource(o: JsonObject) = SourceRow(
        o.get("key").asInt, TriggerKind.valueOf(o.string("kind")!!), o.string("source")!!,
        o.rows("events") { EventRow(TriggerEvent.valueOf(it.string("event")!!), it.getAsJsonObject("extra")) },
        o.string("name"), !o.has("off"), o.getAsJsonObject("data"),
    )

    // the unknown fields are kept apart from the known ones, so a field left empty is not filled by one of them
    private fun check(row: CheckRow) = JsonObject().apply {
        addProperty("key", row.key)
        add("row", RoutineJson.toJson(row.check))
        add("extra", row.check.extra)
    }

    private fun readCheck(o: JsonObject): CheckRow {
        val c = o.getAsJsonObject("row")
        val extra = o.getAsJsonObject("extra")
        fun int(name: String) = c.get(name).asInt
        val check = when (c.string("type")) {
            "time" -> RoutineCheck.TimeWindow(int("start"), int("end"), extra)
            "weekdays" -> RoutineCheck.Weekdays(c.getAsJsonArray("days").map { it.asInt }.toSet(), extra)
            "night" -> RoutineCheck.Night(int("sunsetOffset"), int("sunriseOffset"), extra)
            else -> RoutineCheck.SensorRange(
                int("idx"), c.string("name")!!, c.string("field")!!, c.number("min"), c.number("max"), int("maxAge"), extra,
            )
        }
        return CheckRow(o.get("key").asInt, check)
    }

    private fun action(row: ActionRow) = JsonObject().apply {
        addProperty("key", row.key)
        add("row", RoutineJson.toJson(row.action))
        add("extra", row.action.extra)
    }

    private fun readAction(o: JsonObject): ActionRow {
        val a = o.getAsJsonObject("row")
        return ActionRow(
            o.get("key").asInt,
            RoutineAction(
                a.get("idx").asInt, a.string("name")!!, a.get("scene").asBoolean,
                RoutineCommand.valueOf(a.string("command")!!), a.number("value"), a.string("color"), a.string("levelName"),
                o.getAsJsonObject("extra"), a.has("exact"), a.string("id"), a.has("allowGuarded"), a.has("unconfirmed"),
            ),
        )
    }
}
