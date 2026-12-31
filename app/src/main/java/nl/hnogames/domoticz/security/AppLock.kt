package nl.hnogames.domoticz.security

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import nl.hnogames.domoticz.utils.SharedPrefUtil

/** The one [AppLockState] of the process. */
object AppLock {
    @Volatile
    private var settings: SharedPrefUtil? = null

    // without a context the setting cannot be read: locked
    private val state = AppLockState(SystemClock::elapsedRealtime) { settings?.isStartupSecurityEnabled ?: true }

    fun isLocked(context: Context): Boolean {
        // one instance: making one runs the migrations of the preferences
        if (settings == null) settings = SharedPrefUtil(context.applicationContext)
        return state.isLocked()
    }

    fun unlocked() = state.unlocked()

    /**
     * For startActivityForResult, which startActivity also passes: leaving for another app this way gets longer before
     * the app locks, see [AppLockState.isTrip].
     */
    @JvmStatic
    fun startingForResult(context: Context, intent: Intent, requestCode: Int) {
        if (AppLockState.isTrip(requestCode, intent.component?.packageName, context.packageName, intent.action)) {
            state.tripStarted()
        }
    }
}
