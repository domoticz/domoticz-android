package nl.hnogames.domoticz.ui.graph

/**
 * Which colour slot a series id gets: stable, so the same series has the same colour in every range and on every screen.
 * Slots 0..2 are the theme colours (primary, tertiary, secondary), from 3 on fixed hues. A last year overlay (id ending in
 * [LAST_YEAR_SUFFIX]) has the slot of its base series. No Android types.
 */
object PaletteSlots {
    const val LAST_YEAR_SUFFIX = "_ly"
    const val THEME_SLOTS = 3

    private val KNOWN = mapOf(
        SeriesMapper.TEMP to 0, SeriesMapper.SETPOINT to 1, SeriesMapper.HUMIDITY to 2, SeriesMapper.BAROMETER to 3,
        SeriesMapper.VALUE to 0, SeriesMapper.VALUE2 to 1, SeriesMapper.USAGE to 0, SeriesMapper.DELIVERY to 2,
        SeriesMapper.COUNTER to 1, SeriesMapper.SPEED to 0, SeriesMapper.DIRECTION to 2, SeriesMapper.UV to 0,
        SeriesMapper.U to 0, SeriesMapper.RAIN to 0, SeriesMapper.CO2 to 0, SeriesMapper.LUX to 0
    )

    /** The most series a compare view colours apart. */
    const val MAX_COMPARE = 8

    /** Slots 0..n-1 in the order of [ids] (first [MAX_COMPARE] distinct base ids), so every compared device has its own colour; the rest keep the hash slot. */
    @JvmStatic
    fun forCompare(ids: List<String>): Map<String, Int> {
        val out = LinkedHashMap<String, Int>()
        for (id in ids) {
            if (out.size >= MAX_COMPARE) break
            out.getOrPut(baseId(id)) { out.size }
        }
        return out
    }

    /** The id of the series an overlay [id] belongs to ([id] itself for a normal series). */
    @JvmStatic
    fun baseId(id: String): String = id.removeSuffix(LAST_YEAR_SUFFIX)

    /** The slot of [id] among [slots] (the count of colours, at least [THEME_SLOTS] + 1). Unknown ids (compared devices) are spread over all slots by a stable hash of the id. */
    @JvmStatic
    fun slot(id: String, slots: Int): Int {
        val base = baseId(id)
        val n = slots.coerceAtLeast(THEME_SLOTS + 1)
        KNOWN[base]?.let { return it % n }
        var h = 0
        for (c in base) h = h * 31 + c.code
        return Math.floorMod(h, n)
    }
}
