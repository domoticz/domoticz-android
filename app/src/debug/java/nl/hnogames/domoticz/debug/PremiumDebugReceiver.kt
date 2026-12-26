package nl.hnogames.domoticz.debug

import nl.hnogames.domoticz.billing.PremiumChange
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import nl.hnogames.domoticz.billing.Entitlement
import nl.hnogames.domoticz.billing.EntitlementRepository
import nl.hnogames.domoticz.billing.PrefsEntitlementStore
import nl.hnogames.domoticz.billing.PremiumState

/**
 * Debug builds only: sets the premium state from adb, to try what an ended subscription does.
 * `adb shell am broadcast -n <applicationId>/nl.hnogames.domoticz.debug.PremiumDebugReceiver --es state free`
 *
 * The state is then kept, over process starts too, whatever the store answers, until `--es state store`.
 */
class PremiumDebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val entitlement = debugEntitlement(intent.getStringExtra("state"))
        if (entitlement == null) {
            resultData = "state must be premium, free, unknown or store"
            return
        }
        val store = PrefsEntitlementStore.of(context)
        store.save(entitlement)
        EntitlementRepository.load(store)
        PremiumChange.run(context.applicationContext, false)
        resultData = if (entitlement.requestDate == FORCED) "premium state is forced to ${entitlement.state}"
        else "premium state is up to the store again"
    }
}

/** A request date which no answer of the store reaches, so that each one counts as older and is ignored. */
private const val FORCED = Long.MAX_VALUE

/** The state [name] forces, or for "store" nothing remembered, so that the next answer of the store counts. */
internal fun debugEntitlement(name: String?): Entitlement? {
    if (name.equals("store", ignoreCase = true)) return Entitlement()
    return PremiumState.values().firstOrNull { it.name.equals(name, ignoreCase = true) }
        ?.let { Entitlement(it, requestDate = FORCED) }
}
