package nl.hnogames.domoticz.ui.triggers

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import nl.hnogames.domoticz.triggers.TriggerExecutor
import nl.hnogames.domoticz.triggers.TriggerServer
import nl.hnogames.domoticz.triggers.routine.Routine
import nl.hnogames.domoticz.triggers.routine.RoutineAction
import nl.hnogames.domoticz.triggers.routine.RoutineStore
import nl.hnogames.domoticz.ui.device.AndroidLabelSource
import nl.hnogames.domoticz.ui.device.DeviceUiMapper
import nl.hnogames.domoticz.ui.device.MapperConfig
import nl.hnogames.domoticz.ui.triggers.routine.DeviceRead
import nl.hnogames.domoticz.ui.triggers.routine.ReviewRead
import nl.hnogames.domoticz.ui.triggers.routine.RoutineActionRules
import nl.hnogames.domoticz.ui.triggers.routine.RoutineDeviceReader
import nl.hnogames.domoticz.ui.triggers.routine.RoutineReviewModel

/** A routine whose devices were read, so that the question about switching it on can be asked. */
internal class RoutineQuestion(
    val routine: Routine, val actions: List<RoutineAction>, val reads: List<ReviewRead?>,
    val causes: List<UnreadCause?>,
)

/** Why a device could not be read. When several apply the first is told, as the others may follow from it. */
internal enum class UnreadCause {
    NO_SERVER, DEVICE_GONE, NOT_READ;

    companion object {
        fun of(read: DeviceRead): UnreadCause? = when (read) {
            DeviceRead.NoServer -> NO_SERVER
            DeviceRead.Missing -> DEVICE_GONE
            DeviceRead.Offline -> NOT_READ
            is DeviceRead.Found -> null
        }

        /** The cause to tell and the positions it is about; a device found but not judged counts as not read. */
        fun told(reads: List<ReviewRead?>, causes: List<UnreadCause?>): Pair<UnreadCause, List<Int>> {
            val unread = reads.indices.filter { reads[it] == null || reads[it] == ReviewRead.UNREADABLE }
            val cause = unread.minOfOrNull { causes.getOrNull(it) ?: NOT_READ } ?: NOT_READ
            return cause to unread.filter { (causes.getOrNull(it) ?: NOT_READ) == cause }
        }
    }
}

/** Pure: what to do with a [RoutineQuestion] when it can be asked. */
internal enum class RoutineQuestionStep {
    ASK,

    /** The routine was changed meanwhile. */
    READ_AGAIN,

    /** It is deleted or on already, so there is nothing to ask. */
    DROP,

    /** A device could not be read: it may be a lock or protected, so it cannot be allowed here. */
    REFUSE;

    companion object {
        fun of(read: Routine, now: Routine?, reads: List<ReviewRead?>): RoutineQuestionStep = when {
            now == null || now.enabled -> DROP
            RoutineStore.baselineOf(now) != RoutineStore.baselineOf(read) -> READ_AGAIN
            reads.any { it == null || it == ReviewRead.UNREADABLE } -> REFUSE
            else -> ASK
        }
    }
}

/**
 * The questions of the hub that are still to be asked, kept so that a rotation or a new process drops none. It only
 * reads; a routine is switched on by the answer to the dialog and by nothing else.
 */
class RoutineAskViewModel(app: Application, private val handle: SavedStateHandle) : AndroidViewModel(app) {
    private val repo = TriggerRepository.create(app)
    private val store = RoutineStore.of(app)
    private val mapper = DeviceUiMapper(MapperConfig(), AndroidLabelSource)

    private val _question = MutableLiveData<RoutineQuestion?>()

    /** Set when the devices are read; [asked] takes it away. */
    internal val question: LiveData<RoutineQuestion?> get() = _question

    private val _reading = MutableLiveData(false)

    /** True while the devices of a routine are read. */
    val reading: LiveData<Boolean> get() = _reading

    /** Routines that were switched on and whose master switches are still to be asked about. */
    var masterPending: Set<String>
        get() = handle.get<ArrayList<String>>(MASTERS).orEmpty().toSet()
        set(value) {
            handle[MASTERS] = ArrayList(value)
        }

    /** The routine whose question is on its way. */
    private var asking: String?
        get() = handle[ASKING]
        set(value) {
            handle[ASKING] = value
        }

    init {
        // the process died while the devices were read
        asking?.let { read(it) }
    }

    /** False when another question is on its way already. */
    fun start(id: String): Boolean {
        if (asking != null) return false
        read(id)
        return true
    }

    fun readAgain() {
        val id = asking ?: return
        _question.value = null
        read(id)
    }

    fun asked() {
        asking = null
        _question.value = null
    }

    private fun read(id: String) {
        val routine = store.ready().firstOrNull { it.id == id }
        if (routine == null) {
            asking = null
            _reading.value = false
            return
        }
        asking = id
        _reading.value = true
        val actions = routine.actions.filter { it.unconfirmed }
        val server = (TriggerExecutor.resolveServer(
            repo.serverList(), routine.serverId.takeUnless { routine.activeServer },
            routine.serverName.takeUnless { routine.activeServer }, repo.activeServer(),
        ) as? TriggerServer.Found)?.server
        val reads = arrayOfNulls<ReviewRead>(actions.size)
        var waiting = actions.size
        val causes = arrayOfNulls<UnreadCause>(actions.size)
        fun done() {
            _reading.value = false
            _question.value = RoutineQuestion(routine, actions, reads.toList(), causes.toList())
        }
        if (actions.isEmpty()) return done()
        actions.forEachIndexed { i, action ->
            RoutineDeviceReader.read(getApplication(), server, action.idx, action.isSceneOrGroup) { read ->
                reads[i] = (read as? DeviceRead.Found)?.let {
                    RoutineReviewModel.read(RoutineActionRules.commands(it.device, it.members, mapper))
                } ?: ReviewRead.UNREADABLE
                causes[i] = UnreadCause.of(read)
                if (--waiting == 0) done()
            }
        }
    }

    private companion object {
        const val ASKING = "asking_routine"
        const val MASTERS = "asking_masters"
    }
}
