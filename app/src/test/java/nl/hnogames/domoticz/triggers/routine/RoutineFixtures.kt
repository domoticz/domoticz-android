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

    override fun commit(values: Map<String, String>, removals: Set<String>): Boolean {
        commits += values.keys + removals
        if (fail) return false
        map.keys.removeAll(removals)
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

    /** One entry of the stored server list, as ServerUtil writes it. */
    fun server(url: String = "home.example", id: String = "s1", name: String = "Home", more: Map<String, Any> = emptyMap()) =
        JsonObject().apply {
            addProperty("SERVER_UNIQUE_ID", id)
            addProperty("SERVER_NAME", name)
            addProperty("REMOTE_SERVER_URL", url)
            addProperty("REMOTE_SERVER_PORT", "443")
            addProperty("REMOTE_SERVER_DIRECTORY", "")
            addProperty("REMOTE_SERVER_SECURE", true)
            more.forEach { (key, value) ->
                when (value) {
                    is Boolean -> addProperty(key, value)
                    is List<*> -> add(key, JsonArray().apply { value.forEach { add(it.toString()) } })
                    else -> addProperty(key, value.toString())
                }
            }
        }.toString()

    fun servers(vararg entries: String = arrayOf(server())) = entries.joinToString(",", "[", "]")

    fun json(routine: Routine = routine()): JsonObject = RoutineJson.toJson(routine)

    fun file(vararg entries: Any): String = JsonObject().apply {
        addProperty("version", 1)
        add("routines", JsonArray().apply { entries.forEach { add(JsonParser.parseString(it.toString())) } })
    }.toString()
}
