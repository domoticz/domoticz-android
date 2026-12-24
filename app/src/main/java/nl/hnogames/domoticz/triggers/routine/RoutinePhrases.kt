package nl.hnogames.domoticz.triggers.routine

import com.google.gson.JsonObject
import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind

/**
 * A routine that only switches one thing on or off, so that its phrase can be a part of a spoken multi-command. [names]
 * are the phrases it alone answers to, [source] the key it is run by.
 */
data class LonePhrase(
    val names: Set<String>,
    val source: String,
    val idx: Int,
    val isSceneOrGroup: Boolean,
    val command: RoutineCommand,
    /** Null for a routine of the active server. */
    val serverId: String?,
) {
    override fun toString() = "LonePhrase($command)"
}

/** Pure: the voice phrases of routines. */
object RoutinePhrases {
    private fun starters(routine: Routine) = routine.triggers.filter { it.kind == TriggerKind.SPEECH }

    /** What a starter answers to: the key it is stored under, its phrase and its alias. */
    fun names(t: RoutineTrigger): List<String> = listOfNotNull(
        t.source.takeUnless { it.startsWith(NO_SOURCE) },
        text(t, "phrase"),
        text(t, "alias"),
    ).filter { it.isNotEmpty() }.distinct()

    private fun text(t: RoutineTrigger, key: String): String? =
        t.data?.get(key)?.takeIf { it.isJsonPrimitive }?.asString

    /** Every phrase and alias of every routine, switched on or not. */
    fun all(routines: List<Routine>): Set<String> =
        routines.flatMap { r -> starters(r).flatMap(::names) }.toSet()

    /**
     * The phrases of routines that no entry of [listed] answers to, as entries without a device: saying one asks for its
     * routine and never switches anything by itself. With [aliases] every other name of a starter gets an entry too,
     * else there is one per starter.
     */
    fun unlisted(
        listed: List<SpeechInfo>, routines: List<Routine>, aliases: Boolean, normalize: (String?) -> String,
    ): List<SpeechInfo> {
        val covered = listed.flatMap { listOf(normalize(it.id), normalize(it.name)) }.toMutableSet()
        val out = ArrayList<SpeechInfo>()
        for (t in routines.flatMap(::starters)) {
            val all = names(t)
            // a starter the list knows is shown by its entry
            val wanted = if (aliases) all else all.take(1).filter { normalize(it) !in covered }
            for (name in wanted) {
                if (!covered.add(normalize(name))) continue
                out.add(SpeechInfo().also {
                    it.id = t.source
                    it.name = name
                    it.isEnabled = t.enabled
                })
            }
        }
        return out
    }

    /**
     * The routines that are on, have one voice starter, no checks, and one action that switches on or off without a
     * value or a passcode, and was confirmed. A name two routines answer to is left out.
     */
    fun lone(
        routines: List<Routine>, hasCode: (Routine, RoutineAction) -> Boolean, normalize: (String?) -> String,
    ): List<LonePhrase> {
        val holders = HashMap<String, Int>()
        for (r in routines) {
            for (name in starters(r).flatMap(::names).map(normalize).toSet()) holders[name] = (holders[name] ?: 0) + 1
        }
        return routines.mapNotNull { r ->
            val t = r.triggers.singleOrNull() ?: return@mapNotNull null
            val a = r.actions.singleOrNull() ?: return@mapNotNull null
            if (!r.enabled || !t.enabled || t.kind != TriggerKind.SPEECH || t.event != TriggerEvent.FIRE) return@mapNotNull null
            if (r.checks.isNotEmpty() || a.command !in ON_OFF) return@mapNotNull null
            if (a.value != null || a.color != null || a.levelName != null || a.unconfirmed || hasCode(r, a)) return@mapNotNull null
            val names = names(t).filter { holders[normalize(it)] == 1 }.toSet()
            if (names.isEmpty()) return@mapNotNull null
            LonePhrase(names, t.source, a.idx, a.isSceneOrGroup, a.command, r.serverId?.ifEmpty { null })
        }
    }

    /** "Save as phrase" as a routine: what the saved phrase [entry] would do, under the key [source]. */
    fun routine(entry: SpeechInfo, source: String, id: String): Routine {
        val data = JsonObject().apply {
            addProperty("phrase", entry.id)
            addProperty("alias", entry.name)
        }
        val serverId = entry.serverId?.ifEmpty { null }
        val serverName = entry.serverName?.ifEmpty { null }
        return Routine(
            entry.name, serverId, serverName,
            listOf(RoutineTrigger(TriggerKind.SPEECH, source, TriggerEvent.FIRE, name = entry.name, data = data)),
            emptyList(),
            listOf(
                RoutineAction(
                    entry.switchIdx, entry.switchName.orEmpty(), entry.isSceneOrGroup, RoutineCommand.FOLLOW_TRIGGER,
                    exact = true, id = "$id-a",
                )
            ),
            id = id, activeServer = serverId == null && serverName == null,
        )
    }

    /** How a starter without a source is stored (see [RoutineMigration]). */
    private const val NO_SOURCE = "legacy:"
    private val ON_OFF = setOf(RoutineCommand.ON, RoutineCommand.OFF, RoutineCommand.FOLLOW_TRIGGER)
}
