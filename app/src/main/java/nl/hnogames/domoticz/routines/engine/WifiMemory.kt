package nl.hnogames.domoticz.routines.engine

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import nl.hnogames.domoticz.containers.WifiInfo
import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.TriggerMigration
import nl.hnogames.domoticz.routines.WifiFacts
import nl.hnogames.domoticz.routines.WifiPrimary
import nl.hnogames.domoticz.routines.WifiTransition

/** One action that is switched off when the remembered network is left. Its code is stored apart. */
internal data class WifiLeaving(
    val idx: Int,
    val isSceneOrGroup: Boolean,
    /** The selector level by name. */
    val value: String?,
    /** Both null: the server that is active then. */
    val serverId: String?,
    val serverName: String?,
    /** The routine it was remembered from; null for one of an old trigger that no routine took over. */
    val routineId: String? = null,
) {
    override fun toString() = "WifiLeaving"
}

/** The network switched on last. */
internal data class WifiMemory(val ssid: String, val enabled: Boolean, val name: String, val leaving: List<WifiLeaving>) {
    override fun toString() = "WifiMemory(${leaving.size})"
}

/** [codes] are those of the leaving actions, under their place in the list. */
internal data class Remembered(val memory: WifiMemory, val codes: Map<String, RoutineCode> = emptyMap()) {
    override fun toString() = "Remembered($memory)"
}

/** A remembered action to send now. */
data class WifiSend(
    val idx: Int,
    val isSceneOrGroup: Boolean,
    val value: String?,
    val serverId: String?,
    val serverName: String?,
    val password: String,
) {
    override fun toString() = "WifiSend"
}

/**
 * What a change of network asks for. [leave] and [join] are networks to start routines for, with DISCONNECT and CONNECT.
 * When [stores], [next] is to be written (null: forgotten) before anything is sent.
 */
internal data class WifiChange(
    val leave: String?,
    val join: String?,
    val off: List<WifiSend>,
    val stores: Boolean,
    val next: Remembered?,
    /** What the network that is left was called. */
    val leftName: String? = null,
    /** Routines that were saved while the network was so already, see [RoutineFresh]. */
    val skipJoin: Set<String> = emptySet(),
    val skipLeave: Set<String> = emptySet(),
) {
    override fun toString() = "WifiChange(off=${off.size}, stores=$stores)"

    /**
     * The name a notice of this change uses: of the network joined, else of the one left, which one notice covers. Null
     * when nothing of it runs. [joined] and [left] are the names of the starters that matched.
     */
    fun noticeName(joined: List<String>, left: List<String>): String? = when {
        join != null -> joined.firstOrNull()
        leave == null -> null
        else -> left.firstOrNull() ?: leftName?.takeIf { off.isNotEmpty() }
    }
}

/** What [RoutineStore.changeWifi] made of a change of network. */
internal sealed class WifiUpdate {
    data class Changed(val change: WifiChange) : WifiUpdate()

    /** The routines cannot be read; the memory stays. */
    object Unreadable : WifiUpdate()

    /** The memory could not be written: nothing may run or be sent. */
    object NotStored : WifiUpdate()
}

/** What becomes of the "lastWifiConnection" of the old triggers. */
internal sealed class OldWifi {
    /** It holds nothing to remember. */
    object Nothing : OldWifi()
    object Unreadable : OldWifi()
    data class Keep(val remembered: Remembered) : OldWifi()
}

/** Pure: the Wi-Fi memory of routines, under two keys that are neither exported nor imported. Nothing calls it yet. */
internal object WifiMemories {
    const val KEY = "routine_wifi_last"

    /** In the format of [RoutineCodes], so a code stays bound to its server. */
    const val CODES_KEY = "routine_wifi_last_codes"

    const val SLOT = "wifi_last"
    private const val VERSION = 1

    /** Null when there is none, or none that can be read. */
    fun read(raw: String?, codes: String?): Remembered? {
        if (raw == null) return null
        return try {
            val root = JsonParser.parseString(raw).asJsonObject
            if (root.get("version").asInt != VERSION) return null
            val leaving = root.getAsJsonArray("off").map { element ->
                val o = element.asJsonObject
                WifiLeaving(
                    o.get("idx").asInt, o.get("scene").asBoolean, o.get("value")?.asString, o.get("server")?.asString,
                    o.get("serverName")?.asString, o.get("routine")?.asString,
                )
            }
            Remembered(
                WifiMemory(root.get("ssid").asString, root.get("enabled").asBoolean, root.get("name").asString, leaving),
                RoutineCodes.read(codes)?.get(SLOT).orEmpty(),
            )
        } catch (e: Exception) {
            null
        }
    }

    /** What to write and what to remove so that [remembered] is what is stored. */
    fun write(remembered: Remembered?): Pair<Map<String, String>, Set<String>> {
        if (remembered == null) return emptyMap<String, String>() to setOf(KEY, CODES_KEY)
        val memory = remembered.memory
        val root = JsonObject().apply {
            addProperty("version", VERSION)
            addProperty("ssid", memory.ssid)
            addProperty("enabled", memory.enabled)
            addProperty("name", memory.name)
            add("off", JsonArray().also { array ->
                memory.leaving.forEach { a ->
                    array.add(JsonObject().apply {
                        addProperty("idx", a.idx)
                        addProperty("scene", a.isSceneOrGroup)
                        a.value?.let { addProperty("value", it) }
                        a.serverId?.let { addProperty("server", it) }
                        a.serverName?.let { addProperty("serverName", it) }
                        a.routineId?.let { addProperty("routine", it) }
                    })
                }
            })
        }
        val values = linkedMapOf(KEY to root.toString())
        if (remembered.codes.isEmpty()) return values to setOf(CODES_KEY)
        values[CODES_KEY] = RoutineCodes.write(mapOf(SLOT to remembered.codes))
        return values to emptySet()
    }

    private fun starts(routine: Routine, ssid: String, event: StarterEvent? = null) = routine.starters.filter {
        it.kind == StarterKind.WIFI && it.source == ssid && (event == null || it.event == event)
    }

    /** Null when no starter has [ssid]; enabled when a starter that is on, of a routine that is on, has it. */
    fun facts(routines: List<Routine>, ssid: String): WifiFacts? {
        if (routines.none { starts(it, ssid).isNotEmpty() }) return null
        return WifiFacts(ssid, routines.any { r -> r.enabled && starts(r, ssid).any { it.enabled } })
    }

    /**
     * What is remembered on joining [ssid]: only actions that are switched off on leaving today, which are the ones taken
     * over from an old trigger, of a routine that is on, has no checks and starts on leaving this network.
     */
    fun remember(routines: List<Routine>, codes: RoutineCodeMap, ssid: String): Remembered {
        var name: String? = null
        val leaving = LinkedHashMap<WifiLeaving, RoutineCode?>()
        for (routine in routines.filter { it.enabled }) {
            name = name ?: starts(routine, ssid).firstOrNull { it.enabled }?.name?.ifEmpty { null }
            if (routine.checks.isNotEmpty() || starts(routine, ssid, StarterEvent.DISCONNECT).none { it.enabled }) continue
            for (a in routine.actions) {
                if (!a.exact || a.command != RoutineCommand.FOLLOW_TRIGGER || a.unconfirmed || a.idx <= 0) continue
                val action = WifiLeaving(
                    a.idx, a.isSceneOrGroup, a.levelName,
                    routine.serverId.takeUnless { routine.activeServer },
                    routine.serverName.takeUnless { routine.activeServer }, routine.id,
                )
                // the same switch of two routines is kept for both, and sent once
                if (action !in leaving) leaving[action] = codes[routine.id]?.get(a.id)?.takeIf { it.fits(routine, a) }
            }
        }
        val memory = WifiMemory(ssid, facts(routines, ssid)?.enabled == true, name ?: ssid, leaving.keys.toList())
        val kept = leaving.values.withIndex().mapNotNull { (i, code) -> code?.let { i.toString() to it } }.toMap()
        return Remembered(memory, kept)
    }

    /**
     * The network is now [ssid]. A remembered action is sent once when the network is left, unless the routine it came
     * from is still there and on, as that one counts as it is now, or another routine that starts on leaving covers it:
     * that one decides, with its checks. [activeId] and [activeName] are the active server.
     */
    fun change(
        routines: List<Routine>, codes: RoutineCodeMap, ssid: String, last: Remembered?, activeId: String?,
        activeName: String?, activeOld: OldPin? = null,
    ): WifiChange {
        val previous = last?.memory
        val plan = WifiTransition.plan(facts(routines, ssid), previous?.let { WifiFacts(it.ssid, it.enabled) })
        val leave = previous?.ssid?.takeIf { plan.turnOffPrevious || plan.primary == WifiPrimary.PREVIOUS_OFF }
        val join = ssid.takeIf { plan.primary == WifiPrimary.CURRENT_ON }
        val off = if (leave == null) emptyList() else {
            val dispatched = routines.filter { r ->
                r.enabled && starts(r, leave, StarterEvent.DISCONNECT).any { it.enabled }
            }
            val on = routines.filter { it.enabled }.map { it.id }.toSet()
            previous!!.leaving.mapIndexedNotNull { i, action ->
                if (action.routineId in on || covered(dispatched, action, activeId, activeName)) null
                else send(action, last.codes[i.toString()], activeId, activeName, activeOld)
            }
                // one with its passcode goes before one without
                .sortedBy { it.password.isEmpty() }
                .distinctBy { listOf(it.idx, it.isSceneOrGroup, it.value, it.serverId, it.serverName) }
        }
        // Remembered as off, a starter switched on since: leaving has to run. Nothing is joined.
        val wakes = previous != null && previous.ssid == ssid && !previous.enabled &&
            facts(routines, ssid)?.enabled == true
        return WifiChange(
            leave, join, off, wakes || plan.forgetPrevious || plan.primary != WifiPrimary.NONE,
            if (wakes || join != null) remember(routines, codes, ssid) else null,
            previous?.name?.ifEmpty { null }.takeIf { leave != null },
        )
    }

    /**
     * [remembered] without the leaving actions that [stays] refuses, and without their codes; null when it refuses none.
     */
    fun without(remembered: Remembered, stays: (WifiLeaving) -> Boolean): Remembered? {
        val leaving = remembered.memory.leaving
        val kept = leaving.indices.filter { stays(leaving[it]) }
        if (kept.size == leaving.size) return null
        val codes = kept.withIndex().mapNotNull { (new, old) -> remembered.codes[old.toString()]?.let { new.toString() to it } }
        return Remembered(remembered.memory.copy(leaving = kept.map { leaving[it] }), codes.toMap())
    }

    /**
     * [remembered] with each action that names no routine given to the one of [routines] that starts on leaving the
     * network and has its switch: that one took the old trigger over, so it counts as it is from then on.
     */
    fun bind(remembered: Remembered, routines: List<Routine>): Remembered {
        val memory = remembered.memory
        val leaving = memory.leaving.map { action ->
            if (action.routineId != null) return@map action
            val owner = routines.firstOrNull { r ->
                starts(r, memory.ssid, StarterEvent.DISCONNECT).isNotEmpty() &&
                    r.actions.any { it.idx == action.idx && it.isSceneOrGroup == action.isSceneOrGroup } &&
                    (if (r.activeServer) action.serverId == null && action.serverName == null
                    else action.serverId == r.serverId || action.serverName == r.serverName)
            }
            action.copy(routineId = owner?.id)
        }
        return remembered.copy(memory = memory.copy(leaving = leaving))
    }

    private fun covered(
        dispatched: List<Routine>, action: WifiLeaving, activeId: String?, activeName: String?,
    ): Boolean {
        fun server(id: String?, name: String?) =
            if (id.isNullOrEmpty() && name.isNullOrEmpty()) activeId to activeName else id to name

        val mine = server(action.serverId, action.serverName)
        return dispatched.any { routine ->
            val theirs = if (routine.activeServer) activeId to activeName else server(routine.serverId, routine.serverName)
            routine.actions.any { it.idx == action.idx && it.isSceneOrGroup == action.isSceneOrGroup } &&
                mayBeSame(mine, theirs)
        }
    }

    /** True also when it cannot be told: then nothing extra is sent. */
    private fun mayBeSame(a: Pair<String?, String?>, b: Pair<String?, String?>): Boolean {
        fun unknown(s: Pair<String?, String?>) = s.first.isNullOrEmpty() && s.second.isNullOrEmpty()
        return unknown(a) || unknown(b) || !a.first.isNullOrEmpty() && a.first == b.first ||
            !a.second.isNullOrEmpty() && a.second == b.second
    }

    /** Null when the code of the action is for another server than it would go to: nothing may be sent. */
    private fun send(
        action: WifiLeaving, code: RoutineCode?, activeId: String?, activeName: String?, activeOld: OldPin?,
    ): WifiSend? {
        if (code == null) {
            return WifiSend(action.idx, action.isSceneOrGroup, action.value, action.serverId, action.serverName, "")
        }
        val follows = action.serverId.isNullOrEmpty() && action.serverName.isNullOrEmpty()
        val toId = if (follows) activeId else action.serverId
        val toName = if (follows) activeName else action.serverName
        val bound = !code.serverId.isNullOrEmpty() || !code.serverName.isNullOrEmpty()
        val fits = bound && code.idx == action.idx && code.isSceneOrGroup == action.isSceneOrGroup &&
            (code.serverName == toName && (code.serverId.isNullOrEmpty() || code.serverId == toId) ||
                follows && activeOld?.means(code.serverId, code.serverName) == true)
        // the server is named, so the code cannot go to one that becomes active meanwhile
        return if (fits) WifiSend(action.idx, action.isSceneOrGroup, action.value, toId, toName, code.code) else null
    }

    /**
     * The entry [raw] of "lastWifiConnection" as memory. When a routine had claimed its network ([claimed]) only the
     * network is kept: its own action did not run, so it must not start to. [active] is the server an entry without one
     * would go to, which its code is bound to.
     */
    fun fromOld(raw: String, claimed: (String) -> Boolean, active: TriggerMigration.Server?): OldWifi {
        val old = try {
            val element = JsonParser.parseString(raw)
            if (element.isJsonNull) return OldWifi.Nothing
            Gson().fromJson(element.asJsonObject, WifiInfo::class.java)
        } catch (e: Exception) {
            return OldWifi.Unreadable
        }
        val ssid = old.ssid?.ifEmpty { null } ?: return OldWifi.Nothing
        if (claimed(ssid)) return OldWifi.Keep(Remembered(WifiMemory(ssid, old.isEnabled, "", emptyList())))
        val name = old.name.orEmpty()
        if (old.switchIdx <= 0) return OldWifi.Keep(Remembered(WifiMemory(ssid, old.isEnabled, name, emptyList())))
        val serverId = old.serverId?.ifEmpty { null }
        val serverName = old.serverName?.ifEmpty { null }
        val action = WifiLeaving(old.switchIdx, old.isSceneOrGroup, old.value?.ifEmpty { null }, serverId, serverName)
        val follows = serverId == null && serverName == null
        val codes = old.switchPassword?.ifEmpty { null }?.let {
            mapOf(
                "0" to RoutineCode(
                    action.idx, action.isSceneOrGroup, if (follows) active?.id else serverId,
                    if (follows) active?.name else serverName, it,
                )
            )
        }.orEmpty()
        return OldWifi.Keep(Remembered(WifiMemory(ssid, old.isEnabled, name, listOf(action)), codes))
    }

    /** Whether [raw] has a code that needs the active server to be bound to. */
    fun needsServer(raw: String): Boolean =
        (fromOld(raw, { false }, null) as? OldWifi.Keep)?.remembered?.codes?.values
            ?.any { it.serverId.isNullOrEmpty() && it.serverName.isNullOrEmpty() } == true
}
