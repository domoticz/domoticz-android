package nl.hnogames.domoticz.sensors.source

import nl.hnogames.domoticz.sensors.PhoneSensor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class WatchChoiceTest {
    private fun watch(id: String, app: Boolean = true, name: String = id) = FoundWatch(id, name, app)
    private fun line(chosen: String?, vararg watches: FoundWatch) =
        WatchChoice.line(chosen, WatchSearch.Found(watches.toList()))

    @Test
    fun withOneWatchThereIsNothingToChoose() {
        assertNull(line(null))
        assertNull(line(null, watch("a")))
        assertNull(line("a", watch("a")))
        assertNull(WatchChoice.line(null, null))
        assertNull(WatchChoice.line(null, WatchSearch.Looking))
        assertNull(WatchChoice.line(null, WatchSearch.Failed))
    }

    @Test
    fun withSeveralTheLineSaysWhichIsUsed() {
        assertEquals(WatchLine.Uses("b"), line(null, watch("c"), watch("a", app = false), watch("b")))
        assertEquals(WatchLine.Uses("c"), line("c", watch("c"), watch("b")))
        assertEquals(WatchLine.Uses("a"), line("a", watch("a", app = false), watch("b")))
        assertEquals(WatchLine.Unchosen, line(null, watch("a", app = false), watch("b", app = false)))
    }

    @Test
    fun aChoiceOfAWatchWhichIsNotThereCanBeReplaced() {
        assertEquals(WatchLine.Away, line("x", watch("a")))
        assertEquals(WatchLine.NoneFound, line("x"))
        assertEquals(WatchLine.Looking, WatchChoice.line("x", WatchSearch.Looking))
        assertEquals(WatchLine.Failed, WatchChoice.line("x", WatchSearch.Failed))
        assertNull(WatchChoice.selected("x", listOf(watch("a"))))
    }

    @Test
    fun equalNamesAreToldApartAndNothingIsPrinted() {
        val watches = listOf(watch("b", name = "Pixel"), watch("a", name = "Pixel"), watch("c", name = " "))
        assertEquals(mapOf("a" to "Pixel", "b" to "Pixel (2)", "c" to "Watch"), WatchChoice.names(watches, "Watch"))
        assertFalse(watches.first().toString().contains("Pixel"))
    }

    private val sensors = PhoneSensor.values().filter { it.watch }

    @Test
    fun onlyTheChosenWatchIsAsked() {
        val link = FakeWatch().apply { nodes = setOf("a", "b"); capable = setOf("a", "b") }
        RunWatch(link, { "b" }) {}.prepare(sensors)
        assertEquals("b", link.node)
    }

    private class Memory(var mine: String? = null, var last: String? = null) : WatchMemory {
        override fun chosen() = mine
        override fun lastUsed() = last
        override fun keep(node: String) {
            if (mine == null) mine = node
        }

        override fun used(node: String) {
            last = node
        }
    }

    private fun run(memory: WatchMemory, vararg connected: String): Pair<FakeWatch, RunWatch> {
        val link = FakeWatch().apply { nodes = connected.toSet(); capable = connected.toSet() }
        return link to RunWatch(link, memory) {}.apply { prepare(sensors) }
    }

    @Test
    fun theWatchUsedOfSeveralIsKeptSoNoOtherTakesOverWhenItIsGone() {
        val memory = Memory()
        val (first, state) = run(memory, "a", "b")
        assertEquals("a", first.node)
        assertNull(state.state()!!.status)
        val (second, after) = run(memory, "b")
        assertEquals(0, second.asked)
        assertEquals(WatchStatus.CHOSEN_AWAY, after.state()!!.status)
        assertNull(after.state()!!.answer)
    }

    @Test
    fun aWatchWhichJoinsDoesNotTakeOverFromTheOneInUse() {
        val memory = Memory()
        assertEquals("b", run(memory, "b").first.node)
        assertNull(memory.mine)
        assertEquals("b", run(memory, "a", "b").first.node)
        assertEquals("b", memory.mine)
    }

    @Test
    fun aSingleWatchWhichReplacesTheOldOneIsUsed() {
        val memory = Memory()
        run(memory, "a")
        assertEquals("b", run(memory, "b").first.node)
        assertNull(memory.mine)
    }

    @Test
    fun theOneUsedBeforeIsKeptAlsoWhenOnlyConnectionIsAsked() {
        val memory = Memory(last = "x")
        val link = FakeWatch().apply { nodes = setOf("a", "b") }
        val run = RunWatch(link, memory) {}
        run.prepare(listOf(PhoneSensor.WATCH_CONNECTED))
        assertEquals("x", memory.mine)
        assertEquals(false, run.state()!!.connected)
    }

    @Test
    fun onlySeveralWatchesWithoutAChoiceMakeOne() {
        val both = setOf("a", "b")
        assertNull(WatchChoice.keeps(null, "a", setOf("b"), setOf("b")))
        assertNull(WatchChoice.keeps("a", "b", both, both))
        assertNull(WatchChoice.keeps(null, null, both, emptySet()))
        assertEquals("b", WatchChoice.keeps(null, null, both, setOf("b")))
    }

    @Test
    fun whileTheChosenWatchIsAwayNoOtherIsAskedAndItIsNotConnected() {
        val link = FakeWatch().apply { nodes = setOf("a"); capable = setOf("a") }
        val run = RunWatch(link, { "x" }) {}
        run.prepare(sensors)
        assertEquals(0, link.asked)
        assertEquals(false, run.state()!!.connected)
        assertEquals(WatchStatus.CHOSEN_AWAY, run.state()!!.status)
        assertNull(run.state()!!.answer)
    }

    @Test
    fun whatARunHeardIsDroppedWhenAnotherWatchIsChosenMeanwhile() {
        var chosen: String? = null
        val kept = ArrayList<WatchState>()
        val link = FakeWatch()
        val run = RunWatch(link, { chosen }) { kept += it }
        run.prepare(sensors)
        assertEquals(1, kept.size)
        chosen = "other"
        assertNull(run.state())
        run.prepare(sensors)
        assertEquals(1, kept.size)
    }
}
