package nl.hnogames.domoticz.navigation

/**
 * Pure: whether the sidebar next to the content is open. [remembered] is the user's saved choice, [temporary] an opening
 * for one pick from the account list, which is never saved.
 */
data class NavPaneState(val remembered: Boolean, val temporary: Boolean = false) {
    val expanded: Boolean get() = remembered || temporary

    /** The expand button. A temporary sidebar is only closed; the saved choice stays. */
    fun toggle(): NavPaneState = if (temporary) copy(temporary = false) else copy(remembered = !remembered)

    /** The account button of the rail; an open sidebar already has the list. */
    fun openAccounts(): NavPaneState = if (remembered) this else copy(temporary = true)

    /** Something was picked in the sidebar. */
    fun onPicked(): NavPaneState = copy(temporary = false)

    /** The state after Back, or null when Back is not the sidebar's to take. */
    fun onBack(): NavPaneState? = if (temporary) copy(temporary = false) else null
}
