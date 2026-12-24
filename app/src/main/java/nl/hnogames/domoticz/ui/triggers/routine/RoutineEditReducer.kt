package nl.hnogames.domoticz.ui.triggers.routine

import com.google.gson.JsonObject
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.Routine
import nl.hnogames.domoticz.triggers.routine.RoutineAction
import nl.hnogames.domoticz.triggers.routine.RoutineCheck
import nl.hnogames.domoticz.triggers.routine.RoutineCommand
import nl.hnogames.domoticz.ui.triggers.RoutineConversion

sealed class RoutineEdit {
    data class Rename(val name: String) : RoutineEdit()
    data class SetServer(val id: String?, val name: String?) : RoutineEdit()
    data class AddSource(val kind: TriggerKind, val source: String) : RoutineEdit()
    data class SetEvents(val key: Int, val events: Set<TriggerEvent>) : RoutineEdit()

    /** Adds a starter the routine owns; [row] gets its key here. [replaces] is the row it takes the place of. */
    data class AddStarter(val row: SourceRow, val replaces: Int? = null) : RoutineEdit()
    /** Puts [row] in the place of the own starter with its key. */
    data class ChangeStarter(val row: SourceRow) : RoutineEdit()
    data class SetStarterEnabled(val key: Int, val enabled: Boolean) : RoutineEdit()
    data class RenameStarter(val key: Int, val name: String) : RoutineEdit()
    data class RemoveSource(val key: Int) : RoutineEdit()

    /** Puts another trigger in the place of the one with [key], which no longer exists. */
    data class ReplaceSource(val key: Int, val kind: TriggerKind, val source: String) : RoutineEdit()
    data class AddCheck(val check: RoutineCheck) : RoutineEdit()
    data class ReplaceCheck(val key: Int, val check: RoutineCheck) : RoutineEdit()
    data class RemoveCheck(val key: Int) : RoutineEdit()
    /** [command] is one the target takes; it has no value yet. */
    data class AddAction(
        val idx: Int, val name: String, val isSceneOrGroup: Boolean, val command: RoutineCommand = RoutineDefaults.COMMAND,
    ) : RoutineEdit()
    data class ReplaceTarget(
        val key: Int, val idx: Int, val name: String, val isSceneOrGroup: Boolean,
        val command: RoutineCommand = RoutineDefaults.COMMAND,
    ) : RoutineEdit()
    data class SetCommand(val key: Int, val command: RoutineCommand) : RoutineEdit()
    data class SetValue(val key: Int, val value: Double?) : RoutineEdit()
    data class SetSelectorLevel(val key: Int, val level: Int, val name: String) : RoutineEdit()

    /** [color] as [nl.hnogames.domoticz.triggers.routine.RoutineColor] stores it; command and colour change together. */
    data class SetColor(val key: Int, val color: String, val brightness: Int) : RoutineEdit()
    data class RemoveAction(val key: Int) : RoutineEdit()

    /** [by] places later in the list, earlier when negative; it stops at the ends. */
    data class MoveAction(val key: Int, val by: Int) : RoutineEdit()
    object UndoRemove : RoutineEdit()
}

/** Pure: the draft after one edit. An edit that is not possible leaves the draft as it is. */
object RoutineEditReducer {
    fun reduce(d: RoutineDraft, edit: RoutineEdit): RoutineDraft = when (edit) {
        is RoutineEdit.Rename -> d.copy(name = edit.name)
        is RoutineEdit.SetServer -> setServer(d, edit)
        is RoutineEdit.AddSource ->
            if (d.sources.any { it.kind == edit.kind && it.source == edit.source }) d
            else d.copy(
                sources = d.sources + SourceRow(d.nextKey, edit.kind, edit.source, RoutineDefaults.events(edit.kind)),
                nextKey = d.nextKey + 1,
                removed = d.removed.takeUnless {
                    it is RemovedRow.Source && it.row.kind == edit.kind && it.row.source == edit.source
                },
            )
        is RoutineEdit.AddStarter -> addStarter(d, edit)
        is RoutineEdit.ChangeStarter -> own(d, edit.row.key) { edit.row }.copy(
            removed = d.removed.takeUnless { it is RemovedRow.Source && it.row.routineSource == edit.row.routineSource },
        )
        is RoutineEdit.SetStarterEnabled -> own(d, edit.key) { it.copy(enabled = edit.enabled) }
        is RoutineEdit.RenameStarter -> own(d, edit.key) { rename(it, edit.name.trim()) }
        is RoutineEdit.SetEvents -> d.copy(sources = d.sources.map { row ->
            if (row.key != edit.key) row
            else row.copy(events = RoutineConversion.events(row.kind).filter { it in edit.events }
                .map { event -> row.events.firstOrNull { it.event == event } ?: EventRow(event) })
        })
        is RoutineEdit.RemoveSource -> d.sources.indexOfFirst { it.key == edit.key }.let { at ->
            if (at < 0) d else d.copy(sources = d.sources - d.sources[at], removed = RemovedRow.Source(at, d.sources[at]))
        }
        is RoutineEdit.ReplaceSource -> replaceSource(d, edit)
        is RoutineEdit.AddCheck -> addCheck(d, edit.check)
        is RoutineEdit.ReplaceCheck ->
            d.copy(checks = d.checks.map { if (it.key == edit.key) it.copy(check = edit.check) else it })
        is RoutineEdit.RemoveCheck -> d.checks.indexOfFirst { it.key == edit.key }.let { at ->
            if (at < 0) d else d.copy(checks = d.checks - d.checks[at], removed = RemovedRow.Check(at, d.checks[at]))
        }
        is RoutineEdit.AddAction ->
            if (d.actions.size >= Routine.MAX_ACTIONS) d
            else d.copy(
                actions = d.actions + ActionRow(
                    d.nextKey, RoutineAction(edit.idx, edit.name, edit.isSceneOrGroup, edit.command),
                ),
                nextKey = d.nextKey + 1,
            )
        is RoutineEdit.ReplaceTarget -> action(d, edit.key) {
            // another target may not take the command; the same one was only renamed
            if (it.idx == edit.idx && it.isSceneOrGroup == edit.isSceneOrGroup) it.copy(name = edit.name)
            else RoutineAction(edit.idx, edit.name, edit.isSceneOrGroup, edit.command, extra = it.extra)
        }
        is RoutineEdit.SetCommand -> action(d, edit.key) {
            // follow-trigger is kept when stored, never newly chosen; colour comes with its value (SetColor)
            if (edit.command == it.command || edit.command == RoutineCommand.FOLLOW_TRIGGER ||
                edit.command == RoutineCommand.COLOR
            ) it
            else it.copy(command = edit.command, value = null, color = null, levelName = null)
        }
        is RoutineEdit.SetValue -> action(d, edit.key) {
            if (it.command != RoutineCommand.LEVEL && it.command != RoutineCommand.SETPOINT) it
            else it.copy(value = edit.value?.takeIf { v -> !v.isNaN() && !v.isInfinite() })
        }
        is RoutineEdit.SetSelectorLevel -> action(d, edit.key) {
            if (it.command != RoutineCommand.SELECTOR_LEVEL) it
            else it.copy(value = edit.level.toDouble(), levelName = edit.name)
        }
        is RoutineEdit.SetColor -> action(d, edit.key) {
            it.copy(command = RoutineCommand.COLOR, color = edit.color, value = edit.brightness.toDouble(), levelName = null)
        }
        is RoutineEdit.RemoveAction -> d.actions.indexOfFirst { it.key == edit.key }.let { at ->
            if (at < 0) d else d.copy(actions = d.actions - d.actions[at], removed = RemovedRow.Action(at, d.actions[at]))
        }
        is RoutineEdit.MoveAction -> move(d, edit.key, edit.by)
        RoutineEdit.UndoRemove -> undo(d)
    }

    private fun addStarter(d: RoutineDraft, edit: RoutineEdit.AddStarter): RoutineDraft {
        val at = d.sources.indexOfFirst { it.key == edit.replaces }
        val rest = d.sources.filterIndexed { index, _ -> index != at }
        if (rest.any { it.routineSource == edit.row.routineSource }) return d
        val row = edit.row.copy(key = d.nextKey)
        return d.copy(
            sources = rest.toMutableList().apply { add(if (at < 0) size else at, row) },
            nextKey = d.nextKey + 1,
            removed = d.removed.takeUnless { it is RemovedRow.Source && it.row.routineSource == row.routineSource },
        )
    }

    /** Only a starter of the routine's own: on another row a name or switch would turn it into one without its data. */
    private fun own(d: RoutineDraft, key: Int, change: (SourceRow) -> SourceRow) =
        d.copy(sources = d.sources.map { if (it.key == key && it.isOwn) change(it) else it })

    /**
     * A Bluetooth device without an address and a beacon without a region are matched by the name, which stays in the data.
     * The name of a voice starter is also said: its alias follows, and the phrase stays.
     */
    private fun rename(row: SourceRow, name: String): SourceRow {
        if (name.isEmpty() || name == row.name) return row
        if (row.kind == TriggerKind.SPEECH) {
            val data = row.data?.deepCopy() ?: JsonObject()
            return row.copy(name = name, data = data.apply { addProperty("alias", name) })
        }
        val pinned = when (row.kind) {
            TriggerKind.BLUETOOTH -> "name".takeIf { row.data?.has("address") != true }
            TriggerKind.BEACON -> "region"
            else -> null
        }
        val old = row.name?.ifEmpty { null }
        val data = if (pinned == null || old == null || row.data?.has(pinned) == true) row.data
        else (row.data?.deepCopy() ?: JsonObject()).apply { addProperty(pinned, old) }
        return row.copy(name = name, data = data)
    }

    private fun action(d: RoutineDraft, key: Int, change: (RoutineAction) -> RoutineAction) =
        d.copy(actions = d.actions.map { if (it.key == key) it.copy(action = changed(it.action, change(it.action))) else it })

    /**
     * An exact action repeats what its trigger did, and a confirmed one is what the user allowed; once its target or
     * command is chosen again it is neither.
     */
    private fun changed(old: RoutineAction, new: RoutineAction): RoutineAction {
        fun what(a: RoutineAction) = listOf(a.idx, a.isSceneOrGroup, a.command, a.value, a.color, a.levelName)
        return if (what(old) == what(new)) new else new.copy(exact = false, allowGuarded = false, unconfirmed = false)
    }

    /** An idx means another device or sensor on another server, so nothing that holds one goes along. */
    private fun setServer(d: RoutineDraft, edit: RoutineEdit.SetServer): RoutineDraft {
        if (edit.id == d.serverId && edit.name == d.serverName && !d.activeServer) return d
        if (d.actions.isNotEmpty() || d.checks.any { it.check is RoutineCheck.SensorRange }) return d
        // and an undo must not bring one back
        val removed = d.removed.takeUnless {
            it is RemovedRow.Action || (it is RemovedRow.Check && it.row.check is RoutineCheck.SensorRange)
        }
        return d.copy(serverId = edit.id, serverName = edit.name, activeServer = false, removed = removed)
    }

    private fun replaceSource(d: RoutineDraft, edit: RoutineEdit.ReplaceSource): RoutineDraft {
        val at = d.sources.indexOfFirst { it.key == edit.key }
        if (at < 0) return reduce(d, RoutineEdit.AddSource(edit.kind, edit.source))
        // the trigger is already in the routine: only the old row goes
        if (d.sources.any { it.key != edit.key && it.kind == edit.kind && it.source == edit.source }) {
            return reduce(d, RoutineEdit.RemoveSource(edit.key))
        }
        // the same kind keeps what was chosen to start on
        val old = d.sources[at]
        val events = if (old.kind == edit.kind) old.events else RoutineDefaults.events(edit.kind)
        val row = SourceRow(d.nextKey, edit.kind, edit.source, events)
        return d.copy(
            sources = d.sources.toMutableList().also { it[at] = row },
            nextKey = d.nextKey + 1,
            removed = d.removed.takeUnless {
                it is RemovedRow.Source && it.row.kind == edit.kind && it.row.source == edit.source
            },
        )
    }

    /** At most one time window, weekday and night check can be added; more that are stored stay. */
    private fun addCheck(d: RoutineDraft, check: RoutineCheck): RoutineDraft {
        val single = check !is RoutineCheck.SensorRange
        if (single && d.checks.any { it.check.javaClass == check.javaClass }) return d
        val removed = d.removed
        return d.copy(
            checks = d.checks + CheckRow(d.nextKey, check),
            nextKey = d.nextKey + 1,
            // putting the removed one back would give two
            removed = removed.takeUnless {
                single && it is RemovedRow.Check && it.row.check.javaClass == check.javaClass
            },
        )
    }

    private fun move(d: RoutineDraft, key: Int, by: Int): RoutineDraft {
        val from = d.actions.indexOfFirst { it.key == key }
        if (from < 0) return d
        val to = (from + by).coerceIn(0, d.actions.lastIndex)
        if (to == from) return d
        val actions = d.actions.toMutableList()
        actions.add(to, actions.removeAt(from))
        return d.copy(actions = actions)
    }

    private fun <T> List<T>.with(at: Int, row: T): List<T> = toMutableList().apply { add(at.coerceIn(0, size), row) }

    private fun undo(d: RoutineDraft): RoutineDraft = when (val r = d.removed) {
        null -> d
        is RemovedRow.Source -> d.copy(sources = d.sources.with(r.index, r.row), removed = null)
        is RemovedRow.Check -> d.copy(checks = d.checks.with(r.index, r.row), removed = null)
        is RemovedRow.Action ->
            if (d.actions.size >= Routine.MAX_ACTIONS) d
            else d.copy(actions = d.actions.with(r.index, r.row), removed = null)
    }
}
