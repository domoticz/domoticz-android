package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticz.widgets.data.WidgetEntity

/** What a widget shows; [CONTENT] is the cached device (see [WidgetState.stale]). */
enum class WidgetScreen {
    /** No saved configuration for this widget id: tap to pick a device. */
    CONFIGURE,

    /** The server the widget is pinned to is no longer in the server list. */
    SERVER_MISSING,

    /** Configured, but nothing cached yet (first fetch pending or failed). */
    WAITING,

    /** Free flavour user: tap to upgrade. Only the display changes, the saved config is kept. */
    UPSELL,

    /** The cached device or scene. */
    CONTENT
}

data class WidgetState(val screen: WidgetScreen, val stale: Boolean = false)

/** The extra line under a cached widget that tells the user the data is not live. */
enum class WidgetFooter { NONE, UPDATED_AT, OFFLINE }

/** Error codes stored in WidgetEntity.lastErrorCode; 0 is success. */
object WidgetErrors {
    const val NONE = 0
    const val NETWORK = 1
    const val TIMEOUT = 2
    const val NO_DATA = 3
    const val SERVER_MISSING = 4
    const val UNKNOWN = 5
}

/** Pure decisions for the widget screen and the staleness hint. */
object WidgetScreens {
    /** Cached data older than this is labelled with its time even without a failed refresh. */
    const val STALE_AFTER_MS = 60L * 60L * 1000L

    @JvmStatic
    fun decide(
        configPresent: Boolean,
        serverResolvable: Boolean,
        cacheJson: String?,
        cachedAt: Long,
        lastAttemptAt: Long,
        lastErrorCode: Int,
        now: Long,
        upsell: Boolean = false
    ): WidgetState {
        if (upsell) return WidgetState(WidgetScreen.UPSELL)
        if (!configPresent) return WidgetState(WidgetScreen.CONFIGURE)
        if (!serverResolvable) return WidgetState(WidgetScreen.SERVER_MISSING)
        if (cacheJson.isNullOrEmpty()) return WidgetState(WidgetScreen.WAITING)
        val stale = isOffline(cachedAt, lastAttemptAt, lastErrorCode) || isOld(cachedAt, now)
        return WidgetState(WidgetScreen.CONTENT, stale)
    }

    /** The last refresh failed and nothing newer than that attempt was cached since. */
    @JvmStatic
    fun isOffline(cachedAt: Long, lastAttemptAt: Long, lastErrorCode: Int): Boolean =
        lastErrorCode != WidgetErrors.NONE && lastAttemptAt >= cachedAt

    @JvmStatic
    fun isOld(cachedAt: Long, now: Long): Boolean = now - cachedAt > STALE_AFTER_MS

    @JvmStatic
    fun footer(state: WidgetState, cachedAt: Long, lastAttemptAt: Long, lastErrorCode: Int): WidgetFooter = when {
        state.screen != WidgetScreen.CONTENT || !state.stale -> WidgetFooter.NONE
        isOffline(cachedAt, lastAttemptAt, lastErrorCode) -> WidgetFooter.OFFLINE
        else -> WidgetFooter.UPDATED_AT
    }
}

/** Pure debounce for refreshes, keyed on WidgetEntity.lastAttemptAt (success and failure both count). */
object RefreshPolicy {
    const val MIN_INTERVAL_MS = 60_000L

    /**
     * A graph widget is fetched at most this often: its graph moves slowly and one fetch is a whole graph response. Below the
     * ~30 minute period of the refresh work, so the jitter of a run never makes it skip one.
     */
    const val GRAPH_MIN_INTERVAL_MS = 25L * 60L * 1000L

    /** The shortest time between two attempts of a widget of [kind] (see [WidgetKind]). */
    @JvmStatic
    fun minIntervalMs(kind: String?): Long = if (WidgetKind.isGraph(kind)) GRAPH_MIN_INTERVAL_MS else MIN_INTERVAL_MS

    /**
     * Whether a fetch started for [captured] may still write its result: the row [current] (read again just before the write)
     * must be the same pick (kind, entity, server and custom value). A widget reconfigured while the fetch ran has another one,
     * and the old answer must neither fill its cache nor count as its attempt.
     */
    @JvmStatic
    fun mayWrite(captured: WidgetEntity, current: WidgetEntity?): Boolean =
        current != null && current.kind == captured.kind && current.customValue == captured.customValue &&
            current.entityIdx == captured.entityIdx && current.isScene == captured.isScene &&
            (legacyUnpinned(captured) || (current.serverId == captured.serverId && current.serverName == captured.serverName))

    /** A legacy row has no pin yet; the fetch itself pins it, so a later read of the row differs only by that. */
    private fun legacyUnpinned(e: WidgetEntity): Boolean = e.serverId.isNullOrEmpty() && e.serverName.isNullOrEmpty()

    /** As [minIntervalMs], but a graph widget whose cache cannot be read ([cacheUsable] false) only waits the short interval: it shows Loading until a fetch fills it. */
    @JvmStatic
    fun minIntervalMs(kind: String?, cacheUsable: Boolean): Long = if (cacheUsable) minIntervalMs(kind) else MIN_INTERVAL_MS

    /**
     * False when an attempt was made less than [minIntervalMs] of [kind] ago. [force] (a user action, a purchase, a command)
     * bypasses it. A clock that went backwards (lastAttemptAt in the future) does not block forever. [cacheUsable] false
     * (a graph cache that does not decode) shortens the wait to [MIN_INTERVAL_MS].
     */
    @JvmStatic
    @JvmOverloads
    fun shouldRefresh(lastAttemptAt: Long, now: Long, force: Boolean, kind: String? = WidgetKind.DEVICE, cacheUsable: Boolean = true): Boolean {
        if (force || lastAttemptAt <= 0L) return true
        val age = now - lastAttemptAt
        return age < 0L || age >= minIntervalMs(kind, cacheUsable)
    }
}
