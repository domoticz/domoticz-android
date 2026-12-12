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
    fun aZeroVIsMissingDataInTheLongRangesWithoutFallingBackToTheTariffs() {
        assertNull(GraphFieldChoice.usage("month", "0", "1.2", "0.8"))
        assertNull(GraphFieldChoice.usage("week", "0", null, null))
        assertEquals(0f, GraphFieldChoice.usage("day", "0", "1.2", "0.8")!!, 0f)
        assertNull(GraphFieldChoice.delivery("year", "0", "1", "1"))
    }

    @Test
    fun aZeroTariffSumIsDroppedOutsideTheDay() {
        assertNull(GraphFieldChoice.delivery("month", null, "0", "0"))
        assertNull(GraphFieldChoice.delivery("month", " ", "0", "0"))
        assertNull(GraphFieldChoice.usage("year", null, "0", "0"))
        assertEquals(1f, GraphFieldChoice.delivery("month", null, "0", "1")!!, 0f)
    }

    @Test
    fun aBlankVFallsBackToTheTariffSum() {
        assertEquals(2.0f, GraphFieldChoice.usage("month", null, "1.2", "0.8")!!, 0.0001f)
        assertEquals(2.0f, GraphFieldChoice.usage("month", "", "1.2", "0.8")!!, 0.0001f)
    }

    @Test
    fun v2IsASecondLineOnlyNextToV() {
        assertTrue(GraphFieldChoice.plotsSecondValue("month", "1", "2", "3"))
        assertTrue(GraphFieldChoice.plotsSecondValue("month", "0", null, "3"))
        assertTrue(GraphFieldChoice.plotsSecondValue("month", null, null, null))
        assertTrue(GraphFieldChoice.plotsSecondValue("day", null, "2", "3"))
        assertFalse(GraphFieldChoice.plotsSecondValue("month", null, "2", "3"))
    }

    @Test
    fun aRowWithOnlyV2IsTheTotalNotAlsoASecondLine() {
        assertEquals(3f, GraphFieldChoice.usage("month", null, null, "3")!!, 0f)
        assertFalse(GraphFieldChoice.plotsSecondValue("month", null, null, "3"))
    }

    @Test
    fun theCounterNeedsAValueLineToShareTheChartBeforeItMovesRight() {
        assertTrue(GraphFieldChoice.counterOnRightAxis("month", true, true, false))
        assertTrue(GraphFieldChoice.counterOnRightAxis("year", true, false, true))
        assertFalse(GraphFieldChoice.counterOnRightAxis("month", true, false, false))
        assertFalse(GraphFieldChoice.counterOnRightAxis("month", false, true, true))
        assertFalse(GraphFieldChoice.counterOnRightAxis("day", true, true, true))
    }

    @Test
    fun theKwhTotalMovesToTheRightAxisOutsideTheDay() {
        assertFalse(GraphFieldChoice.counterOnRightAxis("day"))
        assertTrue(GraphFieldChoice.counterOnRightAxis("week"))
        assertTrue(GraphFieldChoice.counterOnRightAxis("month"))
        assertTrue(GraphFieldChoice.counterOnRightAxis("year"))
    }
}
