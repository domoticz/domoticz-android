package nl.hnogames.domoticz.ui.device.security

import nl.hnogames.domoticzapi.DomoticzValues

/** What a press on Arm home, Arm away or Disarm turns into. */
sealed interface SecurityPlan {
    /** The PIN, hashed, is not the one of the server. */
    object WrongPin : SecurityPlan

    /** Send [status] with [hash]; wait [delayMs] first (0 for none). */
    data class Send(val status: Int, val hash: String, val delayMs: Long) : SecurityPlan
}

/** The decisions of the security panel, free of Android. */
object SecurityPanelLogic {
    /** The server wants the PIN as an MD5 hash: [hash] of the entered text must equal the stored one. */
    fun pinMatches(hash: String, stored: String?): Boolean = hash == stored

    /** Disarming goes out at once; arming waits the on-delay of the server, when it has one. */
    fun needsCountdown(status: Int, delaySeconds: Int): Boolean =
        delaySeconds > 0 && status != DomoticzValues.Security.Status.DISARM

    fun plan(status: Int, pin: String, stored: String?, delaySeconds: Int, md5: (String) -> String): SecurityPlan {
        val hash = md5(pin)
        if (!pinMatches(hash, stored)) return SecurityPlan.WrongPin
        return SecurityPlan.Send(status, hash, if (needsCountdown(status, delaySeconds)) delaySeconds * 1000L else 0L)
    }

    /** The seconds left, as shown: whole seconds, rounded down. */
    fun countdownText(millisUntilFinished: Long): String = (millisUntilFinished / 1000).toString()
}
