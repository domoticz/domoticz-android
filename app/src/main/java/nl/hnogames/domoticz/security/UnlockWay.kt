package nl.hnogames.domoticz.security

/** What the lock screen offers, given what this phone and the active server have. */
data class UnlockWay(
    val biometrics: Boolean,
    val password: Boolean,
    /** The screen lock of the phone, only when there is nothing else. */
    val screenLock: Boolean,
) {
    /** Nothing can prove who this is: let in and say so, instead of shutting the owner out. */
    val letIn: Boolean get() = !biometrics && !password && !screenLock

    companion object {
        /** [biometrics] are usable, [password] is set for the server, [screenLock] is set up on the phone. */
        fun of(biometrics: Boolean, password: Boolean, screenLock: Boolean) =
            UnlockWay(biometrics, password, screenLock && !biometrics && !password)

        /** Whether [entered] is the password of the server. */
        fun accepts(entered: String?, password: String?): Boolean = !entered.isNullOrEmpty() && entered == password
    }
}
