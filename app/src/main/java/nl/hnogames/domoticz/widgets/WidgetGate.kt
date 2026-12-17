package nl.hnogames.domoticz.widgets

/** What a widget does for each entitlement status. Pure: no Android, no RevenueCat. */
enum class WidgetGateAction {
    /** Premium: draw, fetch and accept commands as usual. */
    NORMAL,

    /** Free: the upsell screen replaces the content. */
    UPSELL,

    /** Unknown (offline, timeout, not configured): draw the cache as is, no fetch, no upsell. */
    CACHE_ONLY
}

/** What a toggle or stop tap does once the status is known. */
enum class WidgetCommandOutcome { SEND, REDRAW_UPSELL, REDRAW_CACHE }

object WidgetGate {
    @JvmStatic
    fun actionFor(status: WidgetPremium): WidgetGateAction = when (status) {
        WidgetPremium.PREMIUM -> WidgetGateAction.NORMAL
        WidgetPremium.FREE -> WidgetGateAction.UPSELL
        WidgetPremium.UNKNOWN -> WidgetGateAction.CACHE_ONLY
    }

    /** Only a premium widget talks to the server. */
    @JvmStatic
    fun mayFetch(status: WidgetPremium): Boolean = status == WidgetPremium.PREMIUM

    @JvmStatic
    fun commandOutcome(status: WidgetPremium): WidgetCommandOutcome = when (status) {
        WidgetPremium.PREMIUM -> WidgetCommandOutcome.SEND
        WidgetPremium.FREE -> WidgetCommandOutcome.REDRAW_UPSELL
        WidgetPremium.UNKNOWN -> WidgetCommandOutcome.REDRAW_CACHE
    }

    /** The config screen never blocks a user whose status could not be determined. */
    @JvmStatic
    fun configBlocked(status: WidgetPremium): Boolean = status == WidgetPremium.FREE
}
