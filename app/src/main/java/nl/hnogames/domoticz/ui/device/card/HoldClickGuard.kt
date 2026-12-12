package nl.hnogames.domoticz.ui.device.card

/**
 * Whether the lifting of the finger on a tile may count as a tap. Pure, so it runs on the JVM.
 *
 * A press that lasted as long as the long-press timeout is a hold, not a tap: it never clicks, whether the view's own
 * long click fired (a normal list) or not (sort mode, where the touch helper takes the hold and the card has no
 * long-click listener, so the view would click on UP).
 */
object HoldClickGuard {
    /** True when the UP of the touch must not click. */
    @JvmStatic
    fun suppressClick(longPressFired: Boolean, heldMillis: Long, longPressTimeout: Long): Boolean =
        longPressFired || heldMillis >= longPressTimeout
}
