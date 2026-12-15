package nl.hnogames.domoticz.navigation

/** A server row in the drawer; [active] marks the server currently in use. */
data class ServerRow(val name: String, val active: Boolean)

/** A user as listed in the server configuration. */
data class ConfigUser(val username: String, val label: String, val enabled: Boolean)

/** A user row in the drawer. [label] is null for the logged in user. */
data class UserRow(val username: String, val label: String?, val enabled: Boolean, val current: Boolean)

enum class UserClick { NONE, UPSELL, DISABLED, ASK_PASSWORD }

object DrawerAccounts {
    /** Server rows, only when multi-server is on and more than one server is enabled. */
    @JvmStatic
    fun servers(enabledServerNames: List<String>, activeIndex: Int, multiServerEnabled: Boolean): List<ServerRow> {
        if (!multiServerEnabled || enabledServerNames.size <= 1) return emptyList()
        return enabledServerNames.mapIndexed { i, name -> ServerRow(name, i == activeIndex) }
    }

    /** Index of the first server whose id equals [activeId], or -1 when there is none (null ids never match). */
    @JvmStatic
    fun activeIndex(serverIds: List<String?>, activeId: String?): Int =
        if (activeId == null) -1 else serverIds.indexOf(activeId)

    /** Whether the header has anything to switch to. */
    @JvmStatic
    fun canSwitch(serverCount: Int, userCount: Int): Boolean = serverCount > 0 || userCount > 1

    /** The current user first, then the other config users, deduplicated by username. */
    @JvmStatic
    fun users(currentUsername: String?, configUsers: List<ConfigUser>): List<UserRow> {
        val rows = ArrayList<UserRow>()
        val seen = HashSet<String>()
        if (currentUsername != null) {
            rows.add(UserRow(currentUsername, null, true, true))
            seen.add(currentUsername)
        }
        for (user in configUsers) {
            if (seen.add(user.username)) rows.add(UserRow(user.username, user.label, user.enabled, false))
        }
        return rows
    }

    /** Switching user is a premium feature and needs the password of the chosen user. */
    @JvmStatic
    @JvmOverloads
    fun onUserClick(isCurrent: Boolean, isPremium: Boolean, isEnabled: Boolean = true): UserClick = when {
        isCurrent -> UserClick.NONE
        !isPremium -> UserClick.UPSELL
        !isEnabled -> UserClick.DISABLED
        else -> UserClick.ASK_PASSWORD
    }

    /** Clicking the active server does nothing; any other server is switched to. */
    @JvmStatic
    fun onServerClick(isActive: Boolean): Boolean = !isActive
}
