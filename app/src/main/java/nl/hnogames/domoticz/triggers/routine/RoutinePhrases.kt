package nl.hnogames.domoticz.triggers.routine

import com.google.gson.JsonObject
import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.speech.VoiceMultiStep
import nl.hnogames.domoticz.speech.VoiceText
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import java.util.Locale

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
    /** The stored name of the target; it has to still be the target's name unless [exact]. */
    val name: String,
    /** An old trigger's own action, which switches whatever its number names now. */
    val exact: Boolean,
    /** Runs on whichever server is active; else only on the server [serverId] / [serverName]. */
    val activeServer: Boolean,
    val serverId: String?,
    val serverName: String?,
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

    /** [all] of [list], with those of routines that cannot be read, as far as they can be told. */
    fun all(list: RoutineList): Set<String> {
        val entries = (list as? RoutineList.Ok)?.entries.orEmpty()
        val blocked = entries.filterIsInstance<RoutineEntry.Blocked>()
            .flatMap { RoutineMigration.startersOf(it).orEmpty() }.filter { it.kind == TriggerKind.SPEECH }
        return all(entries.filterIsInstance<RoutineEntry.Ready>().map { it.routine }) + blocked.flatMap(::names)
    }

    /**
     * The phrases of routines as entries without a device: saying one asks for its routine and never switches anything by
     * itself. With [aliases] every name of a starter gets an entry, else there is one per starter.
     */
    fun entries(routines: List<Routine>, aliases: Boolean, normalize: (String?) -> String): List<SpeechInfo> {
        val covered = HashSet<String>()
        val out = ArrayList<SpeechInfo>()
        for (t in routines.flatMap(::starters)) {
            val all = names(t)
            for (name in if (aliases) all else all.take(1)) {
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
     * value or a passcode, and was confirmed. A name that two routines answer to is left out, compared as a sentence with
     * several commands is read ([VoiceText.fold]).
     */
    fun lone(
        routines: List<Routine>, hasCode: (Routine, RoutineAction) -> Boolean, locale: Locale,
    ): List<LonePhrase> {
        fun fold(name: String) = VoiceText.fold(name, locale)
        val holders = HashMap<String, Int>()
        for (r in routines) {
            for (name in starters(r).flatMap(::names).map(::fold).toSet()) holders[name] = (holders[name] ?: 0) + 1
        }
        return routines.mapNotNull { r ->
            val t = r.triggers.singleOrNull() ?: return@mapNotNull null
            val a = r.actions.singleOrNull() ?: return@mapNotNull null
            if (!r.enabled || !t.enabled || t.kind != TriggerKind.SPEECH || t.event != TriggerEvent.FIRE) return@mapNotNull null
            if (r.checks.isNotEmpty() || a.command !in ON_OFF) return@mapNotNull null
            if (a.value != null || a.color != null || a.levelName != null || a.unconfirmed || hasCode(r, a)) return@mapNotNull null
            val names = names(t).filter { holders[fold(it)] == 1 }.toSet()
            if (names.isEmpty()) return@mapNotNull null
            LonePhrase(
                names, t.source, a.idx, a.isSceneOrGroup, a.command, a.name,
                a.exact && a.command == RoutineCommand.FOLLOW_TRIGGER, r.activeServer,
                r.serverId?.ifEmpty { null }, r.serverName?.ifEmpty { null },
            )
        }
    }

    /** [lone] of the routines that [store] holds. */
    fun lone(store: RoutineStore, locale: Locale): List<LonePhrase> = lone(
        (store.list() as? RoutineList.Ok)?.entries.orEmpty().filterIsInstance<RoutineEntry.Ready>().map { it.routine },
        store::hasCode, locale,
    )

    /** Whether every part of [steps] that a routine's phrase stands for is still the same in [now]. */
    fun stillLone(steps: List<VoiceMultiStep>, now: List<LonePhrase>): Boolean =
        steps.all { it.routine == null || it.routine in now }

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
                    // not exact: a renamed target is refused, and one protected since is not switched
                    exact = false, id = "$id-a",
                )
            ),
            id = id, activeServer = serverId == null && serverName == null,
        )
    }

    /** How a starter without a source is stored (see [RoutineMigration]). */
    private const val NO_SOURCE = "legacy:"
    private val ON_OFF = setOf(RoutineCommand.ON, RoutineCommand.OFF, RoutineCommand.FOLLOW_TRIGGER)
}
