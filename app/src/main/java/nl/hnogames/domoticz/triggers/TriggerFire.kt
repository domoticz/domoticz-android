package nl.hnogames.domoticz.triggers

import android.content.Context

/** Java-friendly listener for [TriggerFire.run]. Called once, on the main thread. */
fun interface TriggerCallback {
    fun onDone(outcome: TriggerOutcome)
}

/** Entry point for the Java callers (receivers, activities, services): runs a trigger through [TriggerExecutor]. */
object TriggerFire {
    /**
     * [callback] may be null. [serverId] and [serverName] are the entry's stamp (both null: follows the active server).
     * [entryId] is the id of the stored entry; the last run is recorded under it (null records nothing).
     */
    @JvmStatic
    fun run(
        context: Context,
        kind: TriggerKind,
        event: TriggerEvent,
        idx: Int,
        password: String?,
        value: String?,
        isSceneOrGroup: Boolean,
        serverId: String?,
        serverName: String?,
        entryId: String?,
        timeoutMs: Long,
        callback: TriggerCallback?,
    ) {
        TriggerExecutor.run(
            context, kind, event,
            TriggerTarget(idx, password, value, isSceneOrGroup, serverId, serverName, entryId),
            timeoutMs,
        ) { outcome -> callback?.onDone(outcome) }
    }
}
