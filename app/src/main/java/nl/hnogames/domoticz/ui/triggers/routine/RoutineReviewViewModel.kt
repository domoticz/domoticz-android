package nl.hnogames.domoticz.ui.triggers.routine

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import nl.hnogames.domoticz.billing.EntitlementRepository
import nl.hnogames.domoticz.permissions.PermissionGate
import nl.hnogames.domoticz.triggers.TriggerExecutor
import nl.hnogames.domoticz.triggers.TriggerFeatureSwitch
import nl.hnogames.domoticz.triggers.TriggerSwitchRules
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerServer
import nl.hnogames.domoticz.triggers.routine.Routine
import nl.hnogames.domoticz.triggers.routine.RoutineAction
import nl.hnogames.domoticz.triggers.routine.RoutineSideEffects
import nl.hnogames.domoticz.triggers.routine.RoutineStore
import nl.hnogames.domoticz.triggers.routine.RoutineWrite
import nl.hnogames.domoticz.ui.device.AndroidLabelSource
import nl.hnogames.domoticz.ui.device.DeviceUiMapper
import nl.hnogames.domoticz.ui.device.MapperConfig
import nl.hnogames.domoticz.ui.triggers.TriggerKindUi
import nl.hnogames.domoticz.ui.triggers.TriggerMasterPrefs
import nl.hnogames.domoticz.ui.triggers.TriggerRepository

/** Reads the devices of the routines to review and keeps what is chosen over a rotation and a new process. */
class RoutineReviewViewModel(app: Application, private val handle: SavedStateHandle) : AndroidViewModel(app) {
    private data class Ref(val serverId: String?, val serverName: String?, val idx: Int, val scene: Boolean)

    private val repo = TriggerRepository.create(app)
    private val store = RoutineStore.of(app)
    private val effects = RoutineSideEffects.of(app)
    private val mapper = DeviceUiMapper(MapperConfig(), AndroidLabelSource)

    /** A null value is on its way. */
    private val reads = HashMap<Ref, ReviewRead?>()

    /** Devices the server asks a passcode for. */
    private val protectedRefs = HashSet<Ref>()

    private val _items = MutableLiveData<List<ReviewItem>>()
    internal val items: LiveData<List<ReviewItem>> get() = _items

    var chosen: Map<String, String>
        get() = handle.get<ArrayList<String>>(CHOSEN).orEmpty()
            .associate { it.substringBefore('\n') to it.substringAfter('\n') }
        private set(value) {
            handle[CHOSEN] = ArrayList(value.map { it.key + "\n" + it.value })
        }

    internal fun choose(item: ReviewItem, on: Boolean) {
        chosen = if (on) chosen + (item.routine.id to item.baseline) else chosen - item.routine.id
        publish()
    }

    fun selectAll() {
        chosen = RoutineReviewModel.all(_items.value.orEmpty())
        publish()
    }

    internal fun selected(): List<ReviewItem> = RoutineReviewModel.selected(_items.value.orEmpty(), chosen)

    /** What the question about several routines showed, id to baseline. */
    private var asked: Map<String, String>
        get() = handle.get<ArrayList<String>>(ASKED).orEmpty()
            .associate { it.substringBefore('\n') to it.substringAfter('\n') }
        set(value) {
            handle[ASKED] = ArrayList(value.map { it.key + "\n" + it.value })
        }

    /** Routines that were switched on and whose master switches are still to be asked about. */
    var masterPending: Set<String>
        get() = handle.get<ArrayList<String>>(MASTERS).orEmpty().toSet()
        set(value) {
            handle[MASTERS] = ArrayList(value)
        }

    /** The chosen routines, which the question now shows. */
    internal fun ask(): List<ReviewItem> =
        selected().also { items -> asked = items.associate { it.routine.id to it.baseline } }

    /** Reads the routines again, and the devices that were not read yet; with [retry] the ones that failed, too. */
    fun load(retry: Boolean = false) {
        if (retry) reads.entries.removeAll { it.value == ReviewRead.UNREADABLE }
        store.ready().forEach { routine -> routine.actions.forEach { read(routine, it) } }
        publish()
    }

    /**
     * The yes to [ask]. One outcome per routine that was asked about, by id; one that changed since is refused as
     * [RoutineWrite.INVALID] and shown again.
     */
    internal fun confirmAsked(): Map<String, RoutineWrite> {
        publish()
        val shown = asked
        val still = RoutineReviewModel.selected(_items.value.orEmpty(), shown)
        val result = effects.around {
            store.confirmAndEnableAll(RoutineReviewModel.yes(still)) { repo.speechNormalize(it) }
        }
        asked = emptyMap()
        chosen = emptyMap()
        publish()
        val done = still.map { it.routine.id }.zip(result).toMap()
        return shown.keys.associateWith { done[it] ?: RoutineWrite.INVALID }
    }

    /** Switches on what of [kinds] can be, and returns the rest. */
    fun turnMastersOn(kinds: List<TriggerKind>): List<TriggerKind> = kinds.filterNot { kind ->
        val app = getApplication<Application>()
        val feature = TriggerSwitchRules.featureOf(kind)
        val allowed = TriggerSwitchRules.verdict(
            kind, EntitlementRepository.isPremium(), true, feature == null || PermissionGate.isUsable(app, feature),
            kind != TriggerKind.NFC || TriggerFeatureSwitch.isNfcSupported(app),
        ) == TriggerSwitchRules.Verdict.ALLOW
        if (allowed) {
            TriggerMasterPrefs.set(app, kind, true)
            repo.masterChanged(kind, true)
        }
        allowed
    }

    internal fun confirm(id: String, shown: String): RoutineWrite {
        publish()
        val item = RoutineReviewModel.single(_items.value.orEmpty(), id, shown) ?: return RoutineWrite.INVALID
        val result = effects.around {
            store.confirmAndEnable(id, shown, { it in item.guardedActions }) { repo.speechNormalize(it) }
        }
        publish()
        return result
    }

    fun triggerName(kind: TriggerKind, source: String): String? =
        repo.rows(kind).firstOrNull { it.draft.runId == source }
            ?.let { TriggerKindUi.shownName(kind, it.draft.name) }?.ifBlank { null }

    private fun ref(routine: Routine, action: RoutineAction) = Ref(
        routine.serverId.takeUnless { routine.activeServer }, routine.serverName.takeUnless { routine.activeServer },
        action.idx, action.isSceneOrGroup,
    )

    private fun read(routine: Routine, action: RoutineAction) {
        val ref = ref(routine, action)
        if (ref in reads) return
        reads[ref] = null
        val server = (TriggerExecutor.resolveServer(repo.serverList(), ref.serverId, ref.serverName, repo.activeServer())
            as? TriggerServer.Found)?.server
        RoutineDeviceReader.read(getApplication(), server, ref.idx, ref.scene) { read ->
            val found = read as? DeviceRead.Found
            if (found?.device?.isProtected == true) protectedRefs.add(ref) else protectedRefs.remove(ref)
            reads[ref] = if (found == null) ReviewRead.UNREADABLE
            else RoutineReviewModel.read(RoutineActionRules.commands(found.device, found.members, mapper))
            publish()
        }
    }

    private fun publish() {
        val withCode = store.routinesWithCode()
        _items.value = RoutineReviewModel.items(
            store.ready(), { routine, action -> reads[ref(routine, action)] }, { it.id in withCode },
            { routine, action -> ref(routine, action) in protectedRefs && !store.hasCode(routine, action) },
        ) { repo.speechNormalize(it) }
    }

    private companion object {
        const val CHOSEN = "review_chosen"
        const val ASKED = "review_asked"
        const val MASTERS = "review_masters"
    }
}
