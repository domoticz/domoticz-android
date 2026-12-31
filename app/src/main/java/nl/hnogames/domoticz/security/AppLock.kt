package nl.hnogames.domoticz.security

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import androidx.core.content.ContextCompat
import nl.hnogames.domoticz.utils.SharedPrefUtil
import java.util.Collections
import java.util.WeakHashMap

/** The one [AppLockState] of the process. */
object AppLock {
    @Volatile
    private var settings: SharedPrefUtil? = null

    // without a context the setting cannot be read: locked
    private val state = AppLockState(SystemClock::elapsedRealtime) { settings?.isStartupSecurityEnabled ?: true }

    /** The lock screens which are open; weak, so that none is kept alive here. */
    private val covers: MutableSet<Activity> = Collections.newSetFromMap(WeakHashMap())

    /** Called once, before the first activity is made. */
    @JvmStatic
    fun init(context: Context, preferences: SharedPrefUtil) {
        settings = preferences
        val screenOff = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_SCREEN_OFF) screenOff()
            }
        }
        ContextCompat.registerReceiver(
            context.applicationContext, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    @JvmStatic
    @Synchronized
    fun created(activity: Activity) {
        if (LockScope.of(activity.javaClass) == LockScope.COVER) covers.add(activity)
    }

    @JvmStatic
    @Synchronized
    fun destroyed(activity: Activity) {
        covers.remove(activity)
    }

    @JvmStatic
    @Synchronized
    fun started(activity: Activity) = state.started(exempt(activity))

    @JvmStatic
    @Synchronized
    fun stopped(activity: Activity) = state.stopped(exempt(activity))

    @JvmStatic
    @Synchronized
    fun resumed(activity: Activity) = state.resumed(exempt(activity))

    @Synchronized
    fun screenOff() = state.screenOff()

    private fun exempt(activity: Activity) = LockScope.of(activity.javaClass) == LockScope.EXEMPT

    @Synchronized
    fun isLocked(context: Context): Boolean {
        // one instance: making one runs the migrations of the preferences
        if (settings == null) settings = SharedPrefUtil(context.applicationContext)
        return state.isLocked()
    }

    /** Also closes every lock screen: with two tasks each has its own. */
    @Synchronized
    fun unlocked() {
        state.unlocked()
        covers.toList().forEach { it.finish() }
    }

    /**
     * For startActivityForResult, which startActivity also passes: leaving for another app this way gets longer before
     * the app locks, see [AppLockState.isTrip].
     */
    @JvmStatic
    @Synchronized
    fun startingForResult(context: Context, intent: Intent, requestCode: Int) {
        if (AppLockState.isTrip(requestCode, intent.component?.packageName, context.packageName, intent.action)) {
            state.tripStarted()
        }
    }
}
