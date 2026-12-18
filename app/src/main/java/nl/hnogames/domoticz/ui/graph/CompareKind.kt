package nl.hnogames.domoticz.ui.graph

/**
 * Which devices can be compared: those with the same kind. The kind is the graph sensor of the device ("temp", "rain", "wind",
 * ...); for the sensors whose devices measure different things in different units (counters, percentage and custom sensors)
 * the sub type is part of it, so a gas meter is not offered next to an electricity meter. No Android types.
 */
object CompareKind {
    private val MIXED_UNIT = setOf("counter", "percentage")

    /** The kind of a device with graph [sensor] (see GraphSensorResolver.forSparkline) of [type] and [subType]; null when it has no graph. */
    @JvmStatic
    fun of(sensor: String?, type: String?, subType: String?): String? {
        val s = sensor?.trim().orEmpty().lowercase()
        if (s.isEmpty()) return null
        if (s !in MIXED_UNIT) return s
        val sub = subType?.trim().orEmpty().ifEmpty { type?.trim().orEmpty() }.lowercase()
        return if (sub.isEmpty()) s else "$s:$sub"
    }
}

/** A device the compare mode can show: its [idx], [name] and [kind] (see [CompareKind]). */
data class CompareCandidate(val idx: Int, val name: String, val kind: String)

/** Picks the candidates of a kind. */
object CompareCandidates {
    /** The candidates of [kind], in the order given. */
    @JvmStatic
    fun ofKind(all: List<CompareCandidate>, kind: String?): List<CompareCandidate> =
        if (kind == null) emptyList() else all.filter { it.kind == kind }

    /** The candidates of the kind of device [anchorIdx]; empty when it is not among [all]. */
    @JvmStatic
    fun sameKindAs(all: List<CompareCandidate>, anchorIdx: Int): List<CompareCandidate> =
        ofKind(all, all.firstOrNull { it.idx == anchorIdx }?.kind)
}
