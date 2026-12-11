package nl.hnogames.domoticz.ui.device.card

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class TilePackingTest {
    private fun pack(spans: IntArray, n: Int, ad: Int = -1, shown: Boolean = true, sort: Boolean = false) =
        TilePacking.pack(spans, n, ad, shown, sort)

    @Test fun allOnesUnchanged() = assertArrayEquals(intArrayOf(1, 1, 1, 1, 1), pack(intArrayOf(1, 1, 1, 1, 1), 2))

    @Test fun oneThenTwoOnTwoColumns() = assertArrayEquals(intArrayOf(2, 2), pack(intArrayOf(1, 2), 2))

    @Test fun oneOneTwoOnThreeColumns() = assertArrayEquals(intArrayOf(1, 2, 2), pack(intArrayOf(1, 1, 2), 3))

    @Test fun lastRowIsNotWidened() = assertArrayEquals(intArrayOf(1, 1, 1), pack(intArrayOf(1, 1, 1), 2))

    @Test fun adShownWidensPreviousRow() = assertArrayEquals(intArrayOf(2, 2, 1, 1), pack(intArrayOf(1, 0, 1, 1), 2, ad = 1))

    @Test fun adHiddenPacksTheSame() = assertArrayEquals(intArrayOf(2, 2, 1, 1), pack(intArrayOf(1, 0, 1, 1), 2, ad = 1, shown = false))

    @Test fun adAfterFullRowWidensNothing() = assertArrayEquals(intArrayOf(1, 1, 2, 1), pack(intArrayOf(1, 1, 1, 1), 2, ad = 2))

    @Test fun adAtStart() = assertArrayEquals(intArrayOf(3, 1, 1), pack(intArrayOf(0, 1, 1), 3, ad = 0))

    @Test fun sortModeIsAllOnesAndFullWidthAd() = assertArrayEquals(intArrayOf(1, 3, 1), pack(intArrayOf(2, 1, 2), 3, ad = 1, sort = true))

    @Test fun spansAreClamped() = assertArrayEquals(intArrayOf(2, 2, 1), pack(intArrayOf(5, 2, 1), 2))

    @Test fun clampedToAtLeastOne() = assertArrayEquals(intArrayOf(1, 1), pack(intArrayOf(0, -3), 2))

    @Test fun empty() = assertArrayEquals(intArrayOf(), pack(intArrayOf(), 2))
}
