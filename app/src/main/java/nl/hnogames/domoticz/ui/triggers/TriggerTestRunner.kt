package nl.hnogames.domoticz.ui.triggers

import android.content.Context
import nl.hnogames.domoticz.triggers.TriggerFire
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerOutcome
import nl.hnogames.domoticz.widgets.WidgetDeadline

/** "Test": runs the trigger like a real one (and so records its last run). [onDone] runs on the main thread. */
object TriggerTestRunner {
    fun run(context: Context, kind: TriggerKind, d: TriggerDraft, onDone: (TriggerOutcome) -> Unit) {
        TriggerFire.run(
            context.applicationContext, kind, TriggerHubKinds.testEvent(kind), d.deviceIdx, d.password, d.value,
            d.isSceneOrGroup, d.serverId, d.serverName, d.key.id, WidgetDeadline.TOTAL_MS,
        ) { onDone(it) }
    }
}
