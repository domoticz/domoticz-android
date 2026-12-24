package nl.hnogames.domoticz.navigation

import android.view.Menu
import android.view.MenuItem
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.core.view.get
import androidx.core.view.isVisible
import androidx.core.view.size
import androidx.recyclerview.widget.RecyclerView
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
        fun onServer(index: Int)
        fun onUser(username: String)
    }

    private val context = navView.context
    private val header: View = navView.inflateHeaderView(R.layout.nav_drawer_header)
    private val serverView: TextView = header.findViewById(R.id.nav_header_server)
    private val userView: TextView = header.findViewById(R.id.nav_header_user)
    private val chevron: View = header.findViewById(R.id.nav_header_chevron)

    private val settings: View = LayoutInflater.from(context).inflate(R.layout.nav_drawer_settings, navView, false)
    private val menuView: View? = (0 until navView.childCount).map { navView.getChildAt(it) }
        .firstOrNull { it is RecyclerView }
    private val headerPaddingTop = header.paddingTop
    private var insetTop = 0
    private var insetBottom = 0

    private var groups: List<List<NavEntry>> = emptyList()
    private var servers: List<ServerRow> = emptyList()
    private var users: List<UserRow> = emptyList()
    private var selectedFragment: String? = null
    private var showingAccounts = false

    init {
        navView.addView(settings)
        settings.findViewById<View>(R.id.nav_settings_item).setOnClickListener {
            listener.onSettings()
            onClose?.invoke()
        }
        header.setOnClickListener {
            if (canSwitch()) {
                showingAccounts = !showingAccounts
                renderMenu()
            }
        }
        navView.setNavigationItemSelectedListener { item -> onItemSelected(item) }
    }

    private fun canSwitch() = DrawerAccounts.canSwitch(servers.size, users.size)

    /** Shows the destinations again; call when the drawer closes so it reopens on them. */
    fun onDrawerClosed() {
        if (showingAccounts) {
            showingAccounts = false
            renderMenu()
        }
    }

    /** Opens the server / user list, for the account button next to a closed sidebar. */
    fun showAccounts() {
        if (!canSwitch()) return
        showingAccounts = true
        renderMenu()
        // the button that was pressed is gone, so focus moves to what it opened
        header.post {
            header.requestFocus()
            header.sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_FOCUSED)
        }
    }

    private fun updateHeaderSwitching() {
        val can = canSwitch()
        header.isClickable = can
        header.isFocusable = can
        chevron.isVisible = can
        ViewCompat.replaceAccessibilityAction(
            header,
            AccessibilityActionCompat.ACTION_CLICK,
            if (can) context.getString(R.string.drawer_switch_account) else null,
            null
        )
    }

    /**
     * Applies the system bar insets: the status bar inset goes above the header, the navigation bar
     * inset below the pinned Settings row.
     */
    fun setInsets(top: Int, bottom: Int) {
        insetTop = top
        insetBottom = bottom
        header.setPadding(header.paddingLeft, headerPaddingTop + top, header.paddingRight, header.paddingBottom)
        settings.setPadding(settings.paddingLeft, settings.paddingTop, settings.paddingRight, bottom)
        updateListMargin()
    }

    /** Keeps the scrolling list above the pinned Settings row (or the navigation bar when it is hidden). */
    private fun updateListMargin() {
        val lp = menuView?.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        if (settings.isVisible) {
            settings.measure(
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            lp.bottomMargin = settings.measuredHeight
        } else {
            lp.bottomMargin = insetBottom
        }
        menuView.layoutParams = lp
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
        if (!canSwitch()) showingAccounts = false
        updateHeaderSwitching()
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
        // the pinned Settings row only belongs to the destination list
        settings.isVisible = !showingAccounts
        updateListMargin()
        if (showingAccounts) renderAccounts(menu) else renderDestinations(menu)
        chevron.animate().rotation(if (showingAccounts) 180f else 0f).setDuration(150).start()
        applySelection()
    }

    private fun renderDestinations(menu: Menu) {
        DrawerMenuPlan.plan(groups).forEach { item ->
            menu.add(item.groupId, item.itemId, item.order, item.entry.title).apply {
                setIcon(item.entry.iconRes)
                isCheckable = true
            }
        }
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
            item.isChecked = id != null && item.itemId == id
        }
    }

    private fun onItemSelected(item: MenuItem): Boolean {
        val id = item.itemId
        when {
            showingAccounts && id >= USER_BASE -> {
                users.getOrNull(id - USER_BASE)?.let { listener.onUser(it.username) }
                showingAccounts = false
                renderMenu()
            }
            showingAccounts && id >= SERVER_BASE -> {
                if (servers.getOrNull(id - SERVER_BASE) != null) listener.onServer(id - SERVER_BASE)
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
        const val ACCOUNT_GROUP = 1001
        const val SERVER_SECTION_ID = 1001
        const val USER_SECTION_ID = 1002
        const val SERVER_BASE = 2000
        const val USER_BASE = 3000
    }
}
