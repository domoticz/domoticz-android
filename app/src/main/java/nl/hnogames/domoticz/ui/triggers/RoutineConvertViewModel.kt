package nl.hnogames.domoticz.ui.triggers

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import nl.hnogames.domoticz.triggers.SceneBlock
import nl.hnogames.domoticz.triggers.SceneMemberGuard
import nl.hnogames.domoticz.triggers.TriggerExecutor
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerServer
import nl.hnogames.domoticz.triggers.routine.RoutineList
import nl.hnogames.domoticz.triggers.routine.RoutineStore
import nl.hnogames.domoticz.triggers.routine.RoutineWrite
import nl.hnogames.domoticz.widgets.WidgetDomoticz
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Domoticz
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver
import nl.hnogames.domoticzapi.Interfaces.SceneDevicesReceiver
import java.util.ArrayList

/** Makes a routine of a trigger: reads the device fresh, over a rotation, and stores what [RoutineConversion] allows. */
class RoutineConvertViewModel(app: Application) : AndroidViewModel(app) {
    sealed class Outcome {
        data class Created(val name: String) : Outcome()
        data class Refused(val reason: RoutineConversion.Refusal) : Outcome()
        /** The routine store did not take it. */
        object NotSaved : Outcome()
        object Gone : Outcome()
    }

    private val _outcome = MutableLiveData<Outcome?>()
    val outcome: LiveData<Outcome?> get() = _outcome
    private var busy = false
    private var cleared = false

    /** The user left; a server answer that is still to come must change nothing. */
    override fun onCleared() {
        cleared = true
    }

    /** The screen has shown the outcome. */
    fun shown() {
        _outcome.value = null
    }

    /** False when a conversion is running already. */
    fun start(kind: TriggerKind, key: TriggerKey): Boolean {
        if (busy) return false
        val repo = TriggerRepository.create(getApplication())
        val row = check(repo, kind, key) ?: return false
        val d = row.draft
        val server = (TriggerExecutor.resolveServer(repo.serverList(), d.serverId, d.serverName, repo.activeServer()) as? TriggerServer.Found)?.server
        if (server == null) {
            _outcome.value = Outcome.Refused(RoutineConversion.Refusal.SERVER_MISSING)
            return false
        }
        busy = true
        try {
            val domoticz = WidgetDomoticz.forServer(getApplication(), server)
            domoticz.getDevice(object : DevicesReceiver {
                override fun onReceiveDevices(mDevicesInfo: ArrayList<DevicesInfo>?) {}
                override fun onReceiveDevice(mDevicesInfo: DevicesInfo?) {
                    if (mDevicesInfo == null) unreadable()
                    else if (!d.isSceneOrGroup) finish(kind, key, d, server, mDevicesInfo, null)
                    else members(domoticz, d.deviceIdx) { block -> finish(kind, key, d, server, mDevicesInfo, block) }
                }

                override fun onError(error: Exception?) = unreadable()
            }, d.deviceIdx, d.isSceneOrGroup)
        } catch (e: Exception) {
            unreadable()
        }
        return true
    }

    /** The row of the trigger when it may be converted; otherwise says why and returns null. */
    private fun check(repo: TriggerRepository, kind: TriggerKind, key: TriggerKey): TriggerRow? {
        val rows = repo.rows(kind)
        val row = rows.firstOrNull { it.draft.key == key }
        if (row == null) {
            _outcome.value = Outcome.Gone
            return null
        }
        val source = row.draft.runId
        val stored = RoutineStore.of(getApplication()).snapshot()
        val refusal = RoutineConversion.precheck(
            kind, row, rows.count { it.draft.runId == source }, stored.isClaimed(kind, source.orEmpty()), repo.serverList().size,
            stored.list is RoutineList.Unreadable,
        )
        if (refusal != null) _outcome.value = Outcome.Refused(refusal)
        return if (refusal == null) row else null
    }

    private fun members(domoticz: Domoticz, idx: Int, done: (SceneBlock?) -> Unit) {
        try {
            domoticz.getSceneDevices(object : SceneDevicesReceiver {
                override fun onReceiveSceneDevices(ids: List<Int>?) {
                    if (ids == null) {
                        done(SceneBlock.UNREADABLE)
                        return
                    }
                    domoticz.getDevicesByIds(object : DevicesReceiver {
                        override fun onReceiveDevices(mDevicesInfo: ArrayList<DevicesInfo>?) = done(SceneMemberGuard.refusal(ids, mDevicesInfo))
                        override fun onReceiveDevice(mDevicesInfo: DevicesInfo?) {}
                        override fun onError(error: Exception?) = done(SceneBlock.UNREADABLE)
                    }, ids)
                }

                override fun onError(error: Exception?) = done(SceneBlock.UNREADABLE)
            }, idx)
        } catch (e: Exception) {
            done(SceneBlock.UNREADABLE)
        }
    }

    private fun unreadable() {
        if (cleared) return
        busy = false
        _outcome.value = Outcome.Refused(RoutineConversion.Refusal.DEVICE_UNREADABLE)
    }

    private fun finish(
        kind: TriggerKind, key: TriggerKey, read: TriggerDraft, server: ServerInfo, device: DevicesInfo, members: SceneBlock?,
    ) {
        if (cleared) return
        busy = false
        // the trigger may have changed while the server was asked
        val repo = TriggerRepository.create(getApplication())
        val d = check(repo, kind, key)?.draft ?: return
        if (d.deviceIdx != read.deviceIdx || d.isSceneOrGroup != read.isSceneOrGroup ||
            d.serverId != read.serverId || d.serverName != read.serverName
        ) {
            _outcome.value = Outcome.Refused(RoutineConversion.Refusal.CHANGED)
            return
        }
        val unscoped = d.serverId == null && d.serverName == null
        val name = TriggerKindUi.shownName(kind, d.name).ifBlank { TriggerTexts.kindName(getApplication(), kind) }
        val result = RoutineConversion.convert(
            kind, d, if (unscoped) server.serverUniqueId else d.serverId, if (unscoped) server.serverName else d.serverName,
            device, members, name,
        )
        _outcome.value = when (result) {
            is RoutineConversion.Result.Refused -> Outcome.Refused(result.reason)
            is RoutineConversion.Result.Done ->
                if (RoutineStore.of(getApplication()).save(result.routine) == RoutineWrite.OK) Outcome.Created(name) else Outcome.NotSaved
        }
    }
}
