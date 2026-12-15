package nl.hnogames.domoticz.navigation

import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.TextView
import androidx.core.view.get
import androidx.core.view.size
import com.google.android.material.navigation.NavigationView
import nl.hnogames.domoticz.R

/**
 * Binds a [NavigationView] to the drawer model: renders the destination groups, a non checkable
 * Settings item, and switches the menu to a server / user list when the header is tapped.
 * [onClose] is called after an entry is picked; it is nullable so a permanent drawer or rail can reuse this.
 */
class NavDrawer(
    private val navView: NavigationView,
    private val onClose: (() -> Unit)?,
    private val listener: Listener
) {
    interface Listener {
        fun onDestination(fragment: String)
        fun onSettings()
        fun onServer(name: String)
        fun onUser(username: String)
    }

    private val context = navView.context
    private val header: View = navView.inflateHeaderView(R.layout.nav_drawer_header)
    private val serverView: TextView = header.findViewById(R.id.nav_header_server)
    private val userView: TextView = header.findViewById(R.id.nav_header_user)
    private val chevron: View = header.findViewById(R.id.nav_header_chevron)

    private var groups: List<List<NavEntry>> = emptyList()
    private var servers: List<ServerRow> = emptyList()
    private var users: List<UserRow> = emptyList()
    private var selectedFragment: String? = null
    private var showingAccounts = false

    init {
        header.setOnClickListener {
            showingAccounts = !showingAccounts
            renderMenu()
        }
        navView.setNavigationItemSelectedListener { item -> onItemSelected(item) }
    }

    /** Re-renders the header and menu from the given model. */
    fun render(
        groups: List<List<NavEntry>>,
        serverName: String,
        username: String,
        servers: List<ServerRow>,
        users: List<UserRow>
    ) {
        this.groups = groups
        this.servers = servers
        this.users = users
        serverView.text = serverName
        userView.text = username
        // nothing to switch to: leave the account list
        if (servers.isEmpty() && users.size <= 1) showingAccounts = false
        renderMenu()
    }

    /** Checks the item showing [fragmentClassName], or clears the selection when there is none. */
    fun setSelected(fragmentClassName: String?) {
        selectedFragment = fragmentClassName
        applySelection()
    }

    private fun renderMenu() {
        val menu = navView.menu
        menu.clear()
        if (showingAccounts) renderAccounts(menu) else renderDestinations(menu)
        chevron.animate().rotation(if (showingAccounts) 180f else 0f).setDuration(150).start()
        applySelection()
    }

    private fun renderDestinations(menu: Menu) {
        groups.forEachIndexed { index, group ->
            group.forEachIndexed { order, entry ->
                menu.add(index + 1, entry.id, order, entry.title).apply {
                    setIcon(entry.iconRes)
                    isCheckable = true
                }
            }
        }
        // Settings has its own last group and is never checked
        menu.add(SETTINGS_GROUP, SETTINGS_ID, 0, R.string.action_settings).setIcon(R.drawable.settings_24px)
    }

    private fun renderAccounts(menu: Menu) {
        if (servers.isNotEmpty()) {
            val sub = menu.addSubMenu(ACCOUNT_GROUP, SERVER_SECTION_ID, 0, R.string.drawer_servers)
            servers.forEachIndexed { i, row ->
                sub.add(ACCOUNT_GROUP, SERVER_BASE + i, i, row.name).apply {
                    isCheckable = true
                    isChecked = row.active
                }
            }
        }
        if (users.isNotEmpty()) {
            val sub = menu.addSubMenu(ACCOUNT_GROUP, USER_SECTION_ID, 1, R.string.drawer_users)
            users.forEachIndexed { i, row ->
                val title = if (row.label.isNullOrEmpty()) row.username else "${row.username} (${row.label})"
                sub.add(ACCOUNT_GROUP, USER_BASE + i, i, title).apply {
                    isCheckable = true
                    isChecked = row.current
                    isEnabled = row.enabled
                }
            }
        }
    }

    private fun applySelection() {
        if (showingAccounts) return
        val id = DrawerDestinations.idForFragment(groups, selectedFragment)
        val menu = navView.menu
        for (i in 0 until menu.size) {
            val item = menu[i]
            if (item.groupId != SETTINGS_GROUP) item.isChecked = id != null && item.itemId == id
        }
    }

    private fun onItemSelected(item: MenuItem): Boolean {
        val id = item.itemId
        when {
            id == SETTINGS_ID -> {
                listener.onSettings()
            }
            showingAccounts && id >= USER_BASE -> {
                users.getOrNull(id - USER_BASE)?.let { listener.onUser(it.username) }
                showingAccounts = false
                renderMenu()
            }
            showingAccounts && id >= SERVER_BASE -> {
                servers.getOrNull(id - SERVER_BASE)?.let { listener.onServer(it.name) }
                showingAccounts = false
                renderMenu()
            }
            else -> {
                val entry = groups.asSequence().flatten().firstOrNull { it.id == id } ?: return false
                listener.onDestination(entry.fragment)
            }
        }
        onClose?.invoke()
        return true
    }

    private companion object {
        const val SETTINGS_GROUP = 1000
        const val ACCOUNT_GROUP = 1001
        const val SETTINGS_ID = 1000
        const val SERVER_SECTION_ID = 1001
        const val USER_SECTION_ID = 1002
        const val SERVER_BASE = 2000
        const val USER_BASE = 3000
    }
}
