package nl.hnogames.domoticz.ads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class NativeAdSlotTest {
    private class Ad(val name: String) { var destroyed = false }

    private class FakeSource : NativeAdSource<Ad> {
        val pending = ArrayList<Pair<(Ad) -> Unit, () -> Unit>>()
        override fun load(onLoaded: (Ad) -> Unit, onFailed: () -> Unit) { pending.add(onLoaded to onFailed) }
        val loads get() = pending.size
        fun succeed(i: Int, ad: Ad) = pending[i].first(ad)
        fun fail(i: Int) = pending[i].second()
    }

    private var now = 0L
    private var changes = 0
    private val source = FakeSource()
    private val slot = NativeAdSlot(source, AdClock { now }, { it.destroyed = true }, { changes++ })

    @Test
    fun startsIdle_firstBindLoads() {
        assertEquals(NativeAdSlot.State.IDLE, slot.state)
        slot.onBind()
        assertEquals(NativeAdSlot.State.LOADING, slot.state)
        assertEquals(1, source.loads)
        slot.onBind()
        assertEquals(1, source.loads)
    }

    @Test
    fun loaded_isCachedAndNotifies() {
        slot.onBind()
        val ad = Ad("a")
        source.succeed(0, ad)
        assertEquals(NativeAdSlot.State.LOADED, slot.state)
        assertSame(ad, slot.ad)
        assertEquals(1, changes)
        repeat(5) { slot.onBind() }
        assertEquals(1, source.loads)
    }

    @Test
    fun failed_isNotRetriedOnBind() {
        slot.onBind()
        source.fail(0)
        assertEquals(NativeAdSlot.State.FAILED, slot.state)
        assertNull(slot.ad)
        now += NativeAdSlot.MAX_AGE_MS * 2
        slot.onBind()
        assertEquals(1, source.loads)
    }

    @Test
    fun expiredAd_reloadsOnce_andOldAdIsDestroyedWhenReplaced() {
        slot.onBind()
        val a = Ad("a")
        source.succeed(0, a)
        now += NativeAdSlot.MAX_AGE_MS
        slot.onBind()
        assertEquals(1, source.loads) // exactly 60 minutes is not older
        now += 1
        slot.onBind()
        slot.onBind()
        assertEquals(2, source.loads)
        assertSame(a, slot.ad) // old ad still shown while refreshing
        val b = Ad("b")
        source.succeed(1, b)
        assertSame(b, slot.ad)
        assertEquals(false, a.destroyed) // kept until the view has rebound
        slot.onBound()
        assertEquals(true, a.destroyed)
        assertEquals(false, b.destroyed)
    }

    @Test
    fun retiredAds_areBounded_toOne() {
        slot.onBind()
        val a = Ad("a")
        source.succeed(0, a)
        now += NativeAdSlot.MAX_AGE_MS + 1
        slot.onBind()
        val b = Ad("b")
        source.succeed(1, b) // a retired, no rebind
        now += NativeAdSlot.MAX_AGE_MS + 1
        slot.onBind()
        val c = Ad("c")
        source.succeed(2, c) // b retired, a destroyed now
        assertEquals(true, a.destroyed)
        assertEquals(false, b.destroyed)
        slot.onBound()
        assertEquals(true, b.destroyed)
        assertEquals(false, c.destroyed)
    }

    @Test
    fun destroy_releasesRetiredAdsToo() {
        slot.onBind()
        val a = Ad("a")
        source.succeed(0, a)
        now += NativeAdSlot.MAX_AGE_MS + 1
        slot.onBind()
        val b = Ad("b")
        source.succeed(1, b)
        slot.destroy()
        assertEquals(true, a.destroyed)
        assertEquals(true, b.destroyed)
    }

    @Test
    fun failedRefresh_keepsOldAd() {
        slot.onBind()
        val a = Ad("a")
        source.succeed(0, a)
        now += NativeAdSlot.MAX_AGE_MS + 1
        slot.onBind()
        source.fail(1)
        assertEquals(NativeAdSlot.State.LOADED, slot.state)
        assertSame(a, slot.ad)
        slot.onBind()
        assertEquals(2, source.loads)
    }

    @Test
    fun destroy_releasesAd_resetsAndDropsLateResults() {
        slot.onBind()
        val a = Ad("a")
        source.succeed(0, a)
        slot.destroy()
        assertEquals(true, a.destroyed)
        assertNull(slot.ad)
        assertEquals(NativeAdSlot.State.IDLE, slot.state)

        slot.onBind() // loads again after destroy
        assertEquals(2, source.loads)
        slot.destroy()
        val late = Ad("late")
        val before = changes
        source.succeed(1, late)
        assertEquals(true, late.destroyed)
        assertNull(slot.ad)
        assertEquals(before, changes)
    }
}
