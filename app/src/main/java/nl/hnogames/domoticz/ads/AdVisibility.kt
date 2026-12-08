package nl.hnogames.domoticz.ads

/** Implemented by adapters that host the ad item, so layout code knows whether the ad currently takes space. */
interface AdVisibility {
    /** True while an ad is loaded and shown; false while the ad item is hidden (0 height). */
    fun isAdShown(): Boolean
}
