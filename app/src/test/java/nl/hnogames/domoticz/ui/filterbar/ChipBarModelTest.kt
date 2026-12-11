package nl.hnogames.domoticz.ui.filterbar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChipBarModelTest {
    @Test
    fun filterKeysInDisplayOrder() {
        val m = ChipBarModel(FilterSet.DEVICE)
        assertEquals(
            listOf(FilterKey.DEVICE_ALL, FilterKey.DEVICE_ON, FilterKey.DEVICE_OFF, FilterKey.DEVICE_STATIC),
            m.keys
        )
        assertEquals(FilterKey.DEVICE_ALL, m.selected)
    }

    @Test
    fun noFiltersMeansNoSelectionAndSunAllowed() {
        val m = ChipBarModel(FilterSet.NONE)
        assertTrue(m.keys.isEmpty())
        assertNull(m.selected)
        assertTrue(m.sunAllowed())
    }

    @Test
    fun nonAllFilterHidesSun() {
        val m = ChipBarModel(FilterSet.DEVICE, FilterKey.DEVICE_OFF)
        assertFalse(m.sunAllowed())
        m.select(FilterKey.DEVICE_ALL)
        assertTrue(m.sunAllowed())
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

    @Test
    fun scrollIsSavedRelativeToTheSunChip() {
        assertEquals(BarScroll(5, -7), BarScroll.save(6, -7, sunCount = 1))
        assertEquals(BarScroll(5, -7), BarScroll.save(5, -7, sunCount = 0))
    }

    @Test
    fun scrollRestoreShiftsByTheCurrentSunChip() {
        val saved = BarScroll(5, -7)
        assertEquals(BarScroll(6, -7), saved.restore(1))
        assertEquals(BarScroll(5, -7), saved.restore(0))
    }

    @Test
    fun scrollSavedOnTheSunChipRestoresToTheStart() {
        val saved = BarScroll.save(0, 12, sunCount = 1)
        assertEquals(BarScroll(-1, 12), saved)
        assertEquals(BarScroll(0, 12), saved.restore(1))
        assertEquals(BarScroll(0, 0), saved.restore(0))
    }

    @Test
    fun scrollRoundTripSurvivesTheSunChipAppearing() {
        val saved = BarScroll.save(3, -20, sunCount = 0)
        assertEquals(BarScroll(4, -20), saved.restore(1))
        assertEquals(saved, BarScroll.save(4, -20, 1))
    }

    @Test
    fun anUnscrolledBarRestoresToTheStartWhenTheSunChipLoadsLater() {
        val saved = BarScroll.save(0, 0, sunCount = 0)
        assertEquals(BarScroll(0, 0), saved.restore(1))
        assertEquals(BarScroll(0, 0), saved.restore(0))
        assertEquals(BarScroll(0, 0), BarScroll.save(0, 0, sunCount = 1).restore(1))
    }

    @Test
    fun anUnscrolledBarWithStartPaddingSavesAsStartInLtrAndRtl() {
        // planList has paddingStart 4dp (here 12px): the first chip sits at the padding, which is offset 0
        val ltr = BarScroll.offsetFromStart(false, childLeft = 12, childRight = 112, listWidth = 400, paddingStart = 12)
        assertEquals(0, ltr)
        assertEquals(BarScroll.START, BarScroll.save(0, ltr, 0))
        val rtl = BarScroll.offsetFromStart(true, childLeft = 288, childRight = 388, listWidth = 400, paddingStart = 12)
        assertEquals(0, rtl)
        assertEquals(BarScroll.START, BarScroll.save(0, rtl, 0))
    }

    @Test
    fun aScrolledBarKeepsItsOffsetFromAfterThePadding() {
        assertEquals(-30, BarScroll.offsetFromStart(false, -18, 82, 400, 12))
        assertEquals(-30, BarScroll.offsetFromStart(true, 318, 418, 400, 12))
    }
}
