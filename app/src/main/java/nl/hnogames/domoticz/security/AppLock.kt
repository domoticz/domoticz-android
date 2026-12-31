package nl.hnogames.domoticz.security

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import nl.hnogames.domoticz.utils.SharedPrefUtil

/** The one [AppLockState] of the process. */
object AppLock {
    @Volatile
    private var app: Context? = null

    // without a context the setting cannot be read: locked
    private val state = AppLockState(SystemClock::elapsedRealtime) {
        app?.let { SharedPrefUtil(it).isStartupSecurityEnabled } ?: true
    }

    fun isLocked(context: Context): Boolean {
        app = context.applicationContext
        return state.isLocked()
    }

    fun unlocked() = state.unlocked()

    /** For startActivityForResult: leaving for another app this way gets longer before the app locks. */
    @JvmStatic
    fun startingForResult(context: Context, intent: Intent, requestCode: Int) {
        if (AppLockState.isTrip(requestCode, intent.component?.packageName, context.packageName)) state.tripStarted()
    }
}
