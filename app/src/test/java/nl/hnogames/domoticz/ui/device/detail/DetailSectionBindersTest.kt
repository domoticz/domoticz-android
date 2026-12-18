package nl.hnogames.domoticz.ui.device.detail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailSectionBindersTest {
    @Test
    fun theSheetDrawsEverySection() {
        for (section in listOf(
            DetailSection.HEADER, DetailSection.CONTROLS, DetailSection.CAMERA, DetailSection.LOG,
            DetailSection.TIMERS, DetailSection.NOTIFICATIONS,
            DetailSection.LEVEL_SLIDER, DetailSection.SETPOINT, DetailSection.MODE, DetailSection.FOLLOW_SCHEDULE,
            DetailSection.RANGE, DetailSection.VALUES, DetailSection.GRAPH
        )) assertNotNull("$section", DetailSectionBinders.forSection(section))
    }

    @Test
    fun everySectionHasABinder() {
        for (section in DetailSection.entries) assertNotNull("$section", DetailSectionBinders.forSection(section))
    }

    @Test
    fun everySectionTheSheetCanShowHasABinder() {
        for (model in DetailFixtures.all()) for (section in DetailSections.of(model).sections) {
            assertNotNull("${model.family} $section", DetailSectionBinders.forSection(section))
        }
    }

    @Test
    fun theRowsHaveTheirOwnBinderAndABinderIsTheSameEachTime() {
        val rows = listOf(DetailSection.LOG, DetailSection.TIMERS, DetailSection.NOTIFICATIONS)
        for (a in rows) {
            assertSame("$a", DetailSectionBinders.forSection(a), DetailSectionBinders.forSection(a))
            for (b in rows) if (a != b) assertNotSame("$a $b", DetailSectionBinders.forSection(a), DetailSectionBinders.forSection(b))
        }
    }

    @Test
    fun theSideSheetStartsAtSixHundredDp() {
        assertFalse(DeviceDetailSheet.useSideSheet(0))
        assertFalse(DeviceDetailSheet.useSideSheet(599))
        assertTrue(DeviceDetailSheet.useSideSheet(600))
        assertTrue(DeviceDetailSheet.useSideSheet(1024))
        assertEquals(600, DeviceDetailSheet.SIDE_SHEET_MIN_WIDTH_DP)
    }

    @Test
    fun theSideSheetWidthIsAShareOfTheWindowBetween400And560Dp() {
        assertEquals(400, DeviceDetailSheet.sideSheetWidthDp(600))
        assertEquals(405, DeviceDetailSheet.sideSheetWidthDp(900))
        assertEquals(460, DeviceDetailSheet.sideSheetWidthDp(1024))
        assertEquals(560, DeviceDetailSheet.sideSheetWidthDp(1600))
    }
}
