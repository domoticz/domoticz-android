package nl.hnogames.domoticz.security

import nl.hnogames.domoticzapi.Containers.ServerInfo
import java.security.MessageDigest

/**
 * The passwords of the active server which open the lock. They do not depend on the network the phone is on.
 * No data class: they must not end up in a string.
 */
class LockPasswords private constructor(
    private val passwords: List<String>,
    /** The stored servers could not be read: there may be a password which is not known here. */
    val unreadable: Boolean,
) {
    val isSet: Boolean get() = passwords.isNotEmpty()

    /** An empty password never matches. */
    fun accepts(entered: String?): Boolean {
        if (entered.isNullOrEmpty()) return false
        val bytes = entered.toByteArray()
        // each one is compared, in constant time
        return passwords.fold(false) { found, password -> MessageDigest.isEqual(password.toByteArray(), bytes) or found }
    }

    companion object {
        /** The local password counts only when the app uses the local address by itself, the remote one unless it never does. */
        fun of(
            local: String?,
            remote: String?,
            useOnlyLocal: Boolean,
            localAddressDifferent: Boolean,
            unreadable: Boolean = false,
        ) = LockPasswords(
            listOfNotNull(
                local.takeIf { useOnlyLocal || localAddressDifferent },
                remote.takeIf { !useOnlyLocal },
            ).filter { it.isNotEmpty() },
            unreadable,
        )

        /** Those of the active [server], which is null when there is none. */
        fun of(server: ServerInfo?, unreadable: Boolean): LockPasswords = server?.let {
            of(
                it.localServerPassword,
                it.remoteServerPassword,
                it.useOnlyLocal,
                it.isLocalServerAddressDifferent,
                unreadable || it.hasUnreadableLogin(),
            )
        } ?: none(unreadable)

        /**
         * Those of the saved servers. When the stored list is [damaged], one of them cannot be read ([hasUnreadable]) or
         * nothing can be read at all, [unreadable] says so.
         */
        fun read(damaged: () -> Boolean, hasUnreadable: () -> Boolean, active: () -> ServerInfo?): LockPasswords =
            runCatching {
                val unreadable = damaged() || hasUnreadable()
                of(active(), unreadable)
            }.getOrElse { none(unreadable = true) }

        /** No active server, or none which can be read. */
        fun none(unreadable: Boolean) = LockPasswords(emptyList(), unreadable)
    }
}
