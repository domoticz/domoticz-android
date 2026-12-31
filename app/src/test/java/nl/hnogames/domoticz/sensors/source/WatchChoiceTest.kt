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
