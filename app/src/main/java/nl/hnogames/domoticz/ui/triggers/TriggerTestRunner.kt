package nl.hnogames.domoticz.ui.triggers

import android.content.Context
import nl.hnogames.domoticz.triggers.TriggerFire
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerOutcome
import nl.hnogames.domoticz.widgets.WidgetDeadline

/** "Test": runs the trigger like a real one (and so records its last run). [onDone] runs on the main thread. */
object TriggerTestRunner {
    /** The id the test run is recorded under: the draft's runId (what the card reads), not key.id, which a beacon shares by UUID. */
    fun entryId(d: TriggerDraft): String? = d.runId

    fun run(context: Context, kind: TriggerKind, d: TriggerDraft, onDone: (TriggerOutcome) -> Unit) {
        TriggerFire.run(
            context.applicationContext, kind, TriggerHubKinds.testEvent(kind), d.deviceIdx, d.password, d.value,
            d.isSceneOrGroup, d.serverId, d.serverName, entryId(d), WidgetDeadline.TOTAL_MS,
        ) { onDone(it) }
    }
}
