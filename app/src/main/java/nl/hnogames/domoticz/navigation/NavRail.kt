package nl.hnogames.domoticz.navigation

import android.graphics.Rect
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import androidx.appcompat.widget.TooltipCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import nl.hnogames.domoticz.R

/** Binds the icon rail (nav_rail.xml) to the drawer model: the destinations, then the account and Settings buttons. */
class NavRail(private val root: View, private val listener: Listener) {
    interface Listener {
        fun onDestination(fragment: String)
        fun onSettings()
        fun onAccounts()
    }

    private val items: ViewGroup = root.findViewById(R.id.nav_rail_items)
    private val account: ImageButton = root.findViewById(R.id.nav_rail_account)
    private var model: List<RailItem>? = null
    private var groups: List<List<NavEntry>> = emptyList()
    private val buttons = mutableMapOf<Int, View>()
    private var selectedFragment: String? = null
    private var revealed: View? = null

    init {
        val settings: View = root.findViewById(R.id.nav_rail_settings)
        TooltipCompat.setTooltipText(settings, settings.contentDescription)
        settings.setOnClickListener { listener.onSettings() }
        TooltipCompat.setTooltipText(account, account.contentDescription)
        account.setOnClickListener { listener.onAccounts() }
    }

    fun render(groups: List<List<NavEntry>>, canSwitch: Boolean, serverName: String) {
        this.groups = groups
        account.isVisible = canSwitch
        ViewCompat.setStateDescription(account, serverName)
        val next = RailModel.of(groups)
        // unchanged buttons stay, so focus and the scroll position survive a refresh of the configuration
        if (next != model) {
            model = next
            build(next)
        }
        applySelection()
    }

    /** Selects the button showing [fragmentClassName], or none. */
    fun setSelected(fragmentClassName: String?) {
        selectedFragment = fragmentClassName
        applySelection()
    }

    /** Gives the account button keyboard and TalkBack focus, once the rail shows again. */
    fun focusAccounts() {
        account.post {
            account.requestFocus()
            ViewCompat.performAccessibilityAction(account, AccessibilityNodeInfoCompat.ACTION_ACCESSIBILITY_FOCUS, null)
        }
    }

    private fun build(model: List<RailItem>) {
        items.removeAllViews()
        buttons.clear()
        val inflater = LayoutInflater.from(root.context)
        model.forEach { item ->
            if (item.divider) inflater.inflate(R.layout.nav_rail_divider, items, true)
            val button = inflater.inflate(R.layout.nav_rail_item, items, false) as ImageButton
            button.setImageResource(item.entry.iconRes)
            button.contentDescription = item.entry.title
            TooltipCompat.setTooltipText(button, item.entry.title)
            button.setOnClickListener { listener.onDestination(item.entry.fragment) }
            buttons[item.entry.id] = button
            items.addView(button)
        }
    }

    private fun applySelection() {
        val id = DrawerDestinations.idForFragment(groups, selectedFragment)
        buttons.forEach { (key, button) -> button.isSelected = key == id }
        reveal(id?.let { buttons[it] })
    }

    /** Scrolls a newly selected button into view; a refresh of the same one leaves the user's scrolling alone. */
    private fun reveal(button: View?) {
        if (button == null || button === revealed) return
        revealed = button
        // after a recreate, or with the rail hidden, it has no position yet
        button.doOnLayout {
            it.post { it.requestRectangleOnScreen(Rect(0, 0, it.width, it.height), true) }
        }
    }
}
