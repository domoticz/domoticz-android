package nl.hnogames.domoticz.service

import android.content.Context
import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.SwitchExecutor
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.RunOutcome
import nl.hnogames.domoticz.routines.SwitchTarget

/** Java-friendly listener for [SwitchFire.run]. Called once, on the main thread. */
fun interface RunCallback {
    fun onDone(outcome: RunOutcome)
}

/** [SwitchExecutor.run] for [WifiReceiver], which sends what the Wi-Fi memory holds for leaving a network. */
object SwitchFire {
    /** [callback] may be null. [serverId] and [serverName] both null: the active server. */
    @JvmStatic
    fun run(
        context: Context,
        kind: StarterKind,
        event: StarterEvent,
        idx: Int,
        password: String?,
        value: String?,
        isSceneOrGroup: Boolean,
        serverId: String?,
        serverName: String?,
        timeoutMs: Long,
        callback: RunCallback?,
    ) {
        SwitchExecutor.run(
            context, kind, event,
            SwitchTarget(idx, password, value, isSceneOrGroup, serverId, serverName),
            timeoutMs,
        ) { outcome -> callback?.onDone(outcome) }
    }
}
