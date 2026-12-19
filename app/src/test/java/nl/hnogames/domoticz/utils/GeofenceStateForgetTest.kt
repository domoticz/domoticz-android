package nl.hnogames.domoticz.utils

import nl.hnogames.domoticz.utils.GeofenceStateForget.Spot
import org.junit.Assert.assertEquals
import org.junit.Test

class GeofenceStateForgetTest {
    private fun spot(id: Int, lat: Double = 52.0, lng: Double = 5.0, radius: Int = 400, enabled: Boolean = true) =
        Spot(id, lat, lng, radius, enabled)

    private val base = listOf(spot(1), spot(2, 53.0, 6.0))

    @Test fun nothingChangedForgetsNothing() = assertEquals(emptySet<Int>(), GeofenceStateForget.ids(base, base))

    @Test fun deleteForgets() = assertEquals(setOf(2), GeofenceStateForget.ids(base, listOf(spot(1))))

    @Test fun movedForgets() = assertEquals(setOf(1), GeofenceStateForget.ids(base, listOf(spot(1, lat = 52.001), base[1])))

    @Test fun radiusChangeForgets() = assertEquals(setOf(2), GeofenceStateForget.ids(base, listOf(base[0], spot(2, 53.0, 6.0, 500))))

    @Test fun renameKeepsState() {
        // a rename does not touch id, centre, radius or enabled: the spots are equal
        assertEquals(emptySet<Int>(), GeofenceStateForget.ids(base, base.toList()))
    }

    @Test fun reIdForgetsOldId() = assertEquals(setOf(1), GeofenceStateForget.ids(base, listOf(spot(7), base[1])))

    @Test fun enableToggleForgets() = assertEquals(setOf(1), GeofenceStateForget.ids(base, listOf(spot(1, enabled = false), base[1])))

    @Test fun addedPlaceForgetsNothing() = assertEquals(emptySet<Int>(), GeofenceStateForget.ids(base, base + spot(3)))
}
