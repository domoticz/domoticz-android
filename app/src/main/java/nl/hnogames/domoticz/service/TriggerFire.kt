package nl.hnogames.domoticz.service

import android.content.Context
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerExecutor
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerOutcome
import nl.hnogames.domoticz.triggers.TriggerTarget

/** Java-friendly listener for [TriggerFire.run]. Called once, on the main thread. */
fun interface TriggerCallback {
    fun onDone(outcome: TriggerOutcome)
}

/** [TriggerExecutor.run] for [WifiReceiver], which sends what the Wi-Fi memory holds for leaving a network. */
object TriggerFire {
    /** [callback] may be null. [serverId] and [serverName] both null: the active server. */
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
        timeoutMs: Long,
        callback: TriggerCallback?,
    ) {
        TriggerExecutor.run(
            context, kind, event,
            TriggerTarget(idx, password, value, isSceneOrGroup, serverId, serverName),
            timeoutMs,
        ) { outcome -> callback?.onDone(outcome) }
    }
}
