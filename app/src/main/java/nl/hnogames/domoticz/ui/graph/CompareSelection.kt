package nl.hnogames.domoticz.ui.graph

/** The choosing of devices to compare, without Android: at most [PaletteSlots.MAX_COMPARE], the anchor device (the one the screen came from) first and always in. */
object CompareSelection {
    /** The [selection] after a toggle; [refused] when a device was to be added beyond the limit. */
    class Result(val selection: List<Int>, val refused: Boolean)

    /** [current] cleaned (above 0, each once), with [anchor] moved to the front (or added), at most [max]. */
    @JvmStatic
    @JvmOverloads
    fun normalize(current: List<Int>, anchor: Int? = null, max: Int = PaletteSlots.MAX_COMPARE): List<Int> {
        val out = LinkedHashSet<Int>()
        if (anchor != null && anchor > 0) out.add(anchor)
        for (i in current) if (i > 0) out.add(i)
        return out.take(max)
    }

    /** Toggles [idx]: removed when chosen (the anchor stays), else added at the end, refused when [max] are chosen already. */
    @JvmStatic
    @JvmOverloads
    fun toggle(current: List<Int>, idx: Int, anchor: Int? = null, max: Int = PaletteSlots.MAX_COMPARE): Result {
        val base = normalize(current, anchor, max)
        if (idx <= 0) return Result(base, false)
        if (idx in base) return Result(if (idx == anchor) base else base - idx, false)
        if (base.size >= max) return Result(base, true)
        return Result(base + idx, false)
    }
}
