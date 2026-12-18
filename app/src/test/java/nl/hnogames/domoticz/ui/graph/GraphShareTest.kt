package nl.hnogames.domoticz.ui.graph

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GraphShareTest {
    @Test
    fun fileNameIsSafe() {
        assertEquals("graph_12_day.png", GraphShare.fileName(12, "DAY"))
        assertEquals("graph_12_2026-03-01t2026-03-09.png", GraphShare.fileName(12, "2026-03-01T2026-03-09"))
        assertEquals("graph_7.png", GraphShare.fileName(7, null))
        assertEquals("graph_7.png", GraphShare.fileName(7, "../.."))
        assertEquals("graph_7_a-b.png", GraphShare.fileName(7, "a/../b"))
        assertTrue(GraphShare.fileName(7, "x".repeat(200)).length < 50)
    }

    @Test
    fun compareFileNameIsSafe() {
        assertEquals("graph_compare_week.png", GraphShare.compareFileName("WEEK"))
        assertEquals("graph_compare_2026-03-01t2026-03-09.png", GraphShare.compareFileName("2026-03-01T2026-03-09"))
        assertEquals("graph_compare.png", GraphShare.compareFileName(null))
        assertEquals("graph_compare.png", GraphShare.compareFileName("../.."))
        assertTrue(GraphShare.staleImages(listOf("graph_compare_day.png", "graph_3_day.png"), "graph_compare_day.png") == listOf("graph_3_day.png"))
    }

    @Test
    fun chartSizeKeepsAMinimumAspect() {
        assertEquals(1080 to 1800, GraphShare.chartSize(1080, 1800))
        assertEquals(1000 to 563, GraphShare.chartSize(1000, 200))
        assertEquals(1 to 1, GraphShare.chartSize(0, 0))
    }

    @Test
    fun fitScalesTheLongerSideDown() {
        val small = GraphShare.fit(1080f, 1900f)
        assertEquals(1080, small.width)
        assertEquals(1900, small.height)
        assertEquals(1f, small.scale, 0f)
        val big = GraphShare.fit(3000f, 4096f)
        assertEquals(2048, big.height)
        assertEquals(1500, big.width)
        assertEquals(0.5f, big.scale, 0f)
        val wide = GraphShare.fit(4096f, 1000f)
        assertEquals(2048, wide.width)
        assertEquals(500, wide.height)
    }

    @Test
    fun legendRowsWrapInOrder() {
        assertTrue(GraphShare.legendRows(emptyList(), 100f, 10f).isEmpty())
        assertEquals(listOf(listOf(0, 1), listOf(2)), GraphShare.legendRows(listOf(40f, 40f, 40f), 100f, 10f))
        // exactly full row
        assertEquals(listOf(listOf(0, 1, 2)), GraphShare.legendRows(listOf(30f, 30f, 30f), 110f, 10f))
        // an entry wider than the row stands alone
        assertEquals(listOf(listOf(0), listOf(1), listOf(2)), GraphShare.legendRows(listOf(30f, 200f, 30f), 100f, 10f))
    }

    @Test
    fun staleImagesOnlyGraphPngsExceptKept() {
        val names = listOf("graph_1.png", "graph_2_day.png", "other.png", "graph_3.tmp", "graph_2_week.png")
        assertEquals(listOf("graph_1.png", "graph_2_week.png"), GraphShare.staleImages(names, "graph_2_day.png"))
        assertEquals(emptyList<String>(), GraphShare.staleImages(emptyList(), "graph_1.png"))
    }
}
