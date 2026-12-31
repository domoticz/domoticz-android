package nl.hnogames.domoticz.utils

import nl.hnogames.domoticzapi.Interfaces.PasswordCheckReceiver

/** What a switch to another user does with the server's answer about the password. */
object UserSwitchRules {
    enum class Step { SWITCH, WRONG_PASSWORD, CANNOT_CHECK, NOTHING }

    /** [stillWanted]: the page which asked is still there, on the same server, and nothing was asked since. */
    @JvmStatic
    fun step(result: PasswordCheckReceiver.Result, stillWanted: Boolean): Step = when {
        !stillWanted -> Step.NOTHING
        result == PasswordCheckReceiver.Result.CORRECT -> Step.SWITCH
        result == PasswordCheckReceiver.Result.WRONG -> Step.WRONG_PASSWORD
        else -> Step.CANNOT_CHECK
    }
}
