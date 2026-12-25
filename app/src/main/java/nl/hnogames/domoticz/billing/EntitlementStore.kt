package nl.hnogames.domoticz.billing

import android.content.Context
import android.content.SharedPreferences

/** Where the last definite answer is kept, so that a new process knows it at once. */
interface EntitlementStore {
    fun load(): Entitlement
    fun save(entitlement: Entitlement)
}

/** A preferences file of its own: the settings export and import only handle the default one. */
class PrefsEntitlementStore(private val prefs: SharedPreferences) : EntitlementStore {
    override fun load() = Entitlement(
        state = PremiumState.values().firstOrNull { it.name == prefs.getString(STATE, null) } ?: PremiumState.UNKNOWN,
        expiry = if (prefs.contains(EXPIRY)) prefs.getLong(EXPIRY, 0) else null,
        requestDate = prefs.getLong(REQUEST_DATE, 0),
        sandbox = prefs.getBoolean(SANDBOX, false),
    )

    override fun save(entitlement: Entitlement) {
        val editor = prefs.edit()
            .putString(STATE, entitlement.state.name)
            .putLong(REQUEST_DATE, entitlement.requestDate)
            .putBoolean(SANDBOX, entitlement.sandbox)
        val expiry = entitlement.expiry
        if (expiry == null) editor.remove(EXPIRY) else editor.putLong(EXPIRY, expiry)
        editor.apply()
    }

    companion object {
        private const val STATE = "state"
        private const val EXPIRY = "expiry"
        private const val REQUEST_DATE = "request_date"
        private const val SANDBOX = "sandbox"

        @JvmStatic
        fun of(context: Context) =
            PrefsEntitlementStore(context.getSharedPreferences("entitlement", Context.MODE_PRIVATE))
    }
}
