package nl.hnogames.domoticz.routines.engine

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import nl.hnogames.domoticz.routines.RunOutcome

/** The passcode of one action and what it was entered for. */
internal data class RoutineCode(
    val idx: Int,
    val isSceneOrGroup: Boolean,
    val serverId: String?,
    val serverName: String?,
    val code: String,
) {
    private fun sameDevice(action: RoutineAction) = idx == action.idx && isSceneOrGroup == action.isSceneOrGroup

    /**
     * Whether the code is kept with this action. A routine of the active server names none, so there the server of the
     * code is only checked when it is sent ([lookup]).
     */
    fun fits(routine: Routine, action: RoutineAction) = sameDevice(action) &&
        (routine.activeServer || serverId == routine.serverId && serverName == routine.serverName)

    /**
     * The code for a send of [action] to the server [toId] / [toName], which [toOld] knows by its former id. A code is only
     * sent to the server it was stored for.
     */
    fun lookup(routine: Routine, action: RoutineAction, toId: String?, toName: String?, toOld: OldPin? = null): CodeLookup = when {
        !fits(routine, action) -> CodeLookup.None
        !routine.activeServer -> CodeLookup.Send(code)
        serverId.isNullOrEmpty() && serverName.isNullOrEmpty() -> CodeLookup.WrongServer
        // a server without a stored id is known by its name; the app makes up an id for it when it sends
        serverName == toName && (serverId.isNullOrEmpty() || serverId == toId) -> CodeLookup.Send(code)
        toOld?.means(serverId, serverName) == true -> CodeLookup.Send(code)
        else -> CodeLookup.WrongServer
    }

    override fun toString() = "RoutineCode"
}

/** What there is to send with an action. */
internal sealed class CodeLookup {
    object None : CodeLookup()

    data class Send(val code: String) : CodeLookup() {
        override fun toString() = "Send"
    }

    /** A code is stored, but for another server or for one that is not known: nothing may be sent. */
    object WrongServer : CodeLookup()
}

/** Where one action goes and with which code, or why it is not sent. */
internal sealed class SendGate {
    data class Go(val serverId: String?, val serverName: String?, val code: String?) : SendGate() {
        override fun toString() = "Go"
    }

    data class Stop(val answer: ActionAnswer) : SendGate()

    companion object {
        /**
         * [pinned] is the id and name of the server a routine of the active server is held to for its whole run, null when
         * there is none. A routine that names its server goes there.
         */
        fun of(routine: Routine, pinned: Pair<String?, String?>?, code: (String?, String?) -> CodeLookup): SendGate {
            if (routine.activeServer && pinned == null) {
                return Stop(ActionAnswer(RunOutcome.SERVER_MISSING, planned = false))
            }
            val serverId = if (routine.activeServer) pinned?.first else routine.serverId
            val serverName = if (routine.activeServer) pinned?.second else routine.serverName
            return when (val found = code(serverId, serverName)) {
                is CodeLookup.Send -> Go(serverId, serverName, found.code)
                CodeLookup.None -> Go(serverId, serverName, null)
                CodeLookup.WrongServer ->
                    Stop(ActionAnswer(RunOutcome.REFUSED, refusal = RoutineRefusal.CODE_SERVER, planned = false))
            }
        }
    }
}

/** Asks [get] once and keeps the answer, also when that is null. */
internal class Pinned<T : Any> {
    private var asked = false
    private var value: T? = null

    fun get(resolve: () -> T?): T? {
        if (!asked) {
            value = resolve()
            asked = true
        }
        return value
    }
}

/** Routine id, then action id. */
internal typealias RoutineCodeMap = Map<String, Map<String, RoutineCode>>

/**
 * The passcodes of routine actions, plain text as the old trigger passwords were, under their own key so that a routine, its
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
