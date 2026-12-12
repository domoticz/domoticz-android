package nl.hnogames.domoticz.ui.device.color

import nl.hnogames.domoticz.ui.device.card.DebounceScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ColorSessionTest {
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

    private val fake = Fake()
    private val sent = mutableListOf<Pair<ColorValue, Boolean>>()

    private fun session(protectedDevice: Boolean = false) =
        ColorSession(protectedDevice, { fake.now }, fake) { v, final -> sent += v to final }

    @Test
    fun unchangedValueIsNotSent() {
        assertNull(ColorSession.finalValue(null, null))
        assertNull(ColorSession.finalValue(ColorValue.Kelvin(40), ColorValue.Kelvin(40)))
        assertEquals(ColorValue.Kelvin(41), ColorSession.finalValue(ColorValue.Kelvin(41), ColorValue.Kelvin(40)))
        assertEquals(ColorValue.Rgb(5), ColorSession.finalValue(ColorValue.Rgb(5), ColorValue.Kelvin(5)))
    }

    @Test
    fun dismissWithoutTouchSendsNothing() {
        session().finish()
        assertEquals(emptyList<Any>(), sent)
    }

    @Test
    fun liveValueGoesOutAfterThePause() {
        val s = session()
        s.onKelvin(30)
        fake.advance(699)
        assertEquals(emptyList<Any>(), sent)
        fake.advance(1)
        assertEquals(listOf<Pair<ColorValue, Boolean>>(ColorValue.Kelvin(30) to false), sent)
    }

    @Test
    fun resetDropsPendingLiveValues() {
        val s = session()
        s.onKelvin(30)
        s.reset()
        fake.advance(5000)
        s.onRgb(0xFF112233.toInt())
        s.reset()
        fake.advance(5000)
        assertEquals(emptyList<Any>(), sent)
    }

    @Test
    fun dismissAfterTheLiveSendDoesNotSendAgain() {
        val s = session()
        s.onKelvin(30)
        fake.advance(700)
        s.finish()
        assertEquals(1, sent.size)
    }

    @Test
    fun dismissBeforeThePauseSendsTheLastValueOnceAsFinal() {
        val s = session()
        s.onKelvin(30)
        s.onKelvin(35)
        s.finish()
        fake.advance(5000)
        assertEquals(listOf<Pair<ColorValue, Boolean>>(ColorValue.Kelvin(35) to true), sent)
    }

    @Test
    fun protectedDeviceSendsNothingOnDismissAndCommitGivesTheLastValue() {
        val s = session(protectedDevice = true)
        s.onRgb(0xFF112233.toInt())
        s.onRgb(0xFF445566.toInt())
        fake.advance(5000)
        assertEquals(emptyList<Any>(), sent)
        s.finish()
        assertEquals(emptyList<Any>(), sent)
        assertEquals(ColorValue.Rgb(0xFF445566.toInt()), s.staged)
    }

    @Test
    fun restoredValueIsStaged() {
        val s = session(protectedDevice = true)
        s.restore(ColorValue.Kelvin(40))
        assertEquals(ColorValue.Kelvin(40), s.staged)
    }

    @Test
    fun switchingKindSendsTheEarlierValueFirst() {
        val s = session()
        s.onRgb(0xFF112233.toInt())
        s.onKelvin(60)
        assertEquals(listOf<Pair<ColorValue, Boolean>>(ColorValue.Rgb(0xFF112233.toInt()) to false), sent)
        s.finish()
        assertEquals(ColorValue.Kelvin(60) to true, sent.last())
    }

    @Test
    fun flushSendsWhatWaits() {
        val s = session()
        s.onKelvin(10)
        s.flush()
        assertEquals(listOf<Pair<ColorValue, Boolean>>(ColorValue.Kelvin(10) to false), sent)
    }

    private var refreshed = 0

    private fun sessionWithRefresh() =
        ColorSession(false, { fake.now }, fake, { refreshed++ }) { v, final -> sent += v to final }

    @Test
    fun releaseSendsTheChosenValueAsFinalAndDismissSendsNothingMore() {
        val s = sessionWithRefresh()
        s.onRgb(0xFF112233.toInt())
        s.release()
        assertEquals(listOf<Pair<ColorValue, Boolean>>(ColorValue.Rgb(0xFF112233.toInt()) to true), sent)
        fake.advance(5000)
        s.finish()
        assertEquals(1, sent.size)
        assertEquals(0, refreshed)
    }

    @Test
    fun releaseWithoutAChoiceOrOnAProtectedDeviceSendsNothing() {
        session().release()
        val p = session(protectedDevice = true)
        p.onKelvin(30)
        p.release()
        assertEquals(emptyList<Any>(), sent)
    }

    @Test
    fun dismissAfterLiveValuesOnlyRefreshes() {
        val s = sessionWithRefresh()
        s.onKelvin(30)
        fake.advance(5000)
        assertEquals(listOf<Pair<ColorValue, Boolean>>(ColorValue.Kelvin(30) to false), sent)
        s.finish()
        assertEquals(1, sent.size)
        assertEquals(1, refreshed)
    }

    @Test
    fun dismissWithoutAnyChangeDoesNotRefresh() {
        val s = sessionWithRefresh()
        s.finish()
        assertEquals(0, refreshed)
    }

    @Test
    fun refreshOnDismissDecision() {
        assertEquals(true, ColorSession.shouldRefreshOnDismiss(liveSinceFinal = true, finalPending = false))
        assertEquals(false, ColorSession.shouldRefreshOnDismiss(liveSinceFinal = true, finalPending = true))
        assertEquals(false, ColorSession.shouldRefreshOnDismiss(liveSinceFinal = false, finalPending = false))
    }

    @Test
    fun secondReleaseSendsNothing() {
        val s = session()
        s.onKelvin(30)
        s.release()
        s.release()
        assertEquals(listOf<Pair<ColorValue, Boolean>>(ColorValue.Kelvin(30) to true), sent)
    }

    @Test
    fun tapWithoutChangeSendsNothing() {
        val s = session()
        s.release()
        assertEquals(emptyList<Any>(), sent)
        s.onRgb(5)
        s.release()
        sent.clear()
        s.release()
        assertEquals(emptyList<Any>(), sent)
    }

    @Test
    fun refusedFinalIsSentAgainOnSameRelease() {
        val s = session()
        s.onKelvin(30)
        s.release()
        s.rejected(ColorValue.Kelvin(30))
        s.release()
        assertEquals(listOf<Pair<ColorValue, Boolean>>(ColorValue.Kelvin(30) to true, ColorValue.Kelvin(30) to true), sent)
    }

    @Test
    fun refusedFinalIsSentAgainOnDismiss() {
        val s = session()
        s.onRgb(7)
        s.release()
        s.rejected(ColorValue.Rgb(7))
        s.finish()
        assertEquals(listOf<Pair<ColorValue, Boolean>>(ColorValue.Rgb(7) to true, ColorValue.Rgb(7) to true), sent)
    }

    @Test
    fun liveReleaseLiveSameValueReleaseSendsTwice() {
        val s = session()
        s.onKelvin(30)
        fake.advance(1000)
        s.release()
        s.onKelvin(30)
        fake.advance(1000)
        s.release()
        assertEquals(2, sent.count { it.second })
    }

    @Test
    fun lateRefusalOfOlderFinalKeepsNewer() {
        val s = session()
        s.onKelvin(10)
        s.release()
        s.onKelvin(20)
        s.release()
        s.rejected(ColorValue.Kelvin(10))
        sent.clear()
        s.finish()
        assertEquals(emptyList<Any>(), sent)
    }

    @Test
    fun resetAfterLightDropsPendingColour() {
        val s = session()
        s.onKelvin(30)
        s.release()
        s.onKelvin(40)
        s.reset()
        sent.clear()
        s.finish()
        assertEquals(emptyList<Any>(), sent)
    }

    @Test
    fun reselectSameColourAfterResetSends() {
        val s = session()
        s.onRgb(7)
        s.release()
        s.reset()
        s.onRgb(7)
        s.release()
        assertEquals(listOf<Pair<ColorValue, Boolean>>(ColorValue.Rgb(7) to true, ColorValue.Rgb(7) to true), sent)
    }

    @Test
    fun rejectedWithoutPriorSendIsHarmless() {
        val s = session()
        s.rejected(ColorValue.Kelvin(1))
        s.finish()
        assertEquals(emptyList<Any>(), sent)
    }
}
