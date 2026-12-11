package nl.hnogames.domoticz.ui.device.card

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TileSpanSizeLookupTest {
    private class FakeSource(var spans: IntArray, var ad: Int = -1, var version: Long = 0) : TileSpanSource {
        var wantedCalls = 0
        override fun spanVersion() = version
        override fun wantedSpans(): IntArray {
            wantedCalls++
            return spans
        }
        override fun adPosition() = ad
    }

    private fun span(position: Int, header: Int, footer: Boolean, n: Int, packed: IntArray) =
        TileSpanSizeLookup.spanAt(position, header, footer, n, packed)

    @Test fun headerGetsTheFullRowAndItemsAreShifted() {
        val packed = intArrayOf(1, 2)
        assertEquals(3, span(0, 1, false, 3, packed))
        assertEquals(1, span(1, 1, false, 3, packed))
        assertEquals(2, span(2, 1, false, 3, packed))
    }

    @Test fun noHeaderStartsAtZero() {
        assertEquals(2, span(0, 0, false, 3, intArrayOf(2, 1)))
    }

    @Test fun adAtIndexOneWithAHeaderIsAdapterPositionTwo() {
        // adapter list [tile, ad, tile, tile] on 2 columns packs to 1 1 1 1
        val packed = TilePacking.pack(intArrayOf(1, 1, 1, 1), 2, 1)
        assertEquals(2, span(0, 1, false, 2, packed)) // header
        assertEquals(1, span(1, 1, false, 2, packed)) // tile 0
        assertEquals(1, span(2, 1, false, 2, packed)) // the ad
        assertEquals(1, span(3, 1, false, 2, packed))
    }

    @Test fun adHeldBackLeavesTheFirstTileItsWidth() {
        // ad hidden: it is not in the list, nothing stretches
        val packed = TilePacking.pack(intArrayOf(1, 1, 1), 3, -1)
        assertEquals(1, span(1, 1, false, 3, packed))
    }

    @Test fun footerGetsTheFullRow() {
        assertEquals(4, span(5, 1, true, 4, intArrayOf(1, 1)))
    }

    @Test fun positionPastTheEndIsOne() {
        assertEquals(1, span(9, 1, false, 3, intArrayOf(1, 1)))
        assertEquals(1, span(0, 0, false, 3, intArrayOf()))
    }

    @Test fun packsOnceWhileNothingChanges() {
        val source = FakeSource(intArrayOf(1, 1, 1))
        val cache = TileSpanSizeLookup.PackCache()
        val owner = Any()
        val first = cache.packed(owner, source, 3, 2)
        assertArrayEquals(intArrayOf(1, 1, 2), first)
        cache.packed(owner, source, 3, 2)
        assertEquals(1, source.wantedCalls)
        assertEquals(1, cache.packs)
    }

    @Test fun repacksOnVersionCountSpanCountOrAdapterChange() {
        val source = FakeSource(intArrayOf(1, 1, 1))
        val cache = TileSpanSizeLookup.PackCache()
        val owner = Any()
        cache.packed(owner, source, 3, 2)
        assertFalse(cache.needsRepack(owner, 0, 3, 2))
        assertTrue(cache.needsRepack(owner, 1, 3, 2))
        assertTrue(cache.needsRepack(owner, 0, 4, 2))
        assertTrue(cache.needsRepack(owner, 0, 3, 3))
        assertTrue(cache.needsRepack(Any(), 0, 3, 2))

        source.version = 1
        source.spans = intArrayOf(2, 1, 1)
        assertArrayEquals(intArrayOf(2, 1, 1), cache.packed(owner, source, 3, 2))
        assertEquals(2, cache.packs)

        source.spans = intArrayOf(1, 1, 1, 1)
        assertEquals(4, cache.packed(owner, source, 4, 2).size)
        assertEquals(3, cache.packs)

        cache.packed(owner, source, 4, 3) // span count
        assertEquals(4, cache.packs)

        cache.packed(Any(), source, 4, 3) // another adapter
        assertEquals(5, cache.packs)
    }
}
