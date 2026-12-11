package nl.hnogames.domoticz.ui.device.card

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TilePackingTest {
    private fun pack(spans: IntArray, n: Int, ad: Int = -1, shown: Boolean = true, sort: Boolean = false) =
        TilePacking.pack(spans, n, ad, shown, sort)

    /** No row but none has a gap: every row is exactly [n] wide. */
    private fun assertNoGaps(result: IntArray, n: Int, hiddenAd: Int = -1) {
        var used = 0
        for (i in result.indices) {
            if (i == hiddenAd) {
                assertEquals("a hidden ad starts a row", 0, used)
                assertEquals(n, result[i])
                continue
            }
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

    @Test fun adShownIsATileOfOne() {
        val result = pack(intArrayOf(1, 0, 1, 1), 2, ad = 1, shown = true)
        assertArrayEquals(intArrayOf(1, 1, 1, 1), result)
        assertNoGaps(result, 2)
        val wide = pack(intArrayOf(1, 0, 1, 1, 1, 1), 4, ad = 1, shown = true)
        assertArrayEquals(intArrayOf(1, 1, 1, 1, 1, 3), wide)
        assertNoGaps(wide, 4)
    }

    @Test fun adHiddenGetsARowOfItsOwnAndClosesTheRowBefore() {
        val result = pack(intArrayOf(1, 0, 1, 1), 2, ad = 1, shown = false)
        assertArrayEquals(intArrayOf(2, 2, 1, 1), result)
        assertNoGaps(result, 2, hiddenAd = 1)
    }

    @Test fun adHiddenAfterAFullRowWidensNothingBefore() = assertArrayEquals(intArrayOf(1, 1, 2, 2), pack(intArrayOf(1, 1, 1, 1), 2, ad = 2, shown = false))

    @Test fun adHiddenAtTheStart() = assertArrayEquals(intArrayOf(3, 1, 2), pack(intArrayOf(0, 1, 1), 3, ad = 0, shown = false))

    @Test fun adIndexOutsideTheListIsNoAd() {
        val spans = intArrayOf(1, 1, 1)
        val expected = pack(spans, 2)
        for (ad in listOf(-1, 3, 4, 100)) {
            for (shown in listOf(true, false)) assertArrayEquals("ad $ad shown $shown", expected, pack(spans, 2, ad, shown))
        }
    }

    @Test fun sortModeKeepsTheWideTilesAndTheSamePacking() {
        val spans = intArrayOf(2, 1, 2)
        assertArrayEquals(intArrayOf(2, 1, 3), pack(spans, 3, sort = true))
        assertArrayEquals(pack(spans, 3), pack(spans, 3, sort = true))
        assertArrayEquals(pack(intArrayOf(1, 0, 1), 2, ad = 1, shown = false), pack(intArrayOf(1, 0, 1), 2, ad = 1, shown = false, sort = true))
    }

    @Test fun spansAreClamped() = assertArrayEquals(intArrayOf(2, 2, 2), pack(intArrayOf(5, 2, 1), 2))

    @Test fun clampedToAtLeastOne() = assertArrayEquals(intArrayOf(1, 1), pack(intArrayOf(0, -3), 2))

    @Test fun empty() = assertArrayEquals(intArrayOf(), pack(intArrayOf(), 2))
}
