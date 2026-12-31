package nl.hnogames.domoticz.security

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.SystemClock
import android.util.Log
import android.view.View
import androidx.core.content.ContextCompat
import nl.hnogames.domoticz.utils.SharedPrefUtil
import java.util.Collections
import java.util.WeakHashMap

/**
 * The one [AppLockState] of the process, and the cover: while the app is locked every covered screen which starts or
 * resumes hides its content and gets [LockActivity] on top, in its own task. Nothing beneath is finished.
 */
object AppLock {
    private const val TAG = "AppLock"

    @Volatile
    private var settings: SharedPrefUtil? = null

    // without a context the setting cannot be read: locked
    private val state = AppLockState(SystemClock::elapsedRealtime) { settings?.isStartupSecurityEnabled ?: true }

    /** The lock screens which are open; weak, so that none is kept alive here. */
    private val covers = screens()

    /** The covered screens which are in view, and those whose content the lock hid. */
    private val inView = screens()
    private val hidden = screens()

    /** Every screen which is made and not yet destroyed, for [RecentsPrivacy]. */
    private val made = screens()

    /** Held here, as the preferences hold it weakly. */
    private var settingListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    private fun screens(): MutableSet<Activity> = Collections.newSetFromMap(WeakHashMap())

    /** Called once, before the first activity is made. */
    @JvmStatic
    fun init(context: Context, preferences: SharedPrefUtil) {
        settings = preferences
        settingListener = preferences.onStartupSecurityChanged { settingChanged() }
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
        made.add(activity)
        hideInRecents(activity)
        if (LockScope.of(activity.javaClass) == LockScope.COVER) covers.add(activity)
    }

    @JvmStatic
    @Synchronized
    fun destroyed(activity: Activity) {
        made.remove(activity)
        covers.remove(activity)
    }

    @JvmStatic
    @Synchronized
    fun started(activity: Activity) {
        state.started(exempt(activity))
        if (LockScope.of(activity.javaClass) == LockScope.COVERED) inView.add(activity)
        hideInRecents(activity)
        cover(activity)
    }

    @JvmStatic
    @Synchronized
    fun stopped(activity: Activity) {
        state.stopped(exempt(activity))
        inView.remove(activity)
    }

    @JvmStatic
    @Synchronized
    fun resumed(activity: Activity) {
        state.resumed(exempt(activity))
        hideInRecents(activity)
        cover(activity)
    }

    /** The event can arrive after the user is back: what is in view then is covered at once. */
    @Synchronized
    fun screenOff() {
        state.screenOff()
        inView.toList().forEach(::cover)
    }

    @Synchronized
    private fun settingChanged() = made.toList().forEach(::hideInRecents)

    private fun hideInRecents(activity: Activity) =
        RecentsPrivacy.apply(activity, settings?.isStartupSecurityEnabled == true)

    private fun cover(activity: Activity) {
        if (LockScope.of(activity.javaClass) != LockScope.COVERED) return
        if (!state.isLocked()) return reveal(activity)
        // at once: the lock screen takes a moment, and one which fails to start must not leave the content in view
        activity.findViewById<View>(android.R.id.content)?.visibility = View.INVISIBLE
        hidden.add(activity)
        if (activity.isFinishing) return
        try {
            // singleTop: a second call finds the one which is there
            activity.startActivity(
                Intent(activity, LockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION),
            )
        } catch (e: RuntimeException) {
            // tried again at the next resume
            Log.e(TAG, "No lock screen: ${e.javaClass.simpleName}")
        }
    }

    private fun reveal(activity: Activity) {
        if (hidden.remove(activity)) activity.findViewById<View>(android.R.id.content)?.visibility = View.VISIBLE
    }

    private fun exempt(activity: Activity) = LockScope.of(activity.javaClass) == LockScope.EXEMPT

    @JvmStatic
    @Synchronized
    fun isLocked(context: Context): Boolean {
        // one instance: making one runs the migrations of the preferences
        if (settings == null) settings = SharedPrefUtil(context.applicationContext)
        return state.isLocked()
    }

    /** For who knows that [init] has run. */
    @Synchronized
    fun isLocked(): Boolean = state.isLocked()

    /** A trip which [startingForResult] does not see. */
    @Synchronized
    fun tripStarted() = state.tripStarted()

    /** See [AppLockState.tripAnswered]. */
    @Synchronized
    fun tripAnswered() = state.tripAnswered()

    /** Also closes every lock screen: with two tasks each has its own. */
    @Synchronized
    fun unlocked() {
        state.unlocked()
        hidden.toList().forEach(::reveal)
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
