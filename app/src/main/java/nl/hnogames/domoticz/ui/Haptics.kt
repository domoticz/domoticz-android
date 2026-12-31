package nl.hnogames.domoticz.ui

import android.app.Activity
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.accessibility.AccessibilityManager
import nl.hnogames.domoticz.MainActivity
import nl.hnogames.domoticz.ui.message.AppMessages
import nl.hnogames.domoticz.utils.SharedPrefUtil

/** The short vibrations of the app. They follow the vibration setting of the system. */
object Haptics {
    /** Something went well. */
    @JvmStatic
    fun confirm(view: View?) {
        view?.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.KEYBOARD_TAP
        )
    }

    /** Something did not work. */
    @JvmStatic
    fun reject(view: View?) {
        view?.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.KEYBOARD_TAP
        )
    }

    /**
     * The server took a command: a vibration instead of a message, and [spoken] with the app's speech option on.
     * Without that option a screen reader is told [announced].
     */
    @JvmStatic
    @JvmOverloads
    fun taken(host: Activity?, view: View?, spoken: String, announced: String = spoken) {
        confirm(view)
        if (host is MainActivity) host.Talk(spoken)
        announce(view, announced, host is MainActivity && SharedPrefUtil(host).isTalkBackEnabled)
    }

    /** As [taken], for a command which the app's speech option does not say. */
    fun done(view: View?, announced: String) {
        confirm(view)
        announce(view, announced, false)
    }

    private fun announce(view: View?, words: String, appSpeaks: Boolean) {
        if (view == null) return
        val reader = view.context.getSystemService(AccessibilityManager::class.java)
        if (CommandAnnouncement.wanted(reader?.isTouchExplorationEnabled == true, AppMessages.isLocked(), appSpeaks)) {
            view.announceForAccessibility(words)
        }
    }
}
