package nl.hnogames.domoticz.ui

import android.app.Activity
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import nl.hnogames.domoticz.MainActivity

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

    /** The server took a command: a vibration instead of a message, and [spoken] with the app's speech option on. */
    @JvmStatic
    fun taken(host: Activity?, view: View?, spoken: String) {
        confirm(view)
        if (host is MainActivity) host.Talk(spoken)
    }
}
