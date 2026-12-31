package nl.hnogames.domoticz.security

import android.app.Activity
import android.os.Build
import android.view.WindowManager
import java.util.Collections
import java.util.WeakHashMap

/**
 * Keeps the content of a screen out of the recent apps list while the app lock is on. Android 13 and later leave out
 * the picture; before that the window is made secure, which also blocks screenshots.
 */
object RecentsPrivacy {
    enum class Step { HIDE_PICTURE, SHOW_PICTURE, ADD_SECURE, CLEAR_SECURE, NONE }

    /** The windows made secure here: one which is secure for its own reason stays so. */
    private val secured: MutableSet<Activity> = Collections.newSetFromMap(WeakHashMap())

    /**
     * The picture is always set, as Android may keep it off for a screen which is made again. [secure] is whether the
     * window is secure now, [ours] whether that was done here.
     */
    fun step(sdk: Int, lockOn: Boolean, secure: Boolean, ours: Boolean): Step = when {
        sdk >= Build.VERSION_CODES.TIRAMISU -> if (lockOn) Step.HIDE_PICTURE else Step.SHOW_PICTURE
        lockOn -> if (secure) Step.NONE else Step.ADD_SECURE
        ours -> Step.CLEAR_SECURE
        else -> Step.NONE
    }

    fun apply(activity: Activity, lockOn: Boolean) {
        val window = activity.window
        val secure = window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
        when (step(Build.VERSION.SDK_INT, lockOn, secure, activity in secured)) {
            // the check of the version is in step
            Step.HIDE_PICTURE -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                activity.setRecentsScreenshotEnabled(false)
            }
            Step.SHOW_PICTURE -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                activity.setRecentsScreenshotEnabled(true)
            }
            Step.ADD_SECURE -> {
                window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                secured.add(activity)
            }
            Step.CLEAR_SECURE -> {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                secured.remove(activity)
            }
            Step.NONE -> Unit
        }
    }
}
