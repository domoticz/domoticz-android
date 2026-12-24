package nl.hnogames.domoticz.triggers.routine

import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** The passcode of one action and what it was entered for. */
internal data class RoutineCode(
    val idx: Int,
    val isSceneOrGroup: Boolean,
    val serverId: String?,
    val serverName: String?,
    val code: String,
) {
    /** A code is only sent to the device and server it was stored for. */
    fun fits(routine: Routine, action: RoutineAction) = idx == action.idx && isSceneOrGroup == action.isSceneOrGroup &&
        serverId == routine.serverId && serverName == routine.serverName

    override fun toString() = "RoutineCode"
}

/** Routine id, then action id. */
internal typealias RoutineCodeMap = Map<String, Map<String, RoutineCode>>

/**
 * The passcodes of routine actions, plain text as trigger passwords are, under their own key so that a routine, its
 * baseline, a draft or a log never holds one.
 */
internal object RoutineCodes {
    private const val VERSION = 1

    /** Null when the value is there but cannot be read, or is of a newer version. */
    fun read(raw: String?): RoutineCodeMap? {
        if (raw == null) return emptyMap()
        return try {
            val root = JsonParser.parseString(raw).asJsonObject
            if (root.get("version").asInt != VERSION) return null
            root.getAsJsonObject("routines").entrySet().associate { (routine, actions) ->
                routine to actions.asJsonObject.entrySet().associate { (action, value) ->
                    val o = value.asJsonObject
                    action to RoutineCode(
                        o.get("idx").asInt, o.get("scene").asBoolean, o.get("server")?.asString,
                        o.get("serverName")?.asString, o.get("code").asString,
                    )
                }
            }
        } catch (e: Exception) {
            null
        }
    }

    fun isNewer(raw: String?): Boolean =
        raw != null && runCatching { JsonParser.parseString(raw).asJsonObject.get("version").asInt > VERSION }.getOrDefault(false)

    fun write(codes: RoutineCodeMap): String {
        val routines = JsonObject()
        for ((routine, actions) in codes) {
            if (actions.isEmpty()) continue
            val of = JsonObject()
            for ((action, c) in actions) of.add(action, JsonObject().apply {
                addProperty("idx", c.idx)
                addProperty("scene", c.isSceneOrGroup)
                c.serverId?.let { addProperty("server", it) }
                c.serverName?.let { addProperty("serverName", it) }
                addProperty("code", c.code)
            })
            routines.add(routine, of)
        }
        return JsonObject().apply {
            addProperty("version", VERSION)
            add("routines", routines)
        }.toString()
    }

    /** Drops the codes of actions that a readable routine in [entries] no longer has, or has for another device. */
    fun prune(codes: RoutineCodeMap, entries: List<RoutineEntry>): RoutineCodeMap {
        val routines = entries.filterIsInstance<RoutineEntry.Ready>().associate { it.routine.id to it.routine }
        return codes.mapValues { (id, actions) ->
            val routine = routines[id] ?: return@mapValues actions
            actions.filter { (actionId, code) -> routine.actions.any { it.id == actionId && code.fits(routine, it) } }
        }.filterValues { it.isNotEmpty() }
    }
}
