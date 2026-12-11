package nl.hnogames.domoticz.ui.device.detail

import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceDetailSheetTest {
    @Test
    fun expandedSheetStopsWhereItsBottomMeetsTheScreenBottom() {
        assertEquals(400, DeviceDetailSheet.expandedOffset(1000, 600))
        assertEquals(0, DeviceDetailSheet.expandedOffset(1000, 1000))
        assertEquals(0, DeviceDetailSheet.expandedOffset(1000, 1200))
    }
}
