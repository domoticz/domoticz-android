package nl.hnogames.domoticz.ui.filterbar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChipBarModelTest {
    @Test
    fun orderIsSunFiltersRooms() {
        val m = ChipBarModel(FilterSet.DEVICE)
        val items = m.items(sunVisible = true, roomCount = 2)
        assertEquals(
            listOf(
                BarItem.Sun,
                BarItem.Filter(FilterKey.DEVICE_ALL, true),
                BarItem.Filter(FilterKey.DEVICE_ON, false),
                BarItem.Filter(FilterKey.DEVICE_OFF, false),
                BarItem.Filter(FilterKey.DEVICE_STATIC, false),
                BarItem.Room(0),
                BarItem.Room(1),
            ),
            items
        )
    }

    @Test
    fun noSunNoRooms() {
        val items = ChipBarModel(FilterSet.LOG).items(false, 0)
        assertEquals(4, items.size)
        assertTrue(items.all { it is BarItem.Filter })
    }

    @Test
    fun noFiltersOnlyRoomsAndSun() {
        val m = ChipBarModel(FilterSet.NONE)
        assertEquals(listOf(BarItem.Sun, BarItem.Room(0)), m.items(true, 1))
        assertEquals("", m.labelFor { "x" })
        assertNull(m.selected)
    }

    @Test
    fun nonAllFilterHidesSun() {
        val m = ChipBarModel(FilterSet.DEVICE, FilterKey.DEVICE_OFF)
        assertFalse(m.sunAllowed())
        assertFalse(m.items(true, 0).contains(BarItem.Sun))
        m.select(FilterKey.DEVICE_ALL)
        assertTrue(m.items(true, 0).contains(BarItem.Sun))
    }

    @Test
    fun selectReportsChangedPositions() {
        val m = ChipBarModel(FilterSet.DEVICE)
        assertEquals(listOf(0, 2), m.select(FilterKey.DEVICE_OFF))
        assertEquals(FilterKey.DEVICE_OFF, m.selected)
        assertEquals(listOf(1, 2), m.select(FilterKey.DEVICE_ON))
    }

    @Test
    fun reselectAndForeignKeyAreNoOps() {
        val m = ChipBarModel(FilterSet.DEVICE)
        assertEquals(emptyList<Int>(), m.select(FilterKey.DEVICE_ALL))
        assertEquals(emptyList<Int>(), m.select(FilterKey.LOG_ERROR))
        assertEquals(FilterKey.DEVICE_ALL, m.selected)
    }

    @Test
    fun labelOfSelected() {
        val m = ChipBarModel(FilterSet.LOG, FilterKey.LOG_ERROR)
        assertEquals("L" + FilterKey.LOG_ERROR.label, m.labelFor { "L$it" })
    }

    @Test
    fun fromKeyFallsBackToAll() {
        assertEquals(FilterKey.DEVICE_ALL, FilterKey.fromKey(null, FilterSet.DEVICE))
        assertEquals(FilterKey.DEVICE_ALL, FilterKey.fromKey("nope", FilterSet.DEVICE))
        assertEquals(FilterKey.LOG_ALL, FilterKey.fromKey("DEVICE_ON", FilterSet.LOG))
        assertEquals(FilterKey.LOG_STATUS, FilterKey.fromKey("LOG_STATUS", FilterSet.LOG))
        assertNull(FilterKey.fromKey("DEVICE_ON", FilterSet.NONE))
    }

    @Test
    fun initialSelectionFromOtherSetFallsBackToAll() {
        assertEquals(FilterKey.DEVICE_ALL, ChipBarModel(FilterSet.DEVICE, FilterKey.LOG_ERROR).selected)
    }
}
