package nl.hnogames.domoticz.ui.device.detail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailSectionBindersTest {
    /** Sections that have no binder yet (the graph is step C6). */
    private val pending = setOf(
        DetailSection.LEVEL_SLIDER, DetailSection.SETPOINT, DetailSection.MODE, DetailSection.FOLLOW_SCHEDULE, DetailSection.GRAPH
    )

    @Test
    fun theSheetDrawsHeaderControlsCameraAndTheRows() {
        for (section in listOf(
            DetailSection.HEADER, DetailSection.CONTROLS, DetailSection.CAMERA, DetailSection.LOG,
            DetailSection.TIMERS, DetailSection.NOTIFICATIONS, DetailSection.INFO
        )) assertNotNull("$section", DetailSectionBinders.forSection(section))
    }

    @Test
    fun theSectionsOfLaterStepsHaveNoBinderYet() {
        for (section in pending) assertNull("$section", DetailSectionBinders.forSection(section))
    }

    @Test
    fun everySectionTheSheetCanShowHasABinderExceptThePendingOnes() {
        for (model in DetailFixtures.all()) for (section in DetailSections.of(model).sections) {
            if (section !in pending) assertNotNull("${model.family} $section", DetailSectionBinders.forSection(section))
        }
    }

    @Test
    fun theRowsHaveTheirOwnBinderAndABinderIsTheSameEachTime() {
        val rows = listOf(DetailSection.LOG, DetailSection.TIMERS, DetailSection.NOTIFICATIONS, DetailSection.INFO)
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
}
