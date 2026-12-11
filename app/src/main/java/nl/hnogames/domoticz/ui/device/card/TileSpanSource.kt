package nl.hnogames.domoticz.ui.device.card

/** What the tile grid needs to know about an adapter to pack its rows (see [TilePacking]). */
interface TileSpanSource {
    /** Changes with every change of the item list, the order or the wanted spans, so a cached packing can be dropped. */
    fun spanVersion(): Long

    /** Wanted span of every item (the ad's included, ignored), in adapter positions without header rows. */
    fun wantedSpans(): IntArray

    /** Position of the ad item, or -1 when there is none. */
    fun adPosition(): Int

    /** True while the ad is loaded and shown. */
    fun isAdShown(): Boolean
}
