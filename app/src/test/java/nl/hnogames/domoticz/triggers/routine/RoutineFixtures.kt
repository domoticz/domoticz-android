package nl.hnogames.domoticz.triggers.routine

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind

class FakeRoutinePrefs : RoutinePrefs {
    val map = HashMap<String, String>()
    val commits = mutableListOf<Set<String>>()
    var fail = false

    override fun getString(key: String): String? = map[key]

    override fun commit(values: Map<String, String>): Boolean {
        commits += values.keys.toSet()
        if (fail) return false
        map.putAll(values)
        return true
    }
}

object RoutineFixtures {
    fun routine(id: String = "r1", vararg sources: String = arrayOf("tag-a")) = Routine(
        name = "Evening",
        serverId = "s1",
        serverName = "Home",
        triggers = sources.map { RoutineTrigger(TriggerKind.NFC, it, TriggerEvent.FIRE) },
        checks = emptyList(),
        actions = listOf(RoutineAction(5, "Lamp", false, RoutineCommand.ON)),
        id = id,
    )

    fun json(routine: Routine = routine()): JsonObject = RoutineJson.toJson(routine)

    fun file(vararg entries: Any): String = JsonObject().apply {
        addProperty("version", 1)
        add("routines", JsonArray().apply { entries.forEach { add(JsonParser.parseString(it.toString())) } })
    }.toString()
}
