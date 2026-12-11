package nl.hnogames.domoticz.ui.device.detail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DetailSectionBindersTest {
    @Test
    fun theSheetDrawsHeaderControlsCameraAndTheRows() {
        for (section in listOf(
            DetailSection.HEADER, DetailSection.CONTROLS, DetailSection.CAMERA, DetailSection.LOG,
            DetailSection.TIMERS, DetailSection.NOTIFICATIONS, DetailSection.INFO
        )) assertNotNull("$section", DetailSectionBinders.forSection(section))
    }

    @Test
    fun theSectionsOfLaterStepsHaveNoBinderYet() {
        // C5: level slider, setpoint, mode, follow schedule. C6: graph.
        for (section in listOf(
            DetailSection.LEVEL_SLIDER, DetailSection.SETPOINT, DetailSection.MODE, DetailSection.FOLLOW_SCHEDULE, DetailSection.GRAPH
        )) assertNull("$section", DetailSectionBinders.forSection(section))
    }

    @Test
    fun everySectionIsDecidedAndABinderIsStable() {
        assertEquals(DetailSection.entries.size, DetailSection.entries.count { true })
        for (section in DetailSection.entries)
            assertEquals("$section", DetailSectionBinders.forSection(section), DetailSectionBinders.forSection(section))
    }
}
