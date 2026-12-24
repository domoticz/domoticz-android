package nl.hnogames.domoticz.ui.triggers.routine

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import nl.hnogames.domoticz.triggers.SceneBlock
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.Routine
import nl.hnogames.domoticz.triggers.routine.RoutineAction
import nl.hnogames.domoticz.triggers.routine.RoutineCheck
import nl.hnogames.domoticz.triggers.routine.RoutineChecks
import nl.hnogames.domoticz.triggers.routine.CodeLookup
import nl.hnogames.domoticz.triggers.routine.RoutineCode
import nl.hnogames.domoticz.triggers.routine.RoutineColor
import nl.hnogames.domoticz.triggers.routine.RoutineCommand
import nl.hnogames.domoticz.triggers.routine.RoutineConfirmation
import nl.hnogames.domoticz.ui.device.color.ColorLightMode
import nl.hnogames.domoticz.triggers.routine.RoutineEntry
import nl.hnogames.domoticz.triggers.routine.RoutineJson
import nl.hnogames.domoticz.triggers.routine.StarterMatch
import nl.hnogames.domoticz.triggers.routine.RoutineList
import nl.hnogames.domoticz.triggers.routine.RoutineNotes
import nl.hnogames.domoticz.triggers.routine.RoutineReason
import nl.hnogames.domoticz.triggers.routine.RoutineProblem
import nl.hnogames.domoticz.triggers.routine.RoutineRefusal
import nl.hnogames.domoticz.triggers.routine.RoutineSave
import nl.hnogames.domoticz.triggers.routine.RoutineSource
import nl.hnogames.domoticz.triggers.routine.RoutineStore
import nl.hnogames.domoticz.triggers.routine.SensorValues
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceUiMapper
import nl.hnogames.domoticz.ui.device.detail.SetpointMath
import nl.hnogames.domoticz.ui.device.detail.SetpointSpec
import nl.hnogames.domoticz.ui.triggers.AddTriggerState
import nl.hnogames.domoticz.ui.triggers.TriggerAddNfc
import nl.hnogames.domoticz.ui.triggers.TriggerAddQr
import nl.hnogames.domoticz.ui.triggers.TriggerKindUi
import nl.hnogames.domoticz.ui.triggers.TriggerRow
import nl.hnogames.domoticz.ui.triggers.TriggerServerState
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import org.json.JSONObject
import java.util.Locale
import java.util.UUID
import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.triggers.routine.RoutineMigration
import nl.hnogames.domoticz.triggers.routine.RoutineTrigger
import nl.hnogames.domoticz.triggers.routine.ClaimState
import nl.hnogames.domoticz.ui.triggers.TriggerKey

/** The editor's part in routines that have starters of their own. */
internal object RoutineStarters {
    /**
     * On: routines have replaced the trigger lists, which are converted at start. Off, such a routine neither registers
     * nor fires, so the editor neither opens nor makes one; the code for that stays until the old lists are removed.
     */
    const val OWN_STARTERS = true
}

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

    /** Makes a change of the stored routines with what it sets in motion. */
    fun <T> around(change: () -> T): T = change()

    /** A voice phrase as the matcher compares it. */
    fun normalize(phrase: String?): String = SpeechMatcher("", "", Locale.getDefault()).normalize(phrase)
    fun triggers(kind: TriggerKind): List<TriggerRow>

    /** The stored entry behind a row of [triggers], to read only. */
    fun entry(kind: TriggerKind, key: TriggerKey): Any?
    fun kindName(kind: TriggerKind): String
    fun servers(): List<EditorServer>
    fun activeServer(): EditorServer?
    fun hasServer(id: String?, name: String?): Boolean

    /** The temperature set preferences of the unit of a server, as minimum and maximum. */
    fun setpointBounds(serverId: String?, serverName: String?): Pair<Double, Double>

    /** The signs of the units of a server. */
    fun sensorUnits(serverId: String?, serverName: String?): SensorValues.Units = SensorValues.Units()

    /** The master switch of a kind of trigger. */
    fun kindEnabled(kind: TriggerKind): Boolean = true

    /** [done] is called once, on the main thread. */
    fun readDevice(serverId: String?, serverName: String?, idx: Int, isSceneOrGroup: Boolean, done: (DeviceRead) -> Unit)
}

/** The part of the saved instance state the editor uses. */
interface EditorState {
    operator fun get(key: String): String?
    operator fun set(key: String, value: String?)
}

/** The dialog the editor is waiting on. */
enum class EditorStep { NONE, CLAIM, CHANGED, GONE, DISCARD, GUARD, CODE_LOST }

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

    /** A routine for a lock or protected device is not tested: a test sends for real. */
    object NoTest : EditorNotice()
    object ServerWaitsForDevice : EditorNotice()
    object SourceUsed : EditorNotice()

    /** A trigger that is not converted yet uses a starter; the draft stays. */
    object OldTrigger : EditorNotice()

    /** The routine [routine] already answers to this phrase. */
    data class PhraseTaken(val routine: String) : EditorNotice()

    /** A trigger that was to be added from the add flow cannot start a routine. */
    data class SourceRefused(val reason: RoutineSourceRules.Refusal) : EditorNotice()
    object StoreUnreadable : EditorNotice()
    object StoreNewer : EditorNotice()
    object NotSaved : EditorNotice()
    object Removed : EditorNotice()
    object CheckFirst : EditorNotice()

    /** The picked device has no number a condition could be made on. */
    object NoSensorValue : EditorNotice()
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

    /** The sensor no longer reports a number in the stored field. */
    object NoValue : ActionNote()

    /** Night offsets so large that in some season there is no night, or one of a whole day. */
    object LongOffsets : ActionNote()

    /**
     * The target may be a lock or protected, and the routine was not confirmed for the command and the starters it has
     * now. Apart from [Refused]: a confirmation can solve this.
     */
    object NeedsConfirmation : ActionNote()
}

sealed class SourceNote {
    object Missing : SourceNote()

    /** A converted starter with nothing left to start on. */
    object Lost : SourceNote()
    object Checking : SourceNote()
    data class Refused(val reason: RoutineSourceRules.Refusal) : SourceNote()
}

/** Why a trigger that is there will not start the routine. */
enum class SourceOff { TRIGGER, KIND }

/** [name] is null when no stored trigger has the source. */
/** [blocked]: the note is why the routine was not saved. */
data class SourceItem(
    val key: Int, val kind: TriggerKind, val name: String?, val events: List<TriggerEvent>,
    val note: SourceNote?, val issues: List<RoutineIssue.Problem>, val blocked: Boolean = false,
    val off: SourceOff? = null,
    /** A starter of the routine's own, which can be renamed and switched off here. */
    val own: Boolean = false,
    val enabled: Boolean = true,
    /** The other routines the same thing starts. */
    val alsoUsedBy: List<String> = emptyList(),
)

/** [current] and [note] are about the device of a sensor check. */
data class CheckItem(
    val key: Int, val check: RoutineCheck, val issues: List<RoutineIssue.Problem>,
    val current: SensorValues.Value? = null, val note: ActionNote? = null,
)

/** What the menu of an action can offer. */
enum class ActionOp { COMMAND, REPLACE, CODE, UP, DOWN, REMOVE }

/** What is known of the code of an action. The code itself is never shown again. */
/** LOST: a change was made and not saved when the process died; the code itself is never kept. */
enum class CodeStatus { NONE, SAVED, ENTERED, REMOVING, LOST }

data class ActionItem(
    val key: Int, val action: nl.hnogames.domoticz.triggers.routine.RoutineAction, val note: ActionNote?,
    val issues: List<RoutineIssue.Problem>, val canUp: Boolean, val canDown: Boolean, val readOnly: Boolean,
    /** Null when the target takes no code. */
    val code: CodeStatus? = null,
    /** The device was not read, so it cannot be told whether it is a lock or protected. */
    val unread: Boolean = false,
    /** See [CodeStatus.SAVED]: the server of a code that the active one is not. */
    val codeServer: String? = null,
) {
    /** [readOnly] takes what needs the server; removing does not, and without it the server could not be changed. */
    val ops: List<ActionOp>
        get() = listOfNotNull(
            ActionOp.COMMAND.takeUnless { readOnly }, ActionOp.REPLACE.takeUnless { readOnly },
            ActionOp.CODE.takeIf { code != null && !readOnly },
            ActionOp.UP.takeIf { canUp }, ActionOp.DOWN.takeIf { canDown }, ActionOp.REMOVE,
        )
}

/** A trigger that can be added, or why not. */
data class SourceChoice(
    val kind: TriggerKind, val source: String, val name: String, val checking: Boolean,
    val refusal: RoutineSourceRules.Refusal?,
    val alsoUsedBy: List<String> = emptyList(),
    /** The routine a voice phrase belongs to, so it cannot be added. */
    val phraseUsedBy: String? = null,
)

/** A trigger named in the claim dialog; [name] is null when it no longer exists. */
data class ClaimLine(val kind: TriggerKind, val name: String?)

data class ClaimSummary(
    val stops: List<ClaimLine>, val returns: List<ClaimLine>, val held: List<ClaimLine>, val disabled: Boolean,
)

data class ServerLine(val name: String?, val missing: Boolean, val error: Boolean, val active: Boolean = false)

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
    val canAddNight: Boolean,
    val canAddSensor: Boolean,
    val canAddAction: Boolean,
    val reading: Boolean,
    /** Why the routine was left off, see [RoutineReason]. */
    val reason: RoutineReason? = null,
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
    val ownStarters: Boolean = RoutineStarters.OWN_STARTERS,
    private val changed: () -> Unit,
) {
    private data class Ref(val serverId: String?, val serverName: String?, val idx: Int, val scene: Boolean)
    private data class Pick(val key: Int?, val idx: Int, val name: String, val scene: Boolean, val sensor: Boolean = false)

    /** A read device; no entry: never asked; null value: asked, no answer yet. */
    private val reads = HashMap<Ref, DeviceRead?>()

    /** Devices that are read once more; the earlier answer stands until the new one is there. */
    private val rereading = HashSet<Ref>()

    /** Devices whose last read got no answer: their earlier one is kept, but its value is old. */
    private val stale = HashSet<Ref>()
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

    /**
     * The kinds this save gave the routine a starter of, when it has starters of its own: only their master switches are
     * the save's business. One that was switched off later stays off.
     */
    var startKinds: List<TriggerKind> = emptyList()
        private set
    private var savedId: String? = null

    /** What to do with the master switches that are off, once [finished]. */
    internal fun masterPlan(masterOn: (TriggerKind) -> Boolean): RoutineMasterPlan =
        RoutineMasterPlan.of(startKinds.filterNot(masterOn), storedRoutines().filter { it.id != savedId })

    /** A number of a condition to ask for, once. */
    var prompt: CheckPrompt? = null
        private set

    /** The fields to choose from for a picked sensor, once. */
    var fieldChoice: List<String>? = null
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
        // the process died with the question open: nothing was agreed to, so saving asks again
        if (step == EditorStep.GUARD || step == EditorStep.CODE_LOST) step = EditorStep.NONE
        draft = RoutineDraftJson.read(state[DRAFT])
        if (draft == null) {
            if (routineId == null) {
                val server = env.activeServer()
                update(RoutineDraft.new(server?.id, server?.name))
            } else load(routineId)
        }
        refresh()
        state[PICK]?.split('|', limit = 4)?.takeIf { it.size == 4 }?.let {
            read(Pick(it[0].toIntOrNull(), it[1].toIntOrNull() ?: return@let, it[3], it[2] == "1", it[2] == SENSOR_PICK))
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
                    entry is RoutineEntry.Ready && entry.routine.usesSchema2 && !ownStarters -> closed = EditorClosed.NEWER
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
        applyWanted()
        changed()
    }

    /** The screen is gone for good; answers still to come change nothing. */
    fun clear() {
        cleared = true
        forgetCodes()
    }

    // ---- codes ---------------------------------------------------------------------------------------------------

    /** A code typed or removed and not saved yet, with what it was for. Only in memory: never in [state] or a draft. */
    private class PendingCode(
        val idx: Int, val scene: Boolean, val serverId: String?, val serverName: String?, val code: String?,
    ) {
        override fun toString() = "PendingCode"
    }

    private val pendingCodes = HashMap<Int, PendingCode>()

    /** What stands in the open code dialog, kept here over a rotation. */
    var codeTyping = ""

    private fun forgetCodes() {
        pendingCodes.clear()
        codeChanges = emptyMap()
        codeTyping = ""
    }

    /**
     * The rows with a code change that is not saved yet, with the device it is for; never the code. It outlives the
     * process, so a change that was lost with it is asked for again.
     */
    private var codeChanges: Map<Int, String>
        get() = state[CODE_CHANGES]?.split(';')?.mapNotNull {
            val key = it.substringBefore(':').toIntOrNull() ?: return@mapNotNull null
            key to it.substringAfter(':')
        }?.toMap().orEmpty()
        set(value) {
            state[CODE_CHANGES] = value.entries.joinToString(";") { "${it.key}:${it.value}" }.ifEmpty { null }
        }

    private fun device(a: RoutineAction) = "${a.idx}:${a.isSceneOrGroup}"

    private fun codeLost(row: ActionRow) = row.key !in pendingCodes && codeChanges[row.key] == device(row.action)

    /** The yes to saving without a lost code change. */
    private var codeLossAccepted = false

    /** The names of the devices whose code change was lost. */
    fun lostCodeNames(): List<String> = draft?.actions.orEmpty().filter(::codeLost).map { it.action.name }

    fun confirmCodeLost() {
        if (step != EditorStep.CODE_LOST) return
        step = EditorStep.NONE
        codeLossAccepted = true
        attempt(confirmed = false)
    }

    /** A code is dropped with its device or server; a removed row keeps it, for the undo. */
    private fun dropStaleCodes(d: RoutineDraft) {
        val stale = pendingCodes.filter { (key, pending) ->
            val action = d.actions.firstOrNull { it.key == key }?.action ?: return@filter false
            action.idx != pending.idx || action.isSceneOrGroup != pending.scene ||
                !d.activeServer && (d.serverId != pending.serverId || d.serverName != pending.serverName)
        }.keys.toSet()
        if (stale.isEmpty()) return
        pendingCodes.keys.removeAll(stale)
        codeChanges = codeChanges - stale
    }

    private fun codeStatus(d: RoutineDraft, row: ActionRow): CodeStatus? {
        if (!ownStarters) return null
        pendingCodes[row.key]?.let { return if (it.code == null) CodeStatus.REMOVING else CodeStatus.ENTERED }
        if (codeLost(row)) return CodeStatus.LOST
        if (env.store.hasCode(d.toRoutine(), row.action)) return CodeStatus.SAVED
        val read = reads[ref(d, row)] as? DeviceRead.Found
        // a device that cannot be read may be protected
        val takes = read?.device?.isProtected ?: RoutineConfirmation.wasAllowed(d.baselineRoutine(), row.action)
        return CodeStatus.NONE.takeIf { takes }
    }

    /**
     * For a routine of the active server: the server a stored code is for, when that is not the active one, so that the
     * code is not sent now.
     */
    private fun otherCodeServer(d: RoutineDraft, row: ActionRow): String? {
        if (!d.activeServer || codeStatus(d, row) != CodeStatus.SAVED) return null
        val routine = d.toRoutine()
        val active = env.activeServer()
        if (env.store.code(routine, row.action, active?.id, active?.name) is CodeLookup.Send) return null
        return env.store.codeServer(routine, row.action)
    }

    /** The code for the action of row [key], to store with the routine; null removes the stored one. */
    fun setCode(key: Int, code: String?) {
        codeTyping = ""
        if (!ownStarters || code?.isEmpty() == true) return
        var d = draft ?: return
        val row = d.actions.firstOrNull { it.key == key } ?: return
        val active = if (d.activeServer) env.activeServer() ?: return tell(EditorNotice.ServerMissing) else null
        if (code == null) {
            if (!env.store.hasCode(d.toRoutine(), row.action)) {
                pendingCodes.remove(key)
                codeChanges = codeChanges - key
                return changed()
            }
        } else if (row.action.id == null) {
            // a code is stored under the id of its action
            val named = row.copy(action = row.action.copy(id = UUID.randomUUID().toString()))
            d = d.copy(actions = d.actions.map { if (it.key == key) named else it })
            update(d)
        }
        pendingCodes[key] = PendingCode(
            row.action.idx, row.action.isSceneOrGroup, if (d.activeServer) active?.id else d.serverId,
            if (d.activeServer) active?.name else d.serverName, code,
        )
        codeChanges = codeChanges + (key to device(row.action))
        changed()
    }

    private fun codesToSave(d: RoutineDraft): Map<String, RoutineCode?> = d.actions.mapNotNull { row ->
        val pending = pendingCodes[row.key] ?: return@mapNotNull null
        val id = row.action.id ?: return@mapNotNull null
        id to pending.code?.let { RoutineCode(pending.idx, pending.scene, pending.serverId, pending.serverName, it) }
    }.toMap()

    fun noticeShown() {
        notice = null
    }

    fun openShown() {
        open = null
    }

    fun promptShown() {
        prompt = null
    }

    fun fieldChoiceShown() {
        fieldChoice = null
    }

    fun errorShown() {
        pointAtError = false
    }

    /** The draft as a routine to test, without saving it. Null, with the reason shown, when it is not valid. */
    fun testRoutine(): Routine? {
        val d = draft ?: return null
        if (pick != null || state[CHOICE] != null || state[WANTED] != null) {
            tell(EditorNotice.StillReading)
            return null
        }
        if (issues(d).isNotEmpty()) {
            showIssues = true
            pointAtError = true
            changed()
            return null
        }
        // a test sends for real, so a lock or protected device is left to the saved routine
        if (ownStarters && d.actions.any {
                guardedDevice(d, it) == true || it.action.unconfirmed ||
                    RoutineConfirmation.wasAllowed(d.baselineRoutine(), it.action) && guardedDevice(d, it) != false
            }
        ) {
            tell(EditorNotice.NoTest)
            return null
        }
        return d.toRoutine()
    }

    private fun update(d: RoutineDraft) {
        dropStaleCodes(d)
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

    private fun ownRow(kind: TriggerKind, source: String) =
        draft?.sources?.firstOrNull { it.kind == kind && it.source == source && it.isOwn }

    private fun shownName(kind: TriggerKind, source: String): String? =
        ownRow(kind, source)?.let(::ownName) ?: storedName(kind, source)

    private fun ownName(row: SourceRow) =
        TriggerKindUi.shownName(row.kind, row.name.orEmpty()).ifBlank { env.kindName(row.kind) }

    private fun storedName(kind: TriggerKind, source: String): String? = row(kind, source)?.let {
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
                if (answer == DeviceRead.Offline) stale.add(ref) else stale.remove(ref)
                answered(ref, if (answer == DeviceRead.Offline && known is DeviceRead.Found) known else answer)
            }
        }
    }

    private fun answered(ref: Ref, answer: DeviceRead) {
        reads[ref] = answer
        applyChoice()
        applyWanted()
        changed()
    }

    /** True while a device this draft depends on is read once more. */
    private fun rereadingFor(d: RoutineDraft): Boolean {
        val owned = owned(d)
        return d.actions.any { ref(d, it) in rereading } || d.sources.filter { it.routineSource !in owned }.any { s ->
            row(s.kind, s.source)?.let { ref(it) in rereading } == true
        }
    }

    private fun ref(d: RoutineDraft, check: RoutineCheck.SensorRange) = Ref(d.serverId, d.serverName, check.idx, false)

    private fun readAll() {
        val d = draft ?: return
        d.actions.forEach { request(ref(d, it)) }
        d.checks.forEach { row -> (row.check as? RoutineCheck.SensorRange)?.let { request(ref(d, it)) } }
        // the device of a condition that is still being made, for its unit and value
        entry()?.takeIf { it.idx != 0 }?.let { request(Ref(it.serverId, it.serverName, it.idx, false)) }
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
        val shared = ownStarters && kind != TriggerKind.SPEECH
        // another routine has taken it over: its old action runs no more, so only the starter is copied
        if (shared && !owned && claims.isClaimed(kind, source) == ClaimState.CLAIMED &&
            RoutineStarterRules.copy(storedRoutines(), kind, source).isNotEmpty()
        ) return null
        val found = if (row.draft.hasDevice) reads[ref(row)] as? DeviceRead.Found else null
        return RoutineSourceRules.refusal(
            kind, row.draft, rows(kind).count { it.draft.runId == row.draft.runId }, claims.isClaimed(kind, source), owned,
            found?.device, found?.members,
            row.serverState == TriggerServerState.UnscopedFollowsActive && env.servers().size > 1, shared,
        )
    }

    /** True while the device of a trigger that is not yet the routine's is being read. */
    private fun checking(row: TriggerRow) = row.draft.hasDevice && ref(row).let { it in reads && reads[it] == null }

    private fun sourceNote(row: SourceRow, owned: Set<RoutineSource>, claims: nl.hnogames.domoticz.triggers.routine.RoutineSnapshot): SourceNote? {
        if (row.isOwn) return SourceNote.Lost.takeIf { RoutineNotes.isLost(row.source, row.data) }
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
        val routines = if (ownStarters) storedRoutines() else emptyList()
        val listed = TriggerKind.values().flatMap { kind ->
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
                ).let { choice ->
                    val starter = if (ownStarters) listStarters(kind, row, routines).firstOrNull() else null
                    if (starter == null) choice else {
                        val names = RoutineStarterRules.alsoUsedBy(routines, d.id, starter, env::normalize)
                        if (kind != TriggerKind.SPEECH) choice.copy(alsoUsedBy = names)
                        else choice.copy(phraseUsedBy = names.firstOrNull())
                    }
                }
            }
        }
        return if (ownStarters) listed + starterChoices(d, routines, listed) else listed
    }

    /** The starters of other routines that no list entry stands for. */
    private fun starterChoices(d: RoutineDraft, routines: List<Routine>, listed: List<SourceChoice>): List<SourceChoice> {
        val taken = (d.sources.map { it.routineSource } + listed.map { RoutineSource(it.kind.name, it.source) }).toSet()
        return routines.filter { it.id != d.id }.flatMap { it.triggers }
            .filter { (it.name != null || it.data != null) && !RoutineNotes.isLost(it.source, it.data) }
            .filter { RoutineSource(it.kind.name, it.source) !in taken }
            .distinctBy { it.kind to it.source }
            .sortedBy { it.kind.ordinal }
            .map { starter ->
                val names = RoutineStarterRules.alsoUsedBy(routines, d.id, starter, env::normalize)
                val choice = SourceChoice(
                    starter.kind, starter.source, starter.name.orEmpty().ifBlank { env.kindName(starter.kind) }, false, null,
                )
                if (starter.kind != TriggerKind.SPEECH) choice.copy(alsoUsedBy = names)
                else choice.copy(phraseUsedBy = names.firstOrNull())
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
        val choice = sourceChoices().firstOrNull { it.kind == kind && it.source == source && it.refusal == null }
        if (choice != null) {
            choice.phraseUsedBy?.let { return tell(EditorNotice.PhraseTaken(it)) }
            if (ownStarters) return copyStarter(kind, source)
            val replaced = replaced()
            replacing = null
            edit(
                if (replaced == null) RoutineEdit.AddSource(kind, source)
                else RoutineEdit.ReplaceSource(replaced, kind, source)
            )
        }
    }

    /** The stored trigger of [row] as starters, one per event. */
    private fun listStarters(kind: TriggerKind, row: TriggerRow, routines: List<Routine>): List<RoutineTrigger> =
        env.entry(kind, row.draft.key)?.let { RoutineMigration.starters(kind, it, sources(routines), env::normalize) }
            .orEmpty().map { it.copy(source = row.draft.runId.orEmpty()) }

    private fun sources(routines: List<Routine>): Set<RoutineSource> =
        routines.flatMap { r -> r.triggers.map { RoutineSource(it.kind.name, it.source) } }.toSet()

    /** Gives the routine its own copy of a stored trigger: as another routine has it, else as the list has it. */
    private fun copyStarter(kind: TriggerKind, source: String) {
        val routines = storedRoutines()
        val kept = RoutineStarterRules.copy(routines, kind, source).filter { it.name != null || it.data != null }
        val starters = kept.ifEmpty {
            val row = row(kind, source) ?: return
            listStarters(kind, row, routines).filter { it.event in RoutineDefaults.events(kind).map { e -> e.event } }
        }
        addStarter(starters)
    }

    /** What the add flow captured, without storing it in the lists. */
    fun starterCaptured(kind: TriggerKind, entry: Any) {
        if (!ownStarters) return
        val d = draft ?: return
        rows = HashMap()
        val stored = storedRoutines()
        val all = stored + d.toRoutine()
        var starters = RoutineMigration.starters(kind, entry, sources(all), env::normalize)
            .filter { it.event in RoutineDefaults.events(kind).map { e -> e.event } }
        val first = starters.firstOrNull() ?: return tell(EditorNotice.SourceRefused(RoutineSourceRules.Refusal.NO_ID))
        RoutineStarterRules.phraseTaken(stored, d.id, first, env::normalize)?.let {
            return tell(EditorNotice.PhraseTaken(it))
        }
        if (kind == TriggerKind.GEOFENCE) {
            val listed = rows(kind).mapNotNull { it.draft.runId?.toIntOrNull() }
            val id = RoutineStarterRules.newPlaceId(all, listed, blockedRoutines()).toString()
            starters = starters.map { it.copy(source = id) }
        }
        if (kind == TriggerKind.BEACON) {
            val wanted = first.data?.get("region")?.takeIf { it.isJsonPrimitive }?.asString ?: first.name.orEmpty()
            val region = RoutineStarterRules.regionName(
                wanted, first.source, all, rows(kind).map { it.draft.name to it.draft.runId.orEmpty() }, blockedRoutines(),
            )
            starters = starters.map { t ->
                t.copy(data = (t.data?.deepCopy() ?: JsonObject()).apply { addProperty("region", region) })
            }
        }
        addStarter(starters)
    }

    /** A tag or code that was scanned and is not known: it becomes a starter of this new routine, once. */
    fun captureScanned(kind: TriggerKind, source: String) {
        if (!ownStarters || draft == null || state[SCANNED] != null) return
        state[SCANNED] = "1"
        val captured = AddTriggerState(kind = kind, captured = source)
        val server = env.activeServer()
        val entry: Any = when (kind) {
            TriggerKind.QR -> {
                if (!TriggerAddQr.isValidId(source)) return
                val named = captured.copy(name = TriggerAddQr.suggestion(captured).ifBlank { env.kindName(kind) })
                TriggerAddQr.entry(named, server?.id, server?.name, null, false)
            }
            TriggerKind.NFC -> {
                val named = captured.copy(name = TriggerAddNfc.suggestion(captured).ifBlank { env.kindName(kind) })
                TriggerAddNfc.entry(named, server?.id, server?.name, null, false)
            }
            else -> return
        }
        starterCaptured(kind, entry)
    }

    private fun addStarter(starters: List<RoutineTrigger>) {
        val first = starters.firstOrNull() ?: return
        val replaced = replaced()
        replacing = null
        val row = SourceRow(
            0, first.kind, first.source, starters.map { EventRow(it.event, it.extra.deepCopy()) },
            first.name, true, first.data?.deepCopy(),
        )
        edit(RoutineEdit.AddStarter(row, replaced))
    }

    fun setStarterEnabled(key: Int, enabled: Boolean) {
        if (ownStarters) edit(RoutineEdit.SetStarterEnabled(key, enabled))
    }

    fun renameStarter(key: Int, name: String) {
        val d = draft ?: return
        if (!ownStarters) return
        val rename = RoutineEdit.RenameStarter(key, name)
        val renamed = RoutineEditReducer.reduce(d, rename)
        StarterMatch.newPhraseTaken(d.toRoutine(), renamed.toRoutine(), storedRoutines(), env::normalize)
            ?.let { return tell(EditorNotice.PhraseTaken(it)) }
        edit(rename)
    }

    /** The row whose missing trigger the next added one takes the place of; null to add one. */
    private var replacing: Int?
        get() = state[REPLACING]?.toIntOrNull()
        set(value) {
            state[REPLACING] = value?.toString()
        }

    /** A trigger is about to be chosen, to add it or, with [key], to replace a missing one. */
    fun chooseSource(key: Int?) {
        replacing = key
    }

    /** [replacing], as long as that row is still there and its trigger still missing. */
    private fun replaced(): Int? {
        val key = replacing ?: return null
        return draft?.sources?.firstOrNull { it.key == key && row(it.kind, it.source) == null }?.key
    }

    /** Whether leaving loses anything. */
    val unsaved: Boolean get() = draft?.isDirty == true || pendingCodes.isNotEmpty() || lostCodeNames().isNotEmpty()

    /** True once a trigger was made from here: it stays stored when the routine is discarded. */
    val madeTrigger: Boolean get() = state[MADE] == "1"

    /** Set by [save]: a trigger made here is stored but the saved routine does not have it. */
    var leftTrigger = false
        private set

    /** The add flow stored a new trigger under [source]. */
    fun triggerAdded(kind: TriggerKind, source: String?) {
        state[MADE] = "1"
        val made = "${kind.name}|${source.orEmpty()}"
        val before = state[MADE_SOURCES]?.split('\n').orEmpty()
        if (made !in before) state[MADE_SOURCES] = (before + made).joinToString("\n")
        if (source != null) useTrigger(kind, source) else refresh()
    }

    /** The add flow found this trigger already stored; one without a run id cannot start a routine. */
    fun openExisting(kind: TriggerKind, source: String?) {
        if (source.isNullOrEmpty()) {
            notice = EditorNotice.SourceRefused(RoutineSourceRules.Refusal.NO_ID)
            changed()
        } else useTrigger(kind, source)
    }

    /** Adds the trigger the add flow ended on, once the device it may be linked to is read. */
    fun useTrigger(kind: TriggerKind, source: String) {
        rows = HashMap()
        state[WANTED] = "${kind.name}|$source"
        applyWanted()
        changed()
    }

    private fun wanted(): Pair<TriggerKind, String>? {
        val parts = state[WANTED]?.split('|', limit = 2) ?: return null
        val kind = TriggerKind.values().firstOrNull { it.name == parts[0] } ?: return null
        return kind to (parts.getOrNull(1) ?: return null)
    }

    private fun applyWanted() {
        val (kind, source) = wanted() ?: return
        val d = draft ?: return
        val choice = sourceChoices().firstOrNull { it.kind == kind && it.source == source }
        // a device that answers at once has added it from within the call above
        if (wanted() == null) return
        if (choice?.checking == true) return
        state[WANTED] = null
        val refused = choice?.refusal
        when {
            refused != null -> tell(EditorNotice.SourceRefused(refused))
            choice != null -> addSource(kind, source)
            // already in the routine: it may still be the answer to a missing one
            d.sources.any { it.kind == kind && it.source == source } -> replaced()?.let {
                replacing = null
                remove(RoutineEdit.RemoveSource(it))
            }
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

    // ---- night and sensor conditions -----------------------------------------------------------------------------

    fun addNight() = edit(RoutineEdit.AddCheck(RoutineCheck.Night()))

    private fun check(key: Int): RoutineCheck? = draft?.checks?.firstOrNull { it.key == key }?.check

    fun startOffset(key: Int, start: Boolean) {
        val d = draft ?: return
        if (check(key) !is RoutineCheck.Night) return
        // the answer to a sensor pick would take the place of this question
        if (pick != null) return tell(EditorNotice.StillReading)
        ask(CheckEntry(if (start) CheckStep.NIGHT_START else CheckStep.NIGHT_END, key, d.serverId, d.serverName))
    }

    fun startRange(key: Int) = change(key, CheckStep.MIN)

    fun startAge(key: Int) = change(key, CheckStep.AGE)

    private fun change(key: Int, step: CheckStep) {
        val d = draft ?: return
        val c = check(key) as? RoutineCheck.SensorRange ?: return
        if (pick != null) return tell(EditorNotice.StillReading)
        val current = current(d, c)
        ask(
            CheckEntry(
                step, key, d.serverId, d.serverName, c.idx, c.name, c.field, c.min, c.max,
                current?.unit.orEmpty(), current?.value,
            )
        )
    }

    private fun current(d: RoutineDraft, c: RoutineCheck.SensorRange): SensorValues.Value? {
        val ref = ref(d, c)
        val found = reads[ref] as? DeviceRead.Found ?: return null
        if (ref in stale) return null
        return value(d, found.device, c.field)
    }

    private fun row(device: DevicesInfo): JSONObject? = runCatching { JSONObject(device.jsonObject) }.getOrNull()

    private fun value(d: RoutineDraft, device: DevicesInfo, field: String): SensorValues.Value? =
        row(device)?.let { SensorValues.value(it, field, env.sensorUnits(d.serverId, d.serverName)) }

    /** The sensor picker answered. The device is read again for the values it has. */
    fun sensorPicked(idx: Int, name: String) {
        if (pick != null) return
        read(Pick(null, idx, name, scene = false, sensor = true))
        changed()
    }

    private fun sensorRead(p: Pick, d: RoutineDraft, found: DeviceRead.Found) {
        reads[Ref(d.serverId, d.serverName, p.idx, false)] = found
        stale.remove(Ref(d.serverId, d.serverName, p.idx, false))
        val fields = row(found.device)?.let { SensorValues.fields(it, env.sensorUnits(d.serverId, d.serverName)) }
        if (fields.isNullOrEmpty()) return tell(EditorNotice.NoSensorValue)
        val name = found.device.name?.takeIf { it.isNotBlank() } ?: p.name
        val entry = CheckEntry(CheckStep.FIELD, null, d.serverId, d.serverName, p.idx, name)
        if (fields.size == 1) chosen(entry, fields.single())
        else {
            keep(entry)
            // a number asked before this must not answer it
            nextSeq()
            fieldChoice = fields
            changed()
        }
    }

    fun fieldPicked(field: String) {
        val entry = entry()?.takeIf { it.step == CheckStep.FIELD } ?: return
        if (field in SensorValues.FIELDS) chosen(entry, field)
    }

    private fun chosen(entry: CheckEntry, field: String) {
        val d = draft ?: return
        val found = reads[Ref(entry.serverId, entry.serverName, entry.idx, false)] as? DeviceRead.Found
        val current = found?.let { value(d, it.device, field) }
        ask(entry.copy(step = CheckStep.MIN, field = field, unit = current?.unit.orEmpty(), current = current?.value))
    }

    private fun ask(entry: CheckEntry, error: CheckInputError? = null, typed: String? = null) {
        keep(entry)
        val night = entry.key?.let(::check) as? RoutineCheck.Night
        val age = (entry.key?.let(::check) as? RoutineCheck.SensorRange)?.maxAgeSeconds
            ?: RoutineCheck.SensorRange.DEFAULT_MAX_AGE_SECONDS
        val prefill = typed ?: when (entry.step) {
            CheckStep.FIELD -> ""
            CheckStep.MIN -> RoutineCheckInput.plain(entry.min)
            CheckStep.MAX -> RoutineCheckInput.plain(entry.max)
            CheckStep.AGE -> RoutineCheckInput.plain(age / 3600.0)
            CheckStep.NIGHT_START -> night?.sunsetOffsetMin?.toString().orEmpty()
            CheckStep.NIGHT_END -> night?.sunriseOffsetMin?.toString().orEmpty()
        }
        val seq = nextSeq()
        prompt = CheckPrompt(entry.step, seq, entry.name, prefill, entry.unit, entry.current, error)
        changed()
    }

    private fun nextSeq(): Int = ((state[SEQ]?.toIntOrNull() ?: 0) + 1).also { state[SEQ] = it.toString() }

    /** The answer to the [prompt] with [seq]; one to an older question changes nothing. */
    fun valueEntered(seq: Int, text: String) {
        if (seq != state[SEQ]?.toIntOrNull()) return
        val entry = entry() ?: return
        val d = draft ?: return
        state[ENTRY] = null
        // the server or the row it was asked for may be another by now
        if (d.serverId != entry.serverId || d.serverName != entry.serverName) return
        val old = entry.key?.let(::check)
        val night = entry.step == CheckStep.NIGHT_START || entry.step == CheckStep.NIGHT_END
        if (entry.key != null && (if (night) old !is RoutineCheck.Night
            else (old as? RoutineCheck.SensorRange)?.let { it.idx == entry.idx && it.field == entry.field } != true)
        ) return
        when (entry.step) {
            CheckStep.FIELD -> Unit
            CheckStep.NIGHT_START, CheckStep.NIGHT_END -> {
                val minutes = RoutineCheckInput.offset(text) ?: return ask(entry, CheckInputError.OFFSET, text)
                val check = old as RoutineCheck.Night
                edit(
                    RoutineEdit.ReplaceCheck(
                        entry.key!!,
                        if (entry.step == CheckStep.NIGHT_START) check.copy(sunsetOffsetMin = minutes)
                        else check.copy(sunriseOffsetMin = minutes),
                    )
                )
            }
            CheckStep.MIN -> {
                val bound = RoutineCheckInput.bound(text) ?: return ask(entry, CheckInputError.NUMBER, text)
                ask(entry.copy(step = CheckStep.MAX, min = bound.value))
            }
            CheckStep.MAX -> {
                val max = (RoutineCheckInput.bound(text) ?: return ask(entry, CheckInputError.NUMBER, text)).value
                val min = entry.min
                when {
                    min == null && max == null -> ask(entry.copy(step = CheckStep.MIN), CheckInputError.NO_BOUND)
                    // either of the two may be the wrong one
                    min != null && max != null && min > max ->
                        ask(entry.copy(step = CheckStep.MIN, max = max), CheckInputError.BOUNDS)
                    entry.key == null -> ask(entry.copy(step = CheckStep.AGE, max = max))
                    else -> edit(
                        RoutineEdit.ReplaceCheck(entry.key, (old as RoutineCheck.SensorRange).copy(min = min, max = max))
                    )
                }
            }
            CheckStep.AGE -> {
                val age = RoutineCheckInput.age(text) ?: return ask(entry, CheckInputError.AGE, text)
                edit(
                    if (entry.key == null) RoutineEdit.AddCheck(
                        RoutineCheck.SensorRange(entry.idx, entry.name, entry.field, entry.min, entry.max, age)
                    ) else RoutineEdit.ReplaceCheck(entry.key, (old as RoutineCheck.SensorRange).copy(maxAgeSeconds = age))
                )
            }
        }
    }

    private fun keep(e: CheckEntry) {
        state[ENTRY] = JsonObject().apply {
            addProperty("step", e.step.name)
            addProperty("key", e.key)
            addProperty("serverId", e.serverId)
            addProperty("serverName", e.serverName)
            addProperty("idx", e.idx)
            addProperty("name", e.name)
            addProperty("field", e.field)
            addProperty("min", e.min)
            addProperty("max", e.max)
            addProperty("unit", e.unit)
            addProperty("current", e.current)
        }.toString()
    }

    private fun entry(): CheckEntry? = state[ENTRY]?.let { text ->
        val o = JsonParser.parseString(text).asJsonObject
        fun value(name: String) = o.get(name)?.takeUnless { it.isJsonNull }
        CheckEntry(
            CheckStep.valueOf(o.get("step").asString), value("key")?.asInt, value("serverId")?.asString,
            value("serverName")?.asString, o.get("idx").asInt, o.get("name").asString, o.get("field").asString,
            value("min")?.asDouble, value("max")?.asDouble, o.get("unit").asString, value("current")?.asDouble,
        )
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
        val kind = if (p.sensor) SENSOR_PICK else if (p.scene) "1" else "0"
        state[PICK] = "${p.key ?: ""}|${p.idx}|$kind|${p.name}"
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
        if (p.sensor) return sensorRead(p, d, found)
        val result = RoutineActionRules.commands(found.device, found.members, env.mapper, ownStarters)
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
        return RoutineActionRules.commands(found.device, found.members, env.mapper, ownStarters)
            as? RoutineActionRules.Result.Offered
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
        // a scene, or a device that was read and takes no colour, never gets one
        val action = draft?.actions?.firstOrNull { it.key == key }?.action ?: return
        if (action.isSceneOrGroup || offered(key)?.commands?.contains(RoutineCommand.COLOR) == false) return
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
            DeviceRead.Offline -> if (needsConfirmation(d, row)) ActionNote.NeedsConfirmation else ActionNote.NotChecked
            is DeviceRead.Found -> {
                val result = RoutineActionRules.commands(read.device, read.members, env.mapper)
                val name = read.device.name
                when {
                    result is RoutineActionRules.Result.Refused -> when {
                        result.reason !in GUARDS -> ActionNote.Refused(result.reason)
                        covered(d, row) -> null
                        needsConfirmation(d, row) -> ActionNote.NeedsConfirmation
                        else -> ActionNote.Refused(result.reason)
                    }
                    !name.isNullOrBlank() && name != row.action.name -> ActionNote.Renamed(name)
                    else -> null
                }
            }
        }
    }

    private fun covered(d: RoutineDraft, row: ActionRow) =
        RoutineConfirmation.covered(d.baselineRoutine(), row.action, d.toRoutine())

    /** True when the device, as last read, is a lock, protected or a guarded scene; null when it was not read. */
    private fun guardedDevice(d: RoutineDraft, row: ActionRow): Boolean? {
        val read = reads[ref(d, row)] as? DeviceRead.Found ?: return null
        val result = RoutineActionRules.commands(read.device, read.members, env.mapper)
        return (result as? RoutineActionRules.Result.Refused)?.reason in GUARDS
    }

    private fun unread(d: RoutineDraft, row: ActionRow) = reads[ref(d, row)] !is DeviceRead.Found

    /** True while the first read of the device is on its way. */
    private fun pending(d: RoutineDraft, row: ActionRow) = ref(d, row).let { it in reads && reads[it] == null }

    /**
     * Without a device that was read it cannot be told what the target is: then one that was ever let through the guard
     * needs a confirmation for anything new. A read still on its way is waited for.
     */
    private fun needsConfirmation(d: RoutineDraft, row: ActionRow): Boolean {
        val stored = d.baselineRoutine()
        if (row.action.unconfirmed) return true
        if (covered(d, row) || pending(d, row)) return false
        val allowed = RoutineConfirmation.wasAllowed(stored, row.action)
        // without starters of its own a routine gets no new target through the guard
        if (!ownStarters && !allowed) return false
        if (ownStarters && neverAllowed(d, row)) return false
        return guardedDevice(d, row)
            ?: (allowed && !RoutineConfirmation.unchanged(stored, row.action, d.toRoutine()))
    }

    /** A scene or group with a lock or protected member: only an old trigger's own action switches it. */
    private fun neverAllowed(d: RoutineDraft, row: ActionRow): Boolean {
        if (row.action.exact && row.action.command == RoutineCommand.FOLLOW_TRIGGER) return false
        val read = reads[ref(d, row)] as? DeviceRead.Found ?: return false
        return read.members == SceneBlock.GUARDED
    }

    /**
     * A confirmation that no longer holds is not kept: the target could become a lock again, or the yes was taken back
     * since. Only a device read as guarded keeps it, and then the question is asked. An exact action that repeats its
     * trigger is such a confirmation too, as the guard lets it through.
     */
    private fun withoutStale(d: RoutineDraft, routine: Routine, agreedTo: Set<Int> = emptySet()): Routine = routine.copy(
        actions = d.actions.map { row ->
            if (row.key in agreedTo) {
                row.action.copy(unconfirmed = false, allowGuarded = guardedDevice(d, row) != false)
            } else if ((row.action.allowGuarded || row.action.exact) && !covered(d, row)) {
                val guarded = guardedDevice(d, row)
                // exact does nothing for any other command
                val exactGoes = !row.action.unconfirmed && row.action.command == RoutineCommand.FOLLOW_TRIGGER
                if (guarded == true) row.action
                else row.action.copy(allowGuarded = false, exact = row.action.exact && !exactGoes)
            } else row.action
        },
    )

    private fun checkItem(d: RoutineDraft, row: CheckRow, issues: List<RoutineIssue.Problem>): CheckItem {
        val night = row.check as? RoutineCheck.Night
        if (night != null) {
            val long = RoutineValidation.longOffsets(night) && RoutineIssue.Problem.NIGHT_NEVER !in issues
            return CheckItem(row.key, night, issues, note = ActionNote.LongOffsets.takeIf { long })
        }
        val c = row.check as? RoutineCheck.SensorRange ?: return CheckItem(row.key, row.check, issues)
        val ref = ref(d, c)
        val note = when (val read = reads[ref(d, c)]) {
            null -> ActionNote.Checking
            DeviceRead.Missing -> ActionNote.Missing
            DeviceRead.NoServer -> ActionNote.ServerMissing
            DeviceRead.Offline -> ActionNote.NotChecked
            // the run reads nothing for a device that was renamed
            is DeviceRead.Found -> read.device.name
                ?.takeUnless { RoutineChecks.sameName(it, c.name, Locale.getDefault()) }
                ?.let { ActionNote.Renamed(it) }
                ?: when {
                    ref in stale -> ActionNote.NotChecked
                    current(d, c) == null -> ActionNote.NoValue
                    else -> null
                }
        }
        val current = if (note == null) current(d, c) else null
        return CheckItem(row.key, c, issues, current, note)
    }

    private fun off(s: SourceRow): SourceOff? {
        if (!s.isOwn) return off(s.kind, s.source)
        return when {
            !env.kindEnabled(s.kind) -> SourceOff.KIND
            !s.enabled -> SourceOff.TRIGGER
            else -> null
        }
    }

    private fun off(kind: TriggerKind, source: String): SourceOff? {
        val trigger = row(kind, source) ?: return null
        return when {
            !env.kindEnabled(kind) -> SourceOff.KIND
            !trigger.draft.enabled -> SourceOff.TRIGGER
            else -> null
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
            // with starters of its own the question is asked when saving, see [toConfirm]
            { row -> !ownStarters && needsConfirmation(d, row) }, { row -> ownStarters && voiceOnly(d, row) },
        )
        return if (serverBlocks(d) && found.none { it.problem == RoutineIssue.Problem.NO_SERVER }) {
            found + RoutineIssue(RoutineIssue.Problem.NO_SERVER)
        } else found
    }

    /** A lock or alarm panel is never operated by voice, so a voice phrase alone does nothing with it. */
    private fun voiceOnly(d: RoutineDraft, row: ActionRow): Boolean {
        val read = reads[ref(d, row)] as? DeviceRead.Found ?: return false
        val result = RoutineActionRules.commands(read.device, read.members, env.mapper)
        if ((result as? RoutineActionRules.Result.Refused)?.reason != RoutineRefusal.LOCK) return false
        val triggers = d.toRoutine().triggers
        val on = triggers.filter { it.enabled }.ifEmpty { triggers }
        return on.isNotEmpty() && on.all { it.kind == TriggerKind.SPEECH }
    }

    // ---- the confirmation for a lock or protected device ---------------------------------------------------------

    /** The actions to confirm before the draft is saved. Only routines with starters of their own ask. */
    private fun toConfirm(d: RoutineDraft) = if (ownStarters) d.actions.filter { needsConfirmation(d, it) } else emptyList()

    /** Everything a yes is given for; any difference asks again. */
    private fun question(d: RoutineDraft, rows: List<ActionRow>): Any {
        val routine = d.toRoutine()
        return listOf(
            RoutineConfirmation.starters(routine.triggers), routine.checks,
            rows.map { it.key to RoutineConfirmation.what(it.action) },
            routine.activeServer, routine.serverId, routine.serverName,
        )
    }

    /** What the open question was asked about, and what was answered with yes. Neither outlives the process. */
    private var shown: Any? = null
    private var agreed: Any? = null

    fun guardSummary(): GuardSummary? {
        val d = draft ?: return null
        val ask = toConfirm(d)
        return GuardSummary.of(d.toRoutine(), ask.map { it.action }, ::shownName)
            .copy(unread = ask.filter { unread(d, it) }.map { it.action.name })
    }

    fun confirmGuard() {
        if (step != EditorStep.GUARD) return
        step = EditorStep.NONE
        agreed = shown ?: return changed()
        attempt(confirmed = false)
    }

    fun view(): EditorView? {
        val d = draft ?: return null
        val issues = if (showIssues) issues(d) else emptyList()
        fun of(key: Int?) = issues.filter { it.key == key }.map { it.problem }
        val owned = owned(d)
        val claims = env.store.snapshot()
        val missing = !env.hasServer(d.serverId, d.serverName)
        val serverError = issues.any { it.problem == RoutineIssue.Problem.NO_SERVER }
        val routines = if (ownStarters) storedRoutines() else emptyList()
        val starters = if (ownStarters) d.toRoutine().triggers else emptyList()
        val actions = d.actions.mapIndexed { index, row ->
            ActionItem(
                row.key, row.action, actionNote(d, row), of(row.key), !missing && index > 0, !missing && index < d.actions.lastIndex, missing,
                codeStatus(d, row), unread(d, row), otherCodeServer(d, row),
            )
        }
        val free = of(null)
        return EditorView(
            d.baseline == null, d.name,
            if (env.servers().size > 1 || missing || serverError) ServerLine(d.serverName, missing, serverError, d.activeServer) else null,
            d.sources.map { s ->
                val note = sourceNote(s, owned, claims)
                SourceItem(
                    s.key, s.kind, if (s.isOwn) ownName(s) else storedName(s.kind, s.source), s.events.map { it.event },
                    note, of(s.key),
                    showIssues && s.routineSource !in owned && note != null && note != SourceNote.Checking,
                    off(s), ownStarters && s.isOwn, s.enabled,
                    starters.firstOrNull { it.kind == s.kind && it.source == s.source && s.isOwn }
                        ?.let { RoutineStarterRules.alsoUsedBy(routines, d.id, it, env::normalize) }.orEmpty(),
                )
            },
            d.checks.map { checkItem(d, it, of(it.key)) },
            actions,
            free.filter { it == RoutineIssue.Problem.NO_SOURCE },
            free.filter { it == RoutineIssue.Problem.NO_ACTION || it == RoutineIssue.Problem.TOO_MANY_ACTIONS },
            d.checks.none { it.check is RoutineCheck.TimeWindow },
            d.checks.none { it.check is RoutineCheck.Weekdays },
            d.checks.none { it.check is RoutineCheck.Night },
            !missing && pick == null,
            !missing && pick == null && d.actions.size < nl.hnogames.domoticz.triggers.routine.Routine.MAX_ACTIONS,
            pick != null,
            d.note?.let { RoutineReason.of(d.toRoutine(), storedRoutines()) },
        )
    }

    private fun blockedRoutines(): List<RoutineEntry.Blocked> =
        (env.store.list() as? RoutineList.Ok)?.entries.orEmpty().filterIsInstance<RoutineEntry.Blocked>()

    private fun storedRoutines(): List<Routine> =
        (env.store.list() as? RoutineList.Ok)?.entries.orEmpty().filterIsInstance<RoutineEntry.Ready>().map { it.routine }

    // ---- save ----------------------------------------------------------------------------------------------------

    fun save() {
        if (finished || step != EditorStep.NONE) return
        attempt(confirmed = false)
    }

    private fun attempt(confirmed: Boolean) {
        val d = draft ?: return
        if (pick != null || state[CHOICE] != null || state[WANTED] != null || rereadingFor(d)) {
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
        // whether it has to be confirmed is not known before the device is
        val waiting = d.actions.any {
            pending(d, it) && RoutineConfirmation.wasAllowed(d.baselineRoutine(), it.action) && !covered(d, it) &&
                !RoutineConfirmation.unchanged(d.baselineRoutine(), it.action, d.toRoutine())
        }
        if (wrong || notes.isNotEmpty() || waiting) {
            step = EditorStep.NONE
            if (!wrong) return tell(EditorNotice.StillReading)
            showIssues = true
            pointAtError = true
            changed()
            return
        }
        // a starter of the routine's own stands for no stored trigger that would stop or return
        val own = (d.sources.filter { it.isOwn }.map { it.routineSource } + d.baselineRoutine()?.triggers.orEmpty()
            .filter { it.name != null || it.data != null }.map { RoutineSource(it.kind.name, it.source) }).toSet()
        val diff = RoutineClaimDiff.of(d)
        val told = (diff.added + diff.removed).any { s ->
            s !in own || TriggerKind.values().any { it.name == s.kind && row(it, s.source) != null }
        }
        if (ownStarters) {
            val routines = storedRoutines()
            val taken = StarterMatch.newPhraseTaken(d.baselineRoutine(), d.toRoutine(), routines, env::normalize)
            if (taken != null) {
                step = EditorStep.NONE
                return tell(EditorNotice.PhraseTaken(taken))
            }
        }
        if (ownStarters && !codeLossAccepted && d.actions.any(::codeLost)) {
            step = EditorStep.CODE_LOST
            changed()
            return
        }
        val ask = toConfirm(d)
        if (ask.isNotEmpty()) {
            val question = question(d, ask)
            if (question != agreed) {
                shown = question
                step = EditorStep.GUARD
                changed()
                return
            }
        }
        if (!confirmed && told) {
            step = EditorStep.CLAIM
            changed()
            return
        }
        step = EditorStep.NONE
        val edited = withoutStale(d, d.toRoutine(savedName(d)), ask.map { it.key }.toSet())
        val routine = if (edited.note == null) edited else {
            val entries = (env.store.list() as? RoutineList.Ok)?.entries.orEmpty()
            val others = storedRoutines().filter { it.id != edited.id }
            val blocked = entries.filterIsInstance<RoutineEntry.Blocked>().filter { it.id != edited.id }
            edited.copy(note = RoutineNotes.after(edited, d.baselineRoutine(), others, blocked))
        }
        val saved = env.around {
            env.store.saveEditedWithCodes(
                routine, d.baseline, ownStarters, ownStarters, env::normalize, codesToSave(d),
            )
        }
        when (val result = saved) {
            is RoutineSave.Saved -> {
                leftTrigger = leftOut(routine)
                savedId = routine.id
                // as stored: the switch of the hub may have changed it. One that was off started nothing before
                val now = result.baseline.let { RoutineJson.readEntry(JsonParser.parseString(it)) as? RoutineEntry.Ready }
                    ?.routine ?: routine
                startKinds = if (!ownStarters || !now.enabled) emptyList()
                else startedKinds(now) - startedKinds(d.baselineRoutine()?.takeIf { it.enabled }).toSet()
                forgetCodes()
                finished = true
            }
            is RoutineSave.Changed -> {
                state[CURRENT] = result.current
                step = EditorStep.CHANGED
            }
            RoutineSave.Gone -> step = EditorStep.GONE
            RoutineSave.SourceUsed -> notice = EditorNotice.SourceUsed
            RoutineSave.OldTrigger -> notice = EditorNotice.OldTrigger
            RoutineSave.Unreadable -> notice = EditorNotice.StoreUnreadable
            RoutineSave.Newer -> notice = EditorNotice.StoreNewer
            RoutineSave.Invalid, RoutineSave.CommitFailed -> notice = EditorNotice.NotSaved
        }
        changed()
    }

    private fun startedKinds(routine: Routine?) =
        routine?.triggers.orEmpty().filter { it.enabled }.map { it.kind }.distinct()

    /** Whether a trigger made here is still stored and [routine] does not start on it. */
    private fun leftOut(routine: Routine): Boolean = state[MADE_SOURCES]?.split('\n').orEmpty().any { made ->
        val used = routine.triggers.map { RoutineSource(it.kind.name, it.source) }
        val kind = TriggerKind.values().firstOrNull { it.name == made.substringBefore('|') } ?: return@any false
        val source = made.substringAfter('|')
        // one without a run id can never be part of a routine
        source.isEmpty() || (row(kind, source) != null && RoutineSource(kind.name, source) !in used)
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
        forgetCodes()
        listOf(DRAFT, PICK, PENDING, CHOICE, CURRENT, ENTRY).forEach { state[it] = null }
        prompt = null
        fieldChoice = null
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
        forgetCodes()
        finished = true
        changed()
    }

    fun keepEditing() {
        codeLossAccepted = false
        step = EditorStep.NONE
        changed()
    }

    fun back() {
        // a new trigger stays stored, which the user has to be told before leaving
        if (!unsaved && !madeTrigger) finished = true else step = EditorStep.DISCARD
        changed()
    }

    private companion object {
        const val SCANNED = "scanned_added"
        const val DRAFT = "draft"
        const val CODE_CHANGES = "code_changes"
        const val PENDING = "pending_row"
        const val REPLACING = "replacing_source"
        const val WANTED = "wanted_source"
        const val MADE = "made_trigger"
        const val MADE_SOURCES = "made_sources"
        const val PICK = "pick"
        const val STEP = "step"
        const val CURRENT = "current"
        const val SHOW_ISSUES = "show_issues"
        const val DEFAULT_LEVEL = 50.0
        const val CHOICE = "choice"
        const val OFFERED = "servers"
        const val ENTRY = "check_entry"
        const val SEQ = "check_seq"
        const val SENSOR_PICK = "s"
        val GUARDS = setOf(RoutineRefusal.LOCK, RoutineRefusal.PROTECTED, RoutineRefusal.MEMBER_GUARDED)
    }
}
