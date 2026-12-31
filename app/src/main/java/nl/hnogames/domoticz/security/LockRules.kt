package nl.hnogames.domoticz.security

import androidx.biometric.BiometricPrompt

/** What the lock screen does, apart from drawing it. */
object LockRules {
    enum class OnReturn {
        CLOSE,
        /** Nothing can prove who this is: open and say so. */
        LET_IN,
        /** Nothing to ask, but a password may exist: stay, and let the owner open the app with a tap. */
        TELL,
        ASK_PASSWORD,
        PROMPT,
        WAIT,
    }

    fun onReturn(locked: Boolean, way: UnlockWay, unreadable: Boolean, asking: Boolean, prompted: Boolean) = when {
        !locked -> OnReturn.CLOSE
        way.letIn -> if (unreadable) OnReturn.TELL else OnReturn.LET_IN
        asking -> OnReturn.ASK_PASSWORD
        !prompted && (way.biometrics || way.screenLock) -> OnReturn.PROMPT
        else -> OnReturn.WAIT
    }

    /**
     * Whether the biometrics are given up after this error, so that something else is offered. [timeouts] counts the
     * prompts which timed out since the lock screen came into view, this one included.
     */
    fun biometricsFailed(errorCode: Int, timeouts: Int): Boolean = when (errorCode) {
        BiometricPrompt.ERROR_LOCKOUT, BiometricPrompt.ERROR_LOCKOUT_PERMANENT,
        BiometricPrompt.ERROR_HW_UNAVAILABLE, BiometricPrompt.ERROR_HW_NOT_PRESENT,
        BiometricPrompt.ERROR_NO_BIOMETRICS, BiometricPrompt.ERROR_VENDOR,
        BiometricPrompt.ERROR_UNABLE_TO_PROCESS, BiometricPrompt.ERROR_NO_SPACE,
        BiometricPrompt.ERROR_SECURITY_UPDATE_REQUIRED -> true
        BiometricPrompt.ERROR_TIMEOUT -> timeouts > 1
        else -> false
    }

    /** Back leaves the app: it never closes the lock screen, which would show what is underneath. */
    fun back(moveToBack: () -> Boolean, goHome: () -> Unit) {
        if (!moveToBack()) goHome()
    }
}
