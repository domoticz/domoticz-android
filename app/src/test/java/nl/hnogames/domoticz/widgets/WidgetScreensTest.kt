package nl.hnogames.domoticz.widgets

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetScreensTest {
    private val now = 10_000_000_000L
    private val json = "{\"idx\":\"1\"}"

    private fun decide(
        config: Boolean = true,
        server: Boolean = true,
        cache: String? = json,
        cachedAt: Long = now - 1_000,
        attemptAt: Long = now - 1_000,
        error: Int = 0
    ) = WidgetScreens.decide(config, server, cache, cachedAt, attemptAt, error, now)

    @Test
    fun noConfigIsConfigureWhateverElseIsThere() {
        assertEquals(WidgetState(WidgetScreen.CONFIGURE), decide(config = false))
        assertEquals(WidgetState(WidgetScreen.CONFIGURE), decide(config = false, server = false, cache = null))
    }

    @Test
    fun missingServerBeatsTheCache() {
        assertEquals(WidgetState(WidgetScreen.SERVER_MISSING), decide(server = false))
    }

    @Test
    fun noCacheWaits() {
        assertEquals(WidgetState(WidgetScreen.WAITING), decide(cache = null))
        assertEquals(WidgetState(WidgetScreen.WAITING), decide(cache = ""))
        // a failed first attempt with nothing cached is still waiting, never an error placeholder
        assertEquals(WidgetState(WidgetScreen.WAITING), decide(cache = null, error = WidgetErrors.NETWORK))
    }

    @Test
    fun freshCacheIsNotStale() {
        assertEquals(WidgetState(WidgetScreen.CONTENT, stale = false), decide())
    }

    @Test
    fun failedLastRefreshMakesTheCacheStale() {
        assertEquals(
            WidgetState(WidgetScreen.CONTENT, stale = true),
            decide(cachedAt = now - 5_000, attemptAt = now - 1_000, error = WidgetErrors.TIMEOUT)
        )
    }

    @Test
    fun errorOlderThanTheCacheIsIgnored() {
        // the cache was written after the failed attempt (a later success, or the config activity seed)
        assertEquals(
            WidgetState(WidgetScreen.CONTENT, stale = false),
            decide(cachedAt = now - 1_000, attemptAt = now - 5_000, error = WidgetErrors.NETWORK)
        )
    }

    @Test
    fun oldCacheIsStaleEvenWithoutAnError() {
        assertEquals(
            WidgetState(WidgetScreen.CONTENT, stale = true),
            decide(cachedAt = now - WidgetScreens.STALE_AFTER_MS - 1, attemptAt = now - 1_000)
        )
    }

    @Test
    fun staleThresholdIsExclusive() {
        assertEquals(false, WidgetScreens.isOld(now - WidgetScreens.STALE_AFTER_MS, now))
        assertEquals(true, WidgetScreens.isOld(now - WidgetScreens.STALE_AFTER_MS - 1, now))
        // a clock that went back is not stale
        assertEquals(false, WidgetScreens.isOld(now + 5_000, now))
    }

    @Test
    fun footerLabels() {
        val fresh = WidgetState(WidgetScreen.CONTENT, stale = false)
        val stale = WidgetState(WidgetScreen.CONTENT, stale = true)
        assertEquals(WidgetFooter.NONE, WidgetScreens.footer(fresh, 100, 100, 0))
        assertEquals(WidgetFooter.OFFLINE, WidgetScreens.footer(stale, 100, 200, WidgetErrors.NETWORK))
        assertEquals(WidgetFooter.UPDATED_AT, WidgetScreens.footer(stale, 100, 200, WidgetErrors.NONE))
        // an old error that the cache has overtaken: only the age is left to show
        assertEquals(WidgetFooter.UPDATED_AT, WidgetScreens.footer(stale, 300, 200, WidgetErrors.NETWORK))
        assertEquals(WidgetFooter.NONE, WidgetScreens.footer(WidgetState(WidgetScreen.WAITING), 0, 0, 0))
    }
}
