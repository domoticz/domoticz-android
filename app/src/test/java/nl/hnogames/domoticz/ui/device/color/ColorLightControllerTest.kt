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

    private class Sent(val value: ColorValue, val final: Boolean, val brightness: Int, val outcome: ColorOutcome?)

    private val fake = Fake()
    private val sent = mutableListOf<Sent>()
    private val events = mutableListOf<ColorEvent>()
    private val levels = mutableListOf<Int>()
    private val levelOutcomes = mutableListOf<ColorOutcome?>()
    private val saved = mutableListOf<Int>()
    private var refreshed = 0
    private var shown = true
    private var saveSender: ColorSender? = null

    private fun controller(protectedDevice: Boolean = false, brightness: Int = 100, max: Int = 100) =
        ColorLightController(protectedDevice, { fake.now }, fake, brightness, max, { shown }, { saved += it }) { events += it }.also {
            it.sender = object : ColorSender {
                override fun send(value: ColorValue, final: Boolean, brightness: Int, outcome: ColorOutcome?) {
                    sent += Sent(value, final, brightness, outcome)
                }

                override fun level(raw: Int, outcome: ColorOutcome?) {
                    levels += raw
                    levelOutcomes += outcome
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
    fun protectedDeviceSendsNothingLiveNorOnDismiss() {
        val c = controller(protectedDevice = true)
        c.onKelvin(10)
        fake.advance(5000)
        c.release()
        assertTrue(sent.isEmpty())
        c.finish()
        assertTrue(sent.isEmpty())
        assertEquals(ColorValue.Kelvin(10), c.commit().value)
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

    @Test
    fun brightnessReleaseSendsTheRawLevelOnce() {
        val c = controller(brightness = 40, max = 32)
        c.brightnessStarted()
        c.brightnessMoved(50)
        c.brightnessMoved(75)
        fake.advance(5000)
        assertTrue(levels.isEmpty())
        c.brightnessReleased()
        fake.advance(5000)
        c.finish()
        assertEquals(listOf(24), levels)
        assertEquals(listOf(75), saved.takeLast(1))
    }

    @Test
    fun brightnessByKeysGoesOutAfterThePause() {
        val c = controller(max = 0)
        c.brightnessMoved(30)
        c.brightnessMoved(31)
        fake.advance(700)
        assertEquals(listOf(31), levels)
    }

    @Test
    fun laterColourCarriesTheNewBrightness() {
        val c = controller(brightness = 80)
        c.onRgb(0xFF102030.toInt())
        c.release()
        assertEquals(80, sent.last().brightness)
        c.brightnessMoved(35)
        c.brightnessReleased()
        c.onRgb(0xFF405060.toInt())
        c.release()
        assertEquals(35, sent.last().brightness)
    }

    @Test
    fun protectedBrightnessIsNotSentOnDismissButCommitSaysItChanged() {
        val c = controller(protectedDevice = true, brightness = 100)
        c.brightnessStarted()
        c.brightnessMoved(20)
        c.brightnessReleased()
        fake.advance(5000)
        c.finish()
        assertTrue(levels.isEmpty())
        assertEquals(ColorLightController.Commit(null, 20, true), c.commit())
    }

    @Test
    fun commitOfAnUntouchedSheetIsEmpty() {
        assertTrue(controller(protectedDevice = true).commit().isEmpty)
    }

    @Test
    fun brightnessIsComparedWithTheDeviceLevelAfterARebuild() {
        val c = ColorLightController(true, { fake.now }, fake, 30, 100, { shown }, {}, 80, ColorValue.Kelvin(5), {}) { events += it }
        assertEquals(ColorLightController.Commit(ColorValue.Kelvin(5), 30, true), c.commit())
    }

    @Test
    fun stagedValueIsReportedForSaving() {
        val staged = mutableListOf<ColorValue?>()
        val c = ColorLightController(true, { fake.now }, fake, 100, 100, { shown }, {}, 100, null, { staged += it }) { events += it }
        c.onRgb(7)
        c.onKelvin(9)
        assertEquals(listOf<ColorValue?>(ColorValue.Rgb(7), ColorValue.Kelvin(9)), staged)
    }

    @Test
    fun acceptedLightClearsTheSavedStagedValue() {
        val staged = mutableListOf<ColorValue?>()
        val c = ColorLightController(true, { fake.now }, fake, 100, 100, { shown }, {}, 100, null, { staged += it }) { events += it }
        c.onRgb(7)
        c.lightResult(true, "")
        assertEquals(listOf<ColorValue?>(ColorValue.Rgb(7), null), staged)
    }

    @Test
    fun failedLightKeepsTheSavedStagedValue() {
        val staged = mutableListOf<ColorValue?>()
        val c = ColorLightController(true, { fake.now }, fake, 100, 100, { shown }, {}, 100, null, { staged += it }) { events += it }
        c.onRgb(7)
        c.lightResult(false, "x")
        assertEquals(listOf<ColorValue?>(ColorValue.Rgb(7)), staged)
    }

    @Test
    fun committingLastsUntilAnyResult() {
        val results = listOf<(ColorOutcome) -> Unit>(
            { it.onResult(true, "") }, { it.onResult(false, "x") }, { it.onLevelResult(false, "x") }, { it.onWrongCode() }
        )
        for (answer in results) {
            val c = controller(protectedDevice = true)
            c.onKelvin(5)
            assertFalse(c.committing)
            val outcome = c.beginCommit(c.commit())
            assertTrue(c.committing)
            answer(outcome)
            assertFalse(c.committing)
        }
    }

    @Test
    fun setOutcomeCommitsAndRemembersTheLevel() {
        val c = controller(protectedDevice = true, brightness = 100)
        c.brightnessMoved(20)
        val commit = c.commit()
        val out = c.setOutcome(commit)
        assertFalse(out.onResult(true, ""))
        assertEquals(listOf<ColorEvent>(ColorEvent.Committed), events)
        assertFalse(c.commit().brightnessChanged)
    }

    @Test
    fun setOutcomeWrongCodeAndRefusalKeepTheSheet() {
        val c = controller(protectedDevice = true, brightness = 100)
        c.brightnessMoved(20)
        val out = c.setOutcome(c.commit())
        assertTrue(out.onWrongCode())
        assertTrue(out.onLevelResult(false, "no"))
        assertEquals(listOf(ColorEvent.WrongCode, ColorEvent.Refused("no", true)), events)
        assertTrue(c.commit().brightnessChanged)
        shown = false
        assertFalse(out.onWrongCode())
    }

    @Test
    fun protectedUntouchedBrightnessSendsNothing() {
        val c = controller(protectedDevice = true)
        c.finish()
        assertTrue(levels.isEmpty())
    }

    @Test
    fun refusedLevelPostsAnEvent() {
        val c = controller()
        c.brightnessMoved(10)
        c.brightnessReleased()
        assertTrue(levelOutcomes.single()!!.onResult(false, "no"))
        assertEquals(listOf<ColorEvent>(ColorEvent.Refused("no", brightness = true)), events)
    }

    @Test
    fun releaseWithoutAChangeSendsNoLevel() {
        val c = controller(brightness = 40)
        c.brightnessStarted()
        c.brightnessReleased()
        c.brightnessStarted()
        c.brightnessMoved(60)
        c.brightnessMoved(40)
        c.brightnessReleased()
        assertTrue(levels.isEmpty())
        c.brightnessStarted()
        c.brightnessMoved(60)
        c.brightnessReleased()
        assertEquals(listOf(60), levels)
    }

    @Test
    fun finalWithoutASenderStaysPendingForTheNextOne() {
        val c = controller()
        c.onKelvin(30)
        saveSender = c.sender
        c.sender = null
        c.finish()
        c.sender = saveSender
        assertTrue(sent.isEmpty())
        c.finish()
        assertEquals(listOf(ColorValue.Kelvin(30) to true), sent.map { it.value to it.final })
    }

    @Test
    fun releaseWithoutASenderStaysPending() {
        val c = controller()
        c.onRgb(0xFF112233.toInt())
        val to = c.sender
        c.sender = null
        c.release()
        fake.advance(5000)
        c.sender = to
        c.finish()
        assertEquals(listOf(ColorValue.Rgb(0xFF112233.toInt()) to true), sent.map { it.value to it.final })
    }

    @Test
    fun liveValueWithoutASenderIsSentLater() {
        val c = controller()
        val to = c.sender
        c.sender = null
        c.onKelvin(30)
        fake.advance(700)
        assertTrue(sent.isEmpty())
        c.sender = to
        c.finish()
        assertEquals(listOf(ColorValue.Kelvin(30) to true), sent.map { it.value to it.final })
    }

    @Test
    fun levelWithoutASenderStaysPending() {
        val c = controller(brightness = 100)
        val to = c.sender
        c.sender = null
        c.brightnessMoved(20)
        c.brightnessReleased()
        assertTrue(levels.isEmpty())
        c.sender = to
        c.brightnessReleased()
        assertEquals(listOf(20), levels)
    }

    @Test
    fun acceptedLevelIsSilent() {
        val c = controller()
        c.brightnessMoved(10)
        c.brightnessReleased()
        assertTrue(levelOutcomes.single()!!.onResult(true, ""))
        assertTrue(events.isEmpty())
    }

    @Test
    fun presetSendsOneFinalAndARepeatSendsNothing() {
        val c = controller()
        val red = ColorValue.Rgb(0xFFFF0000.toInt())
        c.applyPreset(red)
        assertEquals(listOf(red to true), sent.map { it.value to it.final })
        c.applyPreset(red)
        c.release()
        c.finish()
        assertEquals(1, sent.size)
        assertEquals(red, c.chosen)
    }

    @Test
    fun presetReplacesAWaitingLiveValue() {
        val c = controller()
        c.onKelvin(20)
        c.applyPreset(ColorValue.Kelvin(60))
        fake.advance(5000)
        assertEquals(listOf(ColorValue.Kelvin(60) to true), sent.map { it.value to it.final })
    }

    @Test
    fun aRefusedPresetCanBeAppliedAgain() {
        val c = controller()
        val v = ColorValue.Kelvin(60)
        c.applyPreset(v)
        sent.single().outcome!!.onResult(false, "no")
        c.applyPreset(v)
        assertEquals(2, sent.size)
    }

    @Test
    fun protectedPresetOnlyStages() {
        val c = controller(protectedDevice = true)
        val v = ColorValue.Rgb(0xFF00FF00.toInt())
        c.applyPreset(v)
        fake.advance(5000)
        c.finish()
        assertTrue(sent.isEmpty())
        assertEquals(v, c.commit().value)
    }
}
