package nl.hnogames.domoticz.ui.device.color

import nl.hnogames.domoticz.ui.device.card.DebounceScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorLightControllerTest {
    private class Fake : DebounceScheduler {
        var now = 0L
        private class Entry(val at: Long, val task: Runnable)

        private val queue = mutableListOf<Entry>()
        override fun schedule(delayMs: Long, task: Runnable) {
            queue += Entry(now + delayMs, task)
        }

        override fun cancel(task: Runnable) {
            queue.removeAll { it.task === task }
        }

        fun advance(ms: Long) {
            val end = now + ms
            while (true) {
                val next = queue.filter { it.at <= end }.minByOrNull { it.at } ?: break
                queue.remove(next)
                now = maxOf(now, next.at)
                next.task.run()
            }
            now = end
        }
    }

    private class Sent(val value: ColorValue, val final: Boolean, val outcome: ColorOutcome?)

    private val fake = Fake()
    private val sent = mutableListOf<Sent>()
    private val events = mutableListOf<ColorEvent>()
    private var refreshed = 0
    private var shown = true

    private fun controller(protectedDevice: Boolean = false) =
        ColorLightController(protectedDevice, { fake.now }, fake, { shown }) { events += it }.also {
            it.sender = object : ColorSender {
                override fun send(value: ColorValue, final: Boolean, outcome: ColorOutcome?) {
                    sent += Sent(value, final, outcome)
                }

                override fun refresh() {
                    refreshed++
                }
            }
        }

    @Test
    fun liveValueGoesOutAfterThePause() {
        val c = controller()
        c.onKelvin(30)
        fake.advance(699)
        assertTrue(sent.isEmpty())
        fake.advance(1)
        assertEquals(listOf(ColorValue.Kelvin(30) to false), sent.map { it.value to it.final })
    }

    @Test
    fun releaseSendsTheFinalValueOnce() {
        val c = controller()
        c.onRgb(0xFF112233.toInt())
        c.release()
        c.release()
        c.finish()
        assertEquals(listOf(ColorValue.Rgb(0xFF112233.toInt()) to true), sent.map { it.value to it.final })
    }

    @Test
    fun dismissSendsTheLastValueOnce() {
        val c = controller()
        c.onKelvin(10)
        c.finish()
        assertEquals(listOf(ColorValue.Kelvin(10) to true), sent.map { it.value to it.final })
    }

    @Test
    fun protectedDeviceSendsNothingLive() {
        val c = controller(protectedDevice = true)
        c.onKelvin(10)
        fake.advance(5000)
        c.release()
        assertTrue(sent.isEmpty())
        c.finish()
        assertEquals(listOf(ColorValue.Kelvin(10) to true), sent.map { it.value to it.final })
    }

    @Test
    fun liveValuesOnlyRefreshOnDismiss() {
        val c = controller()
        c.onKelvin(10)
        fake.advance(700)
        c.finish()
        assertEquals(1, refreshed)
    }

    @Test
    fun eventFiresPerFinalWithItsColor() {
        val c = controller()
        c.onRgb(0xFF102030.toInt())
        c.release()
        sent.last().outcome!!.onResult(true, "")
        c.onKelvin(5)
        c.release()
        sent.last().outcome!!.onResult(true, "")
        assertEquals(listOf(ColorEvent.Applied(0xFF102030.toInt()), ColorEvent.Applied(null)), events)
    }

    @Test
    fun liveValueHasNoOutcome() {
        val c = controller()
        c.onKelvin(30)
        fake.advance(700)
        assertEquals(null, sent.single().outcome)
    }

    @Test
    fun refusalRoutesToRejectedAndIsSentAgain() {
        val c = controller()
        c.onKelvin(30)
        c.release()
        assertTrue(sent.last().outcome!!.onResult(false, "no"))
        assertEquals(listOf<ColorEvent>(ColorEvent.Refused("no")), events)
        c.release()
        assertEquals(2, sent.size)
    }

    @Test
    fun lateRefusalOfAnOlderValueKeepsTheNewerOne() {
        val c = controller()
        c.onKelvin(30)
        c.release()
        val first = sent.last().outcome!!
        c.onKelvin(40)
        c.release()
        first.onResult(false, "")
        c.release()
        assertEquals(2, sent.size)
    }

    @Test
    fun resultWithoutASheetIsNotShown() {
        val c = controller()
        c.onKelvin(30)
        c.release()
        shown = false
        assertFalse(sent.last().outcome!!.onResult(true, ""))
        assertTrue(events.isEmpty())
    }

    @Test
    fun failedLightDoesNotResendOnFinish() {
        val c = controller()
        c.onKelvin(30)
        c.release()
        assertEquals(1, sent.size)
        c.startLight()
        c.lightResult(false, "x")
        c.finish()
        assertEquals(1, sent.size)
        assertEquals(listOf<ColorEvent>(ColorEvent.Refused("x")), events)
    }

    @Test
    fun acceptedLightDropsWhatWasChosen() {
        val c = controller()
        c.onKelvin(30)
        c.startLight()
        c.lightResult(true, "")
        c.finish()
        assertTrue(sent.isEmpty())
        assertEquals(listOf<ColorEvent>(ColorEvent.Applied(null)), events)
    }

    @Test
    fun noSenderSendsNothingButKeepsState() {
        val c = controller()
        c.onKelvin(30)
        c.flush()
        c.sender = null
        c.onKelvin(31)
        c.finish()
        assertEquals(1, sent.size)
    }
}
