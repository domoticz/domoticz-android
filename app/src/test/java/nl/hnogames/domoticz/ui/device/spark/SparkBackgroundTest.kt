package nl.hnogames.domoticz.ui.device.spark

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SparkBackgroundTest {
    @Test
    fun bandIsTheBottom55Percent() {
        assertEquals(45f, SparkBackground.bandTop(100f), 0.001f)
        assertEquals(0f, SparkBackground.bandTop(0f), 0.001f)
    }

    @Test
    fun alphasAreAboutFortyAndTenPercent() {
        assertEquals(0.40f, SparkBackground.ALPHA_LINE / 255f, 0.01f)
        assertEquals(0.10f, SparkBackground.ALPHA_AREA / 255f, 0.01f)
    }

    @Test
    fun fadesOnlyWhenASeriesArrivesWithAnimationsOn() {
        assertTrue(SparkBackground.shouldFade(hadSeries = false, hasSeries = true, animatorsEnabled = true))
        assertFalse(SparkBackground.shouldFade(hadSeries = false, hasSeries = true, animatorsEnabled = false))
        assertFalse(SparkBackground.shouldFade(hadSeries = true, hasSeries = true, animatorsEnabled = true))
        assertFalse(SparkBackground.shouldFade(hadSeries = false, hasSeries = false, animatorsEnabled = true))
        assertFalse(SparkBackground.shouldFade(hadSeries = true, hasSeries = false, animatorsEnabled = true))
    }

    @Test
    fun withAlphaKeepsTheRgb() {
        assertEquals(0x66123456, SparkBackground.withAlpha(0xFF123456.toInt(), 0x66))
        assertEquals(0xFF123456.toInt(), SparkBackground.withAlpha(0x00123456, 300))
    }

    @Test
    fun describeAppendsTheTrendOnlyWhenThereIsOne() {
        assertEquals("Hall, rising", SparkBackground.describe("Hall", "rising")?.toString())
        assertEquals("Hall", SparkBackground.describe("Hall", null))
        assertEquals("Hall", SparkBackground.describe("Hall", ""))
        assertNull(SparkBackground.describe(null, "rising"))
    }
}
