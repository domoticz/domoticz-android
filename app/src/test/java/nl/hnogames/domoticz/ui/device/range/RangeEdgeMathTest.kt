package nl.hnogames.domoticz.ui.device.range

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sqrt

class RangeEdgeMathTest {
    private val d = 1e-3f
    // R 24, s 3: inset 1.5, centre radius 22.5
    private val g = EdgeGeometry(width = 200f, height = 100f, cornerRadius = 24f, stroke = 3f, side = 4f)

    @Test fun centerRadiusIsCardRadiusLessInset() = assertEquals(22.5f, RangeEdgeMath.centerRadius(g), d)

    @Test fun straightPartRunsAtHalfStroke() {
        for (x in listOf(24f, 100f, 176f)) assertEquals(1.5f, RangeEdgeMath.centerY(g, x), d)
    }

    @Test fun arcPoints() {
        // arc centre (24, 24)
        assertEquals(1.5f, RangeEdgeMath.centerY(g, 24f), d)
        assertEquals(24f, RangeEdgeMath.centerY(g, 1.5f), d)
        val mid = 24f - 22.5f * sqrt(0.5f)
        assertEquals(24f - 22.5f * sqrt(0.5f), RangeEdgeMath.centerY(g, mid), d)
    }

    @Test fun leftRightSymmetry() {
        for (x in listOf(0f, 1.5f, 5f, 12f, 20f)) {
            assertEquals(RangeEdgeMath.centerY(g, x), RangeEdgeMath.centerY(g, 200f - x), d)
        }
    }

    @Test fun normals() {
        assertEquals((PI / 2).toFloat(), RangeEdgeMath.inwardNormal(g, 100f), d)
        val xl = 24f - 22.5f * sqrt(0.5f)
        assertEquals((PI / 4).toFloat(), RangeEdgeMath.inwardNormal(g, xl), d)
        assertEquals((3 * PI / 4).toFloat(), RangeEdgeMath.inwardNormal(g, 200f - xl), d)
    }

    @Test fun sideEnd() {
        assertEquals(1.5f + 22.5f + 4f, RangeEdgeMath.sideEndY(g), d)
        assertEquals(30f - 1.5f, RangeEdgeMath.sideEndY(g.copy(height = 30f, side = 100f)), d)
    }

    @Test fun shortCardClampsRadius() {
        val s = g.copy(height = 20f)
        assertEquals(10f - 1.5f, RangeEdgeMath.centerRadius(s), d)
        assertEquals(1.5f + 8.5f + 4f, RangeEdgeMath.sideEndY(s), d)
    }

    @Test fun narrowCardClampsRadius() {
        val n = g.copy(width = 30f)
        assertEquals(15f - 1.5f, RangeEdgeMath.centerRadius(n), d)
        assertEquals(1.5f, RangeEdgeMath.centerY(n, 15f), d)
    }

    @Test fun smallCornerGivesSquareLine() {
        val sq = g.copy(cornerRadius = 1f)
        assertEquals(0f, RangeEdgeMath.centerRadius(sq), d)
        assertEquals(1.5f, RangeEdgeMath.centerY(sq, 0f), d)
        assertEquals((PI / 2).toFloat(), RangeEdgeMath.inwardNormal(sq, 0f), d)
        assertEquals(1.5f + 4f, RangeEdgeMath.sideEndY(sq), d)
    }

    @Test fun fractionsMapToTheEnds() {
        assertEquals(0f, RangeEdgeMath.xFor(0.0, 200f), d)
        assertEquals(200f, RangeEdgeMath.xFor(1.0, 200f), d)
        assertEquals(50f, RangeEdgeMath.xFor(0.25, 200f), d)
    }
}
