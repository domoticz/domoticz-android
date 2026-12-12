package nl.hnogames.domoticz.ui.device.detail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GraphFieldChoiceTest {
    @Test
    fun airQualityPlotsCo2AndFallsBackToTheAverage() {
        assertEquals("600", GraphFieldChoice.co2("600", null))
        assertEquals("550", GraphFieldChoice.co2(null, "550"))
        assertEquals("550", GraphFieldChoice.co2(" ", "550"))
        assertNull(GraphFieldChoice.co2(null, null))
    }

    @Test
    fun p1UsageAndDeliveryAreTheTariffTotalInTheLongRanges() {
        assertEquals(5f, GraphFieldChoice.usage("month", null, "2", "3")!!, 0f)
        assertEquals(5f, GraphFieldChoice.usage("year", null, "2", "3")!!, 0f)
        assertEquals(7f, GraphFieldChoice.usage("month", "7", "2", "3")!!, 0f)
        assertNull(GraphFieldChoice.usage("day", null, "2", "3"))
        assertEquals(1.5f, GraphFieldChoice.delivery("year", null, "1", "0.5")!!, 0f)
        assertEquals(4f, GraphFieldChoice.delivery("month", "4", "1", "0.5")!!, 0f)
        assertNull(GraphFieldChoice.delivery("day", null, "1", "0.5"))
        assertNull(GraphFieldChoice.delivery("month", null, null, null))
    }

    @Test
    fun v2IsASecondLineOnlyNextToV() {
        assertTrue(GraphFieldChoice.plotsSecondValue("1", "2"))
        assertTrue(GraphFieldChoice.plotsSecondValue(null, null))
        assertFalse(GraphFieldChoice.plotsSecondValue(null, "2"))
    }

    @Test
    fun theKwhTotalMovesToTheRightAxisOutsideTheDay() {
        assertFalse(GraphFieldChoice.counterOnRightAxis("day"))
        assertTrue(GraphFieldChoice.counterOnRightAxis("week"))
        assertTrue(GraphFieldChoice.counterOnRightAxis("month"))
        assertTrue(GraphFieldChoice.counterOnRightAxis("year"))
    }
}
