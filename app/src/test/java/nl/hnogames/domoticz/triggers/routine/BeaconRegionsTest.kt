package nl.hnogames.domoticz.triggers.routine

import org.junit.Assert.assertEquals
import org.junit.Test

class BeaconRegionsTest {
    private val uuid = "2f234454-cf6d-4a0f-adf2-f4911ba9ffa6"
    private val other = "3f234454-cf6d-4a0f-adf2-f4911ba9ffa6"

    private fun region(name: String, id: String = uuid, minor: Int = 1) = BeaconRegions.region(name, id, 1, minor)

    private fun names(changes: Pair<List<org.altbeacon.beacon.Region>, List<org.altbeacon.beacon.Region>>) =
        changes.first.map { it.uniqueId } to changes.second.map { it.uniqueId }

    @Test fun oneBadUuidLeavesTheOthersMonitored() {
        var failed = 0
        val built = BeaconRegions.build(listOf("Hall" to uuid, "Bad" to "not a uuid", "Door" to other), { failed++ }) {
            region(it.first, it.second)
        }
        assertEquals(listOf("Hall", "Door"), built.map { it.uniqueId })
        assertEquals(1, failed)
    }

    @Test fun anUnchangedRegionIsNeitherStoppedNorStarted() {
        val monitored = listOf(region("Hall"), region("Door"), region("Gone"))
        val wanted = listOf(region("Door"), region("Hall", other), region("New"))
        assertEquals(listOf("Hall", "Gone") to listOf("Hall", "New"), names(BeaconRegions.changes(monitored, wanted)))
    }

    @Test fun theSameRegionsChangeNothing() {
        val monitored = listOf(region("Hall"), region("Door", minor = 2))
        assertEquals(
            emptyList<String>() to emptyList<String>(),
            names(BeaconRegions.changes(monitored, listOf(region("Door", minor = 2), region("Hall")))),
        )
    }
}
