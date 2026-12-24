package nl.hnogames.domoticz.navigation

import android.os.Build
import android.view.View
import android.widget.ImageButton
import androidx.appcompat.widget.TooltipCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import nl.hnogames.domoticz.R

/**
 * The navigation next to the content on wide windows: an icon rail, or the full sidebar ([NavDrawer]) after the expand
 * button. [remembered] is the saved choice; [onRemember] saves it and [onWidthChanged] tells the content.
 */
class NavSidePane(
    private val pane: View,
    remembered: Boolean,
    private val onRemember: (Boolean) -> Unit,
    private val onWidthChanged: Runnable
) {
    private val strip: View = pane.findViewById(R.id.nav_status_strip)
    private val body: View = pane.findViewById(R.id.nav_pane_body)
    private val toggle: ImageButton = pane.findViewById(R.id.nav_toggle)
    private val railView: View = pane.findViewById(R.id.nav_rail)
    private val navView: View = pane.findViewById(R.id.nav_view)
    private var drawer: NavDrawer? = null
    private var rail: NavRail? = null
    private var state = NavPaneState(remembered)
    private var insetStart = 0

    private val baseWidth: Int
        get() = pane.resources.getDimensionPixelSize(
            if (state.expanded) R.dimen.nav_sidebar_width else R.dimen.nav_rail_width
        )

    init {
        // the pane is padded by setInsets only; else the NavigationView would add the status bar below the strip
        ViewCompat.setOnApplyWindowInsetsListener(pane) { _, _ -> WindowInsetsCompat.CONSUMED }
    }

    /** The room the pane takes of the screen width. */
    val widthDp: Int
        get() = ContentColumns.paneWidthDp(
            baseWidth, insetStart, pane.resources.displayMetrics.density,
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM
        )

    fun attach(drawer: NavDrawer, listener: NavDrawer.Listener) {
        this.drawer = drawer
        rail = NavRail(railView, object : NavRail.Listener {
            override fun onDestination(fragment: String) = listener.onDestination(fragment)
            override fun onSettings() = listener.onSettings()
            override fun onAccounts() {
                change(state.openAccounts())
                drawer.showAccounts()
            }
        })
        toggle.setOnClickListener { change(state.toggle()) }
        show()
    }

    fun render(groups: List<List<NavEntry>>, canSwitch: Boolean, serverName: String) {
        rail?.render(groups, canSwitch, serverName)
    }

    fun setSelected(fragmentClassName: String?) {
        rail?.setSelected(fragmentClassName)
    }

    /** Something was picked in the sidebar. */
    fun onPicked() = change(state.onPicked(), returnFocus = true)

    /** True when Back closed the sidebar. */
    fun onBack(): Boolean {
        change(state.onBack() ?: return false, returnFocus = true)
        return true
    }

    /** [left] and [right] are the side insets this pane has to take, one of them zero. */
    fun setInsets(left: Int, right: Int, top: Int, bottom: Int) {
        val before = widthDp
        insetStart = left + right
        strip.updateLayoutParams { height = top }
        body.updatePadding(left = left, right = right)
        railView.updatePadding(bottom = bottom)
        drawer?.setInsets(0, bottom)
        applyWidth()
        // only a changed width: telling the content lays it out again, which may dispatch the same insets
        if (widthDp != before) onWidthChanged.run()
    }

    private fun change(next: NavPaneState, returnFocus: Boolean = false) {
        if (next == state) return
        val before = state
        state = next
        if (next.remembered != before.remembered) onRemember(next.remembered)
        if (next.expanded == before.expanded) return
        if (!next.expanded) drawer?.onDrawerClosed()
        show()
        onWidthChanged.run()
        // Back or a pick closed it: what had the focus is gone, so it returns to the button that opened the sidebar
        if (returnFocus) rail?.focusAccounts()
    }

    private fun show() {
        val expanded = state.expanded
        railView.isVisible = !expanded
        navView.isVisible = expanded
        toggle.setImageResource(if (expanded) R.drawable.menu_open_24px else R.drawable.menu_24px)
        val description = pane.context.getString(if (expanded) R.string.nav_collapse else R.string.nav_expand)
        toggle.contentDescription = description
        TooltipCompat.setTooltipText(toggle, description)
        applyWidth()
    }

    private fun applyWidth() {
        val wanted = baseWidth + insetStart
        if (pane.layoutParams.width != wanted) pane.updateLayoutParams { width = wanted }
    }
}
