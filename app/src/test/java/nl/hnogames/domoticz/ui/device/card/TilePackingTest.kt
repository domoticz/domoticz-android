package nl.hnogames.domoticz.ui.device.card

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TilePackingTest {
    private fun pack(spans: IntArray, n: Int, ad: Int = -1) = TilePacking.pack(spans, n, ad)

    /** No row has a gap: every row is exactly [n] wide. */
    private fun assertNoGaps(result: IntArray, n: Int) {
        var used = 0
        for (i in result.indices) {
            used += result[i]
            assertTrue("row overflows at $i", used <= n)
            if (used == n) used = 0
        }
        assertEquals("the last row is full", 0, used)
    }

    @Test fun requiresAPositiveSpanCount() {
        for (n in listOf(0, -1)) {
            try {
                pack(intArrayOf(1), n)
                fail("spanCount $n")
            } catch (expected: IllegalArgumentException) {
            }
        }
    }

    @Test fun oneColumnIsAllOnes() = assertArrayEquals(intArrayOf(1, 1, 1), pack(intArrayOf(1, 2, 2), 1))

    @Test fun fullRowsStayAsTheyAre() = assertArrayEquals(intArrayOf(1, 1, 1, 1), pack(intArrayOf(1, 1, 1, 1), 2))

    @Test fun oneThenTwoOnTwoColumns() = assertArrayEquals(intArrayOf(2, 2), pack(intArrayOf(1, 2), 2))

    @Test fun oneOneTwoOnThreeColumns() = assertArrayEquals(intArrayOf(1, 2, 3), pack(intArrayOf(1, 1, 2), 3))

    @Test fun theLastRowIsFilledToo() = assertArrayEquals(intArrayOf(1, 1, 2), pack(intArrayOf(1, 1, 1), 2))

    @Test fun wideningByMoreThanOne() {
        assertArrayEquals(intArrayOf(1, 1, 1, 1, 4), pack(intArrayOf(1, 1, 1, 1, 1), 4))
        assertArrayEquals(intArrayOf(2, 2, 2, 6), pack(intArrayOf(2, 2, 2, 1), 6))
        assertArrayEquals(intArrayOf(4), pack(intArrayOf(1), 4))
    }

    @Test fun everyShortRowGetsFilled() {
        val result = pack(intArrayOf(1, 1, 2, 1, 2, 2, 1), 4)
        assertArrayEquals(intArrayOf(1, 1, 2, 1, 3, 2, 2), result)
        assertNoGaps(result, 4)
    }

    @Test fun theAdIsATileOfOne() {
        val result = pack(intArrayOf(1, 0, 1, 1), 2, ad = 1)
        assertArrayEquals(intArrayOf(1, 1, 1, 1), result)
        assertNoGaps(result, 2)
        val wide = pack(intArrayOf(1, 0, 1, 1, 1, 1), 4, ad = 1)
        assertArrayEquals(intArrayOf(1, 1, 1, 1, 1, 3), wide)
        assertNoGaps(wide, 4)
    }

    @Test fun theAdIgnoresItsWantedSpan() = assertArrayEquals(intArrayOf(1, 1, 1), pack(intArrayOf(1, 3, 1), 3, ad = 1))

    @Test fun withoutTheAdTheFirstTileKeepsItsWidth() {
        // the adapter holds a hidden ad back: tile 0 stays one cell wide next to tile 1
        assertArrayEquals(intArrayOf(1, 1, 1), pack(intArrayOf(1, 1, 1), 3))
        assertArrayEquals(intArrayOf(1, 1, 1), pack(intArrayOf(1, 1, 1), 3, ad = -1))
    }

    @Test fun adIndexOutsideTheListIsNoAd() {
        val spans = intArrayOf(1, 1, 1)
        val expected = pack(spans, 2)
        for (ad in listOf(-1, 3, 4, 100)) assertArrayEquals("ad $ad", expected, pack(spans, 2, ad))
    }

    @Test fun spansAreClamped() = assertArrayEquals(intArrayOf(2, 2, 2), pack(intArrayOf(5, 2, 1), 2))

    @Test fun clampedToAtLeastOne() = assertArrayEquals(intArrayOf(1, 1), pack(intArrayOf(0, -3), 2))

    @Test fun empty() = assertArrayEquals(intArrayOf(), pack(intArrayOf(), 2))
}
