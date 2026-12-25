package nl.hnogames.domoticz.debug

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
 */
class PremiumDebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val entitlement = debugEntitlement(intent.getStringExtra("state"))
        if (entitlement == null) {
            resultData = "state must be premium, free or unknown"
            return
        }
        val store = PrefsEntitlementStore.of(context)
        store.save(entitlement)
        EntitlementRepository.load(store)
        resultData = "premium state is ${entitlement.state}"
    }
}

/** No request date, so that the next real answer of the store replaces it. */
internal fun debugEntitlement(name: String?): Entitlement? =
    PremiumState.values().firstOrNull { it.name.equals(name, ignoreCase = true) }?.let { Entitlement(it) }
