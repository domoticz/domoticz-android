package nl.hnogames.domoticz.ui.triggers.routine

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import nl.hnogames.domoticz.triggers.SceneBlock
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.Routine
import nl.hnogames.domoticz.triggers.routine.RoutineCheck
import nl.hnogames.domoticz.triggers.routine.RoutineColor
import nl.hnogames.domoticz.triggers.routine.RoutineCommand
import nl.hnogames.domoticz.ui.device.color.ColorLightMode
import nl.hnogames.domoticz.triggers.routine.RoutineEntry
import nl.hnogames.domoticz.triggers.routine.RoutineList
import nl.hnogames.domoticz.triggers.routine.RoutineProblem
import nl.hnogames.domoticz.triggers.routine.RoutineRefusal
import nl.hnogames.domoticz.triggers.routine.RoutineSave
import nl.hnogames.domoticz.triggers.routine.RoutineSource
import nl.hnogames.domoticz.triggers.routine.RoutineStore
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceUiMapper
import nl.hnogames.domoticz.ui.device.detail.SetpointMath
import nl.hnogames.domoticz.ui.device.detail.SetpointSpec
import nl.hnogames.domoticz.ui.triggers.TriggerKindUi
import nl.hnogames.domoticz.ui.triggers.TriggerRow
import nl.hnogames.domoticz.ui.triggers.TriggerServerState
import nl.hnogames.domoticzapi.Containers.DevicesInfo

/** A configured server, as the editor shows it. */
data class EditorServer(val id: String?, val name: String?)

/** The answer to reading one device, scene or group. */
sealed class DeviceRead {
    /** [members] is what the member guard said about a scene or group. */
    data class Found(val device: DevicesInfo, val members: SceneBlock?) : DeviceRead()

    /** The server answered and does not have it. */
    object Missing : DeviceRead()

    object Offline : DeviceRead()
    object NoServer : DeviceRead()
}

/** What the editor needs from the app. */
interface RoutineEditorEnv {
    val store: RoutineStore
    val mapper: DeviceUiMapper
    fun triggers(kind: TriggerKind): List<TriggerRow>
    fun kindName(kind: TriggerKind): String
    fun servers(): List<EditorServer>
    fun activeServer(): EditorServer?
    fun hasServer(id: String?, name: String?): Boolean

    /** The temperature set preferences of the unit of a server, as minimum and maximum. */
    fun setpointBounds(serverId: String?, serverName: String?): Pair<Double, Double>

    /** [done] is called once, on the main thread. */
    fun readDevice(serverId: String?, serverName: String?, idx: Int, isSceneOrGroup: Boolean, done: (DeviceRead) -> Unit)
}

/** The part of the saved instance state the editor uses. */
interface EditorState {
    operator fun get(key: String): String?
    operator fun set(key: String, value: String?)
}

/** The dialog the editor is waiting on. */
enum class EditorStep { NONE, CLAIM, CHANGED, GONE, DISCARD }

/** Why there is nothing to edit. */
enum class EditorClosed { GONE, DAMAGED, NEWER }

/** Something to tell once. */
sealed class EditorNotice {
    data class Refused(val reason: RoutineRefusal) : EditorNotice()
    object Unreadable : EditorNotice()
    object ServerMissing : EditorNotice()
    object ServerLocked : EditorNotice()
    object SensorServerLocked : EditorNotice()

    /** Nothing was saved, because a device is still being read. */
    object StillReading : EditorNotice()
    object ServerWaitsForDevice : EditorNotice()
    object SourceUsed : EditorNotice()
    object StoreUnreadable : EditorNotice()
    object StoreNewer : EditorNotice()
    object NotSaved : EditorNotice()
    object Removed : EditorNotice()
    object CheckFirst : EditorNotice()
}

/** A choice to open right away: after a device was added, or the value of a chosen [command]. */
data class OpenCommand(val key: Int, val command: RoutineCommand? = null)

sealed class ActionNote {
    object Checking : ActionNote()
    object NotChecked : ActionNote()
    object Missing : ActionNote()
    object ServerMissing : ActionNote()
    data class Renamed(val now: String) : ActionNote()
    data class Refused(val reason: RoutineRefusal) : ActionNote()
}

sealed class SourceNote {
    object Missing : SourceNote()
    object Checking : SourceNote()
    data class Refused(val reason: RoutineSourceRules.Refusal) : SourceNote()
}

/** [name] is null when no stored trigger has the source. */
/** [blocked]: the note is why the routine was not saved. */
data class SourceItem(
    val key: Int, val kind: TriggerKind, val name: String?, val events: List<TriggerEvent>,
    val note: SourceNote?, val issues: List<RoutineIssue.Problem>, val blocked: Boolean = false,
)

data class CheckItem(val key: Int, val check: RoutineCheck, val issues: List<RoutineIssue.Problem>)

/** What the menu of an action can offer. */
enum class ActionOp { COMMAND, REPLACE, UP, DOWN, REMOVE }

data class ActionItem(
    val key: Int, val action: nl.hnogames.domoticz.triggers.routine.RoutineAction, val note: ActionNote?,
    val issues: List<RoutineIssue.Problem>, val canUp: Boolean, val canDown: Boolean, val readOnly: Boolean,
) {
    /** [readOnly] takes what needs the server; removing does not, and without it the server could not be changed. */
    val ops: List<ActionOp>
        get() = listOfNotNull(
            ActionOp.COMMAND.takeUnless { readOnly }, ActionOp.REPLACE.takeUnless { readOnly },
            ActionOp.UP.takeIf { canUp }, ActionOp.DOWN.takeIf { canDown }, ActionOp.REMOVE,
        )
}

/** A trigger that can be added, or why not. */
data class SourceChoice(
    val kind: TriggerKind, val source: String, val name: String, val checking: Boolean,
    val refusal: RoutineSourceRules.Refusal?,
)

/** A trigger named in the claim dialog; [name] is null when it no longer exists. */
data class ClaimLine(val kind: TriggerKind, val name: String?)

data class ClaimSummary(
    val stops: List<ClaimLine>, val returns: List<ClaimLine>, val held: List<ClaimLine>, val disabled: Boolean,
)

data class ServerLine(val name: String?, val missing: Boolean, val error: Boolean)

data class EditorView(
    val isNew: Boolean,
    val name: String,
    /** Null with one server that is there. */
    val server: ServerLine?,
    val sources: List<SourceItem>,
    val checks: List<CheckItem>,
    val actions: List<ActionItem>,
    val sourceIssues: List<RoutineIssue.Problem>,
    val actionIssues: List<RoutineIssue.Problem>,
    val canAddWindow: Boolean,
    val canAddWeekdays: Boolean,
    val canAddAction: Boolean,
    val reading: Boolean,
)

/** The command choice of one action. */
data class CommandChoice(val commands: List<RoutineCommand>, val levels: List<DeviceControl.Selector.Option>, val colour: ColorLightMode? = null)

/**
 * The decisions of the routine editor, free of Android. The draft, the row a picker is open for and the dialog that is
 * shown live in [state]; what was read from the server does not, and is read again.
 */
class RoutineEditorController(
    private val state: EditorState,
    private val env: RoutineEditorEnv,
    private val changed: () -> Unit,
) {
    private data class Ref(val serverId: String?, val serverName: String?, val idx: Int, val scene: Boolean)
    private data class Pick(val key: Int?, val idx: Int, val name: String, val scene: Boolean)

    /** A read device; no entry: never asked; null value: asked, no answer yet. */
    private val reads = HashMap<Ref, DeviceRead?>()

    /** Devices that are read once more; the earlier answer stands until the new one is there. */
    private val rereading = HashSet<Ref>()
    private var rows = HashMap<TriggerKind, List<TriggerRow>>()
    private var pick: Pick? = null
    private var cleared = false

    var draft: RoutineDraft? = null
        private set
    var closed: EditorClosed? = null
        private set

    /** True when the screen is done with. */
    var finished = false
        private set
    var notice: EditorNotice? = null
        private set
    var open: OpenCommand? = null
        private set

    /** A save failed on a row: the screen goes to the first wrong one, once. */
    var pointAtError = false
        private set

    var step: EditorStep
        get() = EditorStep.values().firstOrNull { it.name == state[STEP] } ?: EditorStep.NONE
        private set(value) {
            state[STEP] = value.name
        }

    private var showIssues: Boolean
        get() = state[SHOW_ISSUES] == "1"
        set(value) {
            state[SHOW_ISSUES] = if (value) "1" else null
        }

    /** The row the device picker is open for; null to add one. */
    var pendingRow: Int?
        get() = state[PENDING]?.toIntOrNull()
        set(value) {
            state[PENDING] = value?.toString()
        }

    fun start(routineId: String?) {
        if (draft != null || closed != null) return
        draft = RoutineDraftJson.read(state[DRAFT])
        if (draft == null) {
            if (routineId == null) {
                val server = env.activeServer()
                update(RoutineDraft.new(server?.id, server?.name))
            } else load(routineId)
        }
        refresh()
        state[PICK]?.split('|', limit = 4)?.takeIf { it.size == 4 }?.let {
            read(Pick(it[0].toIntOrNull(), it[1].toIntOrNull() ?: return@let, it[3], it[2] == "1"))
        }
    }

    private fun load(routineId: String) {
        when (val list = env.store.list()) {
            RoutineList.Missing -> closed = EditorClosed.GONE
            is RoutineList.Unreadable -> closed = if (list.newer) EditorClosed.NEWER else EditorClosed.DAMAGED
            is RoutineList.Ok -> {
                val entry = list.entries.firstOrNull {
                    (it as? RoutineEntry.Ready)?.routine?.id == routineId || (it as? RoutineEntry.Blocked)?.id == routineId
                }
                when {
                    list.newer -> closed = EditorClosed.NEWER
                    entry is RoutineEntry.Ready -> update(RoutineDraft.of(entry.routine))
                    entry is RoutineEntry.Blocked -> closed =
                        if (entry.problem == RoutineProblem.NEEDS_NEWER_VERSION) EditorClosed.NEWER else EditorClosed.DAMAGED
                    else -> closed = EditorClosed.GONE
                }
            }
        }
    }

    /** Reads the triggers again and asks again for what could not be read. */
    fun refresh() {
        rows = HashMap()
        reads.entries.removeAll { it.value == DeviceRead.Offline || it.value == DeviceRead.NoServer }
        reads.filterValues { it is DeviceRead.Found }.keys.toList().forEach(::reread)
        readAll()
        // the row of a choice made before the process died may be gone, so no answer would ever clear it
        applyChoice()
        changed()
    }

    /** The screen is gone for good; answers still to come change nothing. */
    fun clear() {
        cleared = true
    }

    fun noticeShown() {
        notice = null
    }

    fun openShown() {
        open = null
    }

    fun errorShown() {
        pointAtError = false
    }

    /** The draft as a routine to test, without saving it. Null, with the reason shown, when it is not valid. */
    fun testRoutine(): Routine? {
        val d = draft ?: return null
        if (pick != null || state[CHOICE] != null) {
            tell(EditorNotice.StillReading)
            return null
        }
        if (issues(d).isNotEmpty()) {
            showIssues = true
            pointAtError = true
            changed()
            return null
        }
        return d.toRoutine()
    }

    private fun update(d: RoutineDraft) {
        draft = d
        state[DRAFT] = RoutineDraftJson.write(d)
    }

    private fun edit(edit: RoutineEdit) {
        val d = draft ?: return
        update(RoutineEditReducer.reduce(d, edit))
        readAll()
        changed()
    }

    private fun tell(n: EditorNotice) {
        notice = n
        changed()
    }

    // ---- triggers and devices ------------------------------------------------------------------------------------

    private fun rows(kind: TriggerKind): List<TriggerRow> = rows.getOrPut(kind) { env.triggers(kind) }

    private fun row(kind: TriggerKind, source: String) = rows(kind).firstOrNull { it.draft.runId == source }

    private fun shownName(kind: TriggerKind, source: String): String? = row(kind, source)?.let {
        TriggerKindUi.shownName(kind, it.draft.name).ifBlank { env.kindName(kind) }
    }

    private fun ref(row: TriggerRow) =
        Ref(row.draft.serverId, row.draft.serverName, row.draft.deviceIdx, row.draft.isSceneOrGroup)

    private fun ref(d: RoutineDraft, row: ActionRow) = Ref(d.serverId, d.serverName, row.action.idx, row.action.isSceneOrGroup)

    private fun request(ref: Ref) {
        if (ref in reads) return
        reads[ref] = null
        env.readDevice(ref.serverId, ref.serverName, ref.idx, ref.scene) { answer ->
            if (!cleared) answered(ref, answer)
        }
    }

    /** A device may have become protected since it was read. */
    private fun reread(ref: Ref) {
        if (!rereading.add(ref)) return
        env.readDevice(ref.serverId, ref.serverName, ref.idx, ref.scene) { answer ->
            if (!cleared) {
                rereading.remove(ref)
                // a server that does not answer says nothing new: a device known to be refused stays refused
                val known = reads[ref]
                answered(ref, if (answer == DeviceRead.Offline && known is DeviceRead.Found) known else answer)
            }
        }
    }

    private fun answered(ref: Ref, answer: DeviceRead) {
        reads[ref] = answer
        applyChoice()
        changed()
    }

    /** True while a device this draft depends on is read once more. */
    private fun rereadingFor(d: RoutineDraft): Boolean {
        val owned = owned(d)
        return d.actions.any { ref(d, it) in rereading } || d.sources.filter { it.routineSource !in owned }.any { s ->
            row(s.kind, s.source)?.let { ref(it) in rereading } == true
        }
    }

    private fun readAll() {
        val d = draft ?: return
        d.actions.forEach { request(ref(d, it)) }
        val owned = owned(d)
        d.sources.filter { it.routineSource !in owned }.forEach { s ->
            row(s.kind, s.source)?.takeIf { it.draft.hasDevice }?.let { request(ref(it)) }
        }
    }

    private fun owned(d: RoutineDraft): Set<RoutineSource> =
        d.baselineRoutine()?.triggers?.map { RoutineSource(it.kind.name, it.source) }.orEmpty().toSet()

    private fun refusal(
        kind: TriggerKind, row: TriggerRow, owned: Boolean, claims: nl.hnogames.domoticz.triggers.routine.RoutineSnapshot,
    ): RoutineSourceRules.Refusal? {
        val source = row.draft.runId.orEmpty()
        val found = if (row.draft.hasDevice) reads[ref(row)] as? DeviceRead.Found else null
        return RoutineSourceRules.refusal(
            kind, row.draft, rows(kind).count { it.draft.runId == row.draft.runId }, claims.isClaimed(kind, source), owned,
            found?.device, found?.members,
            row.serverState == TriggerServerState.UnscopedFollowsActive && env.servers().size > 1,
        )
    }

    /** True while the device of a trigger that is not yet the routine's is being read. */
    private fun checking(row: TriggerRow) = row.draft.hasDevice && ref(row).let { it in reads && reads[it] == null }

    private fun sourceNote(row: SourceRow, owned: Set<RoutineSource>, claims: nl.hnogames.domoticz.triggers.routine.RoutineSnapshot): SourceNote? {
        val trigger = row(row.kind, row.source) ?: return SourceNote.Missing
        if (row.routineSource in owned) return null
        if (checking(trigger)) return SourceNote.Checking
        return refusal(row.kind, trigger, false, claims)?.let { SourceNote.Refused(it) }
    }

    /** The stored triggers that are not in the draft. Reads the devices they are linked to. */
    fun sourceChoices(): List<SourceChoice> {
        val d = draft ?: return emptyList()
        val owned = owned(d)
        val claims = env.store.snapshot()
        val used = d.sources.map { it.routineSource }.toSet()
        return TriggerKind.values().flatMap { kind ->
            rows(kind).filter { RoutineSource(kind.name, it.draft.runId.orEmpty()) !in used }.map { row ->
                val source = row.draft.runId.orEmpty()
                val mine = RoutineSource(kind.name, source) in owned
                // only these need the device to be known
                val first = refusal(kind, row, mine, claims)
                if (first == RoutineSourceRules.Refusal.CANNOT_CHECK) request(ref(row))
                val wait = !mine && first == RoutineSourceRules.Refusal.CANNOT_CHECK && checking(row)
                SourceChoice(
                    kind, source, TriggerKindUi.shownName(kind, row.draft.name).ifBlank { env.kindName(kind) }, wait,
                    refusal(kind, row, mine, claims),
                )
            }
        }
    }

    // ---- edits ---------------------------------------------------------------------------------------------------

    fun rename(name: String) = edit(RoutineEdit.Rename(name.trim()))

    /** The configured servers, for the choice of the server row. */
    fun servers(): List<EditorServer> = env.servers()

    /** The servers to choose from; null, with the reason shown, when the server cannot be changed. */
    fun chooseServer(): List<EditorServer>? {
        val d = draft ?: return null
        // the pick is kept without its server and is read again on the draft's
        if (pick != null) {
            tell(EditorNotice.ServerWaitsForDevice)
            return null
        }
        if (d.actions.isNotEmpty()) {
            tell(EditorNotice.ServerLocked)
            return null
        }
        if (d.checks.any { it.check is RoutineCheck.SensorRange }) {
            tell(EditorNotice.SensorServerLocked)
            return null
        }
        val servers = env.servers()
        state[OFFERED] = JsonArray().also { list ->
            servers.forEach { s ->
                list.add(JsonObject().apply {
                    addProperty("id", s.id)
                    addProperty("name", s.name)
                })
            }
        }.toString()
        return servers
    }

    /** [index] is into what [chooseServer] offered; the configured servers may have changed since. */
    fun setServer(index: Int) {
        if (pick != null) return tell(EditorNotice.ServerWaitsForDevice)
        val offered = state[OFFERED] ?: return
        val chosen = JsonParser.parseString(offered).asJsonArray.map { it.asJsonObject }.getOrNull(index) ?: return
        val id = chosen.get("id")?.takeUnless { it.isJsonNull }?.asString
        val name = chosen.get("name")?.takeUnless { it.isJsonNull }?.asString
        val server = env.servers().firstOrNull { if (id.isNullOrEmpty()) it.name == name else it.id == id }
            ?: return tell(EditorNotice.ServerMissing)
        edit(RoutineEdit.SetServer(server.id, server.name))
    }

    fun addSource(kind: TriggerKind, source: String) {
        if (sourceChoices().any { it.kind == kind && it.source == source && it.refusal == null }) {
            edit(RoutineEdit.AddSource(kind, source))
        }
    }

    fun setEvents(key: Int, events: Set<TriggerEvent>) {
        if (events.isNotEmpty()) edit(RoutineEdit.SetEvents(key, events))
    }

    fun removeSource(key: Int) = remove(RoutineEdit.RemoveSource(key))
    fun removeCheck(key: Int) = remove(RoutineEdit.RemoveCheck(key))
    fun removeAction(key: Int) = remove(RoutineEdit.RemoveAction(key))

    private fun remove(removal: RoutineEdit) {
        notice = EditorNotice.Removed
        edit(removal)
    }

    fun undo() = edit(RoutineEdit.UndoRemove)

    fun addWindow() = edit(RoutineEdit.AddCheck(RoutineDefaults.window()))
    fun addWeekdays() = edit(RoutineEdit.AddCheck(RoutineDefaults.weekdays()))

    fun setTime(key: Int, start: Boolean, minute: Int) {
        val window = draft?.checks?.firstOrNull { it.key == key }?.check as? RoutineCheck.TimeWindow ?: return
        edit(RoutineEdit.ReplaceCheck(key, if (start) window.copy(startMinute = minute) else window.copy(endMinute = minute)))
    }

    fun setWeekdays(key: Int, days: Set<Int>) {
        val check = draft?.checks?.firstOrNull { it.key == key }?.check as? RoutineCheck.Weekdays ?: return
        edit(RoutineEdit.ReplaceCheck(key, check.copy(days = days)))
    }

    fun move(key: Int, by: Int) = edit(RoutineEdit.MoveAction(key, by))

    /** Whether the device picker may open, to add an action or, with [key], to replace a target. */
    fun beginPick(key: Int?): Boolean {
        val d = draft ?: return false
        if (pick != null) return false
        if (!env.hasServer(d.serverId, d.serverName)) {
            tell(EditorNotice.ServerMissing)
            return false
        }
        pendingRow = key
        return true
    }

    /** The picker answered. The device is read again, and only what may be commanded is added. */
    fun picked(idx: Int, name: String, isSceneOrGroup: Boolean) {
        if (pick != null) return
        read(Pick(pendingRow, idx, name, isSceneOrGroup))
        changed()
    }

    private fun read(p: Pick) {
        val d = draft ?: return
        pick = p
        state[PICK] = "${p.key ?: ""}|${p.idx}|${if (p.scene) 1 else 0}|${p.name}"
        env.readDevice(d.serverId, d.serverName, p.idx, p.scene) { answer -> answered(p, d.serverId, d.serverName, answer) }
    }

    private fun answered(p: Pick, serverId: String?, serverName: String?, answer: DeviceRead) {
        if (cleared || pick != p) return
        pick = null
        state[PICK] = null
        val d = draft ?: return
        if (d.serverId != serverId || d.serverName != serverName) return changed()
        val found = answer as? DeviceRead.Found
            ?: return tell(
                when (answer) {
                    DeviceRead.Missing -> EditorNotice.Refused(RoutineRefusal.MISSING)
                    DeviceRead.NoServer -> EditorNotice.ServerMissing
                    else -> EditorNotice.Unreadable
                }
            )
        val result = RoutineActionRules.commands(found.device, found.members, env.mapper)
        if (result !is RoutineActionRules.Result.Offered) {
            return tell(EditorNotice.Refused((result as RoutineActionRules.Result.Refused).reason))
        }
        reads[Ref(serverId, serverName, p.idx, p.scene)] = found
        val name = found.device.name?.takeIf { it.isNotBlank() } ?: p.name
        val key = p.key
        val start = RoutineDefaults.command(result.commands)
        if (key == null) {
            val added = d.nextKey
            update(RoutineEditReducer.reduce(d, RoutineEdit.AddAction(p.idx, name, p.scene, start)))
            if (draft?.actions?.any { it.key == added } == true && needsChoice(result)) open = OpenCommand(added)
        } else {
            val before = d.actions.firstOrNull { it.key == key }?.action
            update(RoutineEditReducer.reduce(d, RoutineEdit.ReplaceTarget(key, p.idx, name, p.scene, start)))
            val command = draft?.actions?.firstOrNull { it.key == key }?.action?.command
            val other = before != null && (before.idx != p.idx || before.isSceneOrGroup != p.scene)
            if (command != null && (command !in result.commands || (other && RoutineDefaults.COMMAND !in result.commands))) {
                open = OpenCommand(key)
            }
        }
        changed()
    }

    /** True when there is something to choose besides what a new action starts with. */
    private fun needsChoice(r: RoutineActionRules.Result.Offered) = r.commands != listOf(RoutineDefaults.COMMAND)

    private fun offered(key: Int): RoutineActionRules.Result.Offered? {
        val d = draft ?: return null
        val row = d.actions.firstOrNull { it.key == key } ?: return null
        val found = reads[ref(d, row)] as? DeviceRead.Found ?: return null
        return RoutineActionRules.commands(found.device, found.members, env.mapper) as? RoutineActionRules.Result.Offered
    }

    /** What can be chosen for an action; null, with a notice, when its device was not read or cannot be used. */
    fun commandChoice(key: Int): CommandChoice? {
        val offered = offered(key)
        if (offered == null) {
            val d = draft ?: return null
            val row = d.actions.firstOrNull { it.key == key } ?: return null
            val note = actionNote(d, row)
            tell(if (note is ActionNote.Refused) EditorNotice.Refused(note.reason) else EditorNotice.CheckFirst)
            return null
        }
        return CommandChoice(offered.commands, offered.levels, offered.colour)
    }

    /** The slider of a setpoint action, null when the device takes none. */
    fun setpointSpec(key: Int): SetpointSpec? {
        val d = draft ?: return null
        val control = offered(key)?.setpoint ?: return null
        val (min, max) = env.setpointBounds(d.serverId, d.serverName)
        return SetpointMath.spec(control, min, max)
    }

    /** The value a level or setpoint choice starts at. */
    fun startValue(key: Int, command: RoutineCommand): Double {
        val action = draft?.actions?.firstOrNull { it.key == key }?.action
        val stored = action?.value?.takeIf { action.command == command }
        if (command == RoutineCommand.SETPOINT) return stored ?: offered(key)?.setpoint?.value ?: Double.NaN
        return stored ?: DEFAULT_LEVEL
    }

    /** Takes a command that needs no value. */
    fun setCommand(key: Int, command: RoutineCommand) {
        if (command in offered(key)?.commands.orEmpty()) edit(RoutineEdit.SetCommand(key, command))
    }

    /** A command picked in the dialog. It waits when the device is still being read, as after the process died. */
    fun commandPicked(key: Int, command: RoutineCommand) = choose(key, command, null)

    /** A selector level picked in the dialog; waits like [commandPicked]. */
    fun levelPicked(key: Int, level: Int) = choose(key, RoutineCommand.SELECTOR_LEVEL, level)

    private fun choose(key: Int, command: RoutineCommand, level: Int?) {
        val action = draft?.actions?.firstOrNull { it.key == key }?.action ?: return
        state[CHOICE] = listOf(key, action.idx, action.isSceneOrGroup, command.name, level ?: "").joinToString("|")
        applyChoice()
    }

    private fun applyChoice() {
        val choice = state[CHOICE]?.split('|') ?: return
        val d = draft ?: return
        val key = choice[0].toInt()
        // the action it was made for, not one that took its place
        val row = d.actions.firstOrNull {
            it.key == key && it.action.idx == choice[1].toInt() && it.action.isSceneOrGroup == choice[2].toBoolean()
        }
        if (row != null && reads[ref(d, row)] == null) return
        state[CHOICE] = null
        if (row == null) return
        val offered = commandChoice(key) ?: return
        val command = RoutineCommand.valueOf(choice[3])
        val level = choice[4].toIntOrNull()
        when {
            command !in offered.commands -> tell(EditorNotice.CheckFirst)
            level != null -> setSelectorLevel(key, level)
            command == RoutineCommand.LEVEL || command == RoutineCommand.SETPOINT ||
                command == RoutineCommand.SELECTOR_LEVEL || command == RoutineCommand.COLOR -> {
                open = OpenCommand(key, command)
                changed()
            }
            else -> setCommand(key, command)
        }
    }

    /** A level or setpoint; command and value change together, so the draft is never left without one. */
    fun setValue(key: Int, command: RoutineCommand, value: Double) {
        val d = draft ?: return
        val withCommand = RoutineEditReducer.reduce(d, RoutineEdit.SetCommand(key, command))
        update(withCommand)
        edit(RoutineEdit.SetValue(key, value))
    }

    /** A colour from the sheet. Like [setValue] it needs no read device: the validation and the run judge it. */
    fun setColor(key: Int, color: String, brightness: Int) {
        if (RoutineColor.decode(color) == null || RoutineColor.brightness(brightness.toDouble()) == null) return
        edit(RoutineEdit.SetColor(key, color, brightness))
    }

    fun setSelectorLevel(key: Int, level: Int) {
        val option = offered(key)?.levels?.firstOrNull { it.level == level } ?: return
        val d = draft ?: return
        update(RoutineEditReducer.reduce(d, RoutineEdit.SetCommand(key, RoutineCommand.SELECTOR_LEVEL)))
        edit(RoutineEdit.SetSelectorLevel(key, option.level, option.label))
    }

    // ---- view ----------------------------------------------------------------------------------------------------

    private fun actionNote(d: RoutineDraft, row: ActionRow): ActionNote? {
        if (!env.hasServer(d.serverId, d.serverName)) return ActionNote.ServerMissing
        return when (val read = reads[ref(d, row)]) {
            null -> ActionNote.Checking
            DeviceRead.Missing -> ActionNote.Missing
            DeviceRead.NoServer -> ActionNote.ServerMissing
            DeviceRead.Offline -> ActionNote.NotChecked
            is DeviceRead.Found -> {
                val result = RoutineActionRules.commands(read.device, read.members, env.mapper)
                val name = read.device.name
                when {
                    result is RoutineActionRules.Result.Refused -> ActionNote.Refused(result.reason)
                    !name.isNullOrBlank() && name != row.action.name -> ActionNote.Renamed(name)
                    else -> null
                }
            }
        }
    }

    /** A missing server blocks only a save that is new or moves to it. */
    private fun serverBlocks(d: RoutineDraft): Boolean {
        if (env.hasServer(d.serverId, d.serverName)) return false
        val stored = d.baselineRoutine() ?: return true
        return stored.serverId != d.serverId || stored.serverName != d.serverName
    }

    /** A target that was read and is known to take nothing from a routine. */
    private fun guarded(d: RoutineDraft, row: ActionRow): Boolean =
        (actionNote(d, row) as? ActionNote.Refused)?.reason in GUARDS

    private fun issues(d: RoutineDraft): List<RoutineIssue> {
        val found = RoutineValidation.check(
            d, { row -> setpointSpec(row.key)?.let { it.min..it.maxValue } }, { row -> offered(row.key)?.commands },
            { row -> guarded(d, row) }, { row -> offered(row.key)?.colour },
        )
        return if (serverBlocks(d) && found.none { it.problem == RoutineIssue.Problem.NO_SERVER }) {
            found + RoutineIssue(RoutineIssue.Problem.NO_SERVER)
        } else found
    }

    fun view(): EditorView? {
        val d = draft ?: return null
        val issues = if (showIssues) issues(d) else emptyList()
        fun of(key: Int?) = issues.filter { it.key == key }.map { it.problem }
        val owned = owned(d)
        val claims = env.store.snapshot()
        val missing = !env.hasServer(d.serverId, d.serverName)
        val serverError = issues.any { it.problem == RoutineIssue.Problem.NO_SERVER }
        val actions = d.actions.mapIndexed { index, row ->
            ActionItem(
                row.key, row.action, actionNote(d, row), of(row.key), !missing && index > 0, !missing && index < d.actions.lastIndex, missing,
            )
        }
        val free = of(null)
        return EditorView(
            d.baseline == null, d.name,
            if (env.servers().size > 1 || missing || serverError) ServerLine(d.serverName, missing, serverError) else null,
            d.sources.map { s ->
                val note = sourceNote(s, owned, claims)
                SourceItem(
                    s.key, s.kind, shownName(s.kind, s.source), s.events.map { it.event }, note, of(s.key),
                    showIssues && s.routineSource !in owned && note != null && note != SourceNote.Checking,
                )
            },
            d.checks.map { CheckItem(it.key, it.check, of(it.key)) },
            actions,
            free.filter { it == RoutineIssue.Problem.NO_SOURCE },
            free.filter { it == RoutineIssue.Problem.NO_ACTION || it == RoutineIssue.Problem.TOO_MANY_ACTIONS },
            d.checks.none { it.check is RoutineCheck.TimeWindow },
            d.checks.none { it.check is RoutineCheck.Weekdays },
            !missing && pick == null && d.actions.size < nl.hnogames.domoticz.triggers.routine.Routine.MAX_ACTIONS,
            pick != null,
        )
    }

    // ---- save ----------------------------------------------------------------------------------------------------

    fun save() {
        if (finished || step != EditorStep.NONE) return
        attempt(confirmed = false)
    }

    private fun attempt(confirmed: Boolean) {
        val d = draft ?: return
        if (pick != null || state[CHOICE] != null || rereadingFor(d)) {
            step = EditorStep.NONE
            return tell(EditorNotice.StillReading)
        }
        // the triggers may have changed while editing
        rows = HashMap()
        readAll()
        val owned = owned(d)
        val claims = env.store.snapshot()
        val notes = d.sources.filter { it.routineSource !in owned }.mapNotNull { sourceNote(it, owned, claims) }
        val wrong = issues(d).isNotEmpty() || notes.any { it != SourceNote.Checking }
        if (wrong || notes.isNotEmpty()) {
            step = EditorStep.NONE
            if (!wrong) return tell(EditorNotice.StillReading)
            showIssues = true
            pointAtError = true
            changed()
            return
        }
        val diff = RoutineClaimDiff.of(d)
        if (!confirmed && (diff.added.isNotEmpty() || diff.removed.isNotEmpty())) {
            step = EditorStep.CLAIM
            changed()
            return
        }
        step = EditorStep.NONE
        val routine = d.toRoutine(savedName(d))
        when (val result = env.store.saveEdited(routine, d.baseline)) {
            is RoutineSave.Saved -> finished = true
            is RoutineSave.Changed -> {
                state[CURRENT] = result.current
                step = EditorStep.CHANGED
            }
            RoutineSave.Gone -> step = EditorStep.GONE
            RoutineSave.SourceUsed -> notice = EditorNotice.SourceUsed
            RoutineSave.Unreadable -> notice = EditorNotice.StoreUnreadable
            RoutineSave.Newer -> notice = EditorNotice.StoreNewer
            RoutineSave.Invalid, RoutineSave.CommitFailed -> notice = EditorNotice.NotSaved
        }
        changed()
    }

    private fun savedName(d: RoutineDraft) = RoutineDefaults.name(d) { shownName(it.kind, it.source) }

    /** What the claim dialog says, from the draft and the store as they are now. */
    fun claimSummary(): ClaimSummary? {
        val d = draft ?: return null
        val diff = RoutineClaimDiff.of(d)
        val held = if (diff.removed.isEmpty()) emptyList() else env.store.heldAfterSave(d.toRoutine(savedName(d)))
        fun lines(sources: List<RoutineSource>) = sources.mapNotNull { s ->
            val kind = TriggerKind.values().firstOrNull { it.name == s.kind } ?: return@mapNotNull null
            ClaimLine(kind, shownName(kind, s.source))
        }
        val stored = (env.store.list() as? RoutineList.Ok)?.entries.orEmpty()
            .filterIsInstance<RoutineEntry.Ready>().firstOrNull { it.routine.id == d.id }?.routine
        return ClaimSummary(
            lines(diff.added), lines(diff.removed - held.toSet()), lines(diff.removed.filter { it in held }),
            !(stored?.enabled ?: d.enabled),
        )
    }

    fun confirmClaim() {
        if (step != EditorStep.CLAIM) return
        attempt(confirmed = true)
    }

    /** Drops the edit and takes the stored routine. */
    fun reload() {
        if (step != EditorStep.CHANGED) return
        val id = draft?.id ?: return
        step = EditorStep.NONE
        showIssues = false
        // the dropped edit must not come back, also not when there is nothing to load and the process dies
        draft = null
        pick = null
        listOf(DRAFT, PICK, PENDING, CHOICE, CURRENT).forEach { state[it] = null }
        load(id)
        refresh()
    }

    fun overwrite() {
        if (step != EditorStep.CHANGED) return
        val d = draft ?: return
        step = EditorStep.NONE
        update(d.copy(baseline = state[CURRENT]))
        save()
    }

    fun saveAsNew() {
        if (step != EditorStep.GONE) return
        val d = draft ?: return
        step = EditorStep.NONE
        update(d.copy(baseline = null))
        save()
    }

    fun discard() {
        finished = true
        changed()
    }

    fun keepEditing() {
        step = EditorStep.NONE
        changed()
    }

    fun back() {
        if (draft?.isDirty != true) finished = true else step = EditorStep.DISCARD
        changed()
    }

    private companion object {
        const val DRAFT = "draft"
        const val PENDING = "pending_row"
        const val PICK = "pick"
        const val STEP = "step"
        const val CURRENT = "current"
        const val SHOW_ISSUES = "show_issues"
        const val DEFAULT_LEVEL = 50.0
        const val CHOICE = "choice"
        const val OFFERED = "servers"
        val GUARDS = setOf(RoutineRefusal.LOCK, RoutineRefusal.PROTECTED, RoutineRefusal.MEMBER_GUARDED)
    }
}
