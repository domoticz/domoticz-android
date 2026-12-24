package nl.hnogames.domoticz.triggers.routine

import org.altbeacon.beacon.Identifier
import org.altbeacon.beacon.Region

/** Pure: the regions beacon scanning monitors. A region is known by its name. */
object BeaconRegions {
    /** Throws for a UUID that cannot be read. */
    @JvmStatic
    fun region(name: String?, uuid: String?, major: Int, minor: Int): Region = Region(
        name, Identifier.parse(uuid), Identifier.parse(major.toString()), Identifier.parse(minor.toString()),
    )

    /** [region] of each of [items]; one that cannot be built is left out and told to [failed], the others count. */
    fun <T> build(items: Iterable<T>, failed: (Exception) -> Unit, region: (T) -> Region): List<Region> =
        items.mapNotNull {
            try {
                region(it)
            } catch (e: Exception) {
                failed(e)
                null
            }
        }

    /**
     * What to stop and what to start so that [wanted] is monitored instead of [monitored]. A name that keeps its
     * identifiers is in neither.
     */
    fun changes(monitored: List<Region>, wanted: List<Region>): Pair<List<Region>, List<Region>> {
        fun byName(regions: List<Region>) = regions.groupBy({ it.uniqueId }, { listOf(it.id1, it.id2, it.id3) })
            .mapValues { it.value.toSet() }
        val old = byName(monitored)
        val new = byName(wanted)
        return monitored.filter { old[it.uniqueId] != new[it.uniqueId] } to
            wanted.filter { old[it.uniqueId] != new[it.uniqueId] }
    }
}
