package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.ui.device.DeviceKey
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.KeySource
import nl.hnogames.domoticz.ui.device.detail.DetailFixtures as F
import org.junit.Assert.assertEquals
import org.junit.Test

class DetailObserversTest {
    private val a = F.toggle(3)
    private val b = F.toggle(4)
    private val keyA = a.key
    private val keyB = b.key

    private fun models(vararg m: DeviceUiModel) = m.associateBy { it.key }

    private class Log {
        val seen = ArrayList<DetailLookup>()
        val observer: (DetailLookup) -> Unit = { seen.add(it) }
    }

    @Test
    fun notifiesOnlyObservedKey() {
        val observers = DetailObservers()
        observers.setData(models(a, b))
        val onA = Log()
        val onB = Log()
        observers.observe(keyA, onA.observer)
        observers.observe(keyB, onB.observer)
        val changed = a.copy(name = "changed")
        observers.notifyChanged(keyA, changed)
        assertEquals(listOf<DetailLookup>(DetailLookup.Found(changed)), onA.seen)
        assertEquals(emptyList<DetailLookup>(), onB.seen)
        // the same key from the other source is another device
        observers.notifyChanged(DeviceKey(KeySource.SCENE, keyA.idx), changed)
        assertEquals(1, onA.seen.size)
    }

    @Test
    fun setDataNotifiesAllAndMissingForRemoved() {
        val observers = DetailObservers()
        val onA = Log()
        val onB = Log()
        observers.observe(keyA, onA.observer)
        observers.observe(keyB, onB.observer)
        observers.setData(models(a))
        assertEquals(listOf<DetailLookup>(DetailLookup.Found(a)), onA.seen)
        assertEquals(listOf<DetailLookup>(DetailLookup.Missing), onB.seen)
        // a device that is gone from a later notify is missing too
        observers.notifyChanged(keyA, null)
        assertEquals(DetailLookup.Missing, onA.seen.last())
    }

    @Test
    fun loadingUntilFirstData() {
        val observers = DetailObservers()
        val onA = Log()
        observers.observe(keyA, onA.observer)
        assertEquals(DetailLookup.Loading, observers.lookup(a))
        assertEquals(DetailLookup.Loading, observers.lookup(null))
        observers.notifyChanged(keyA, a)
        assertEquals(listOf<DetailLookup>(DetailLookup.Loading), onA.seen)
        observers.setData(models(a))
        assertEquals(DetailLookup.Found(a), observers.lookup(a))
        assertEquals(DetailLookup.Missing, observers.lookup(null))
        // a rebuilt page is loading again
        observers.reset()
        assertEquals(DetailLookup.Loading, onA.seen.last())
        assertEquals(DetailLookup.Loading, observers.lookup(a))
    }

    @Test
    fun removedObserverIsSilent() {
        val observers = DetailObservers()
        observers.setData(models(a))
        val onA = Log()
        val sub = observers.observe(keyA, onA.observer)
        sub.cancel()
        sub.cancel()
        observers.notifyChanged(keyA, a)
        observers.setData(models(a))
        observers.reset()
        assertEquals(emptyList<DetailLookup>(), onA.seen)
    }

    @Test
    fun anObserverMayCancelWhileBeingCalled() {
        val observers = DetailObservers()
        observers.setData(models(a))
        val later = Log()
        lateinit var first: DetailObservers.Subscription
        var second: DetailObservers.Subscription? = null
        first = observers.observe(keyA) { first.cancel(); second?.cancel() }
        second = observers.observe(keyA, later.observer)
        observers.notifyChanged(keyA, a)
        assertEquals(emptyList<DetailLookup>(), later.seen)
    }
}
