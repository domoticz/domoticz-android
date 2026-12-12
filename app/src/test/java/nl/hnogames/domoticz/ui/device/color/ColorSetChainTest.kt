package nl.hnogames.domoticz.ui.device.color

import org.junit.Assert.assertEquals
import org.junit.Test

class ColorSetChainTest {
    private val log = mutableListOf<String>()

    private val outcome = object : ColorOutcome {
        override fun onResult(ok: Boolean, reason: String): Boolean {
            log += "result:$ok:$reason"
            return true
        }

        override fun onLevelResult(ok: Boolean, reason: String): Boolean {
            log += "level:$ok:$reason"
            return true
        }

        override fun onWrongCode(): Boolean {
            log += "wrong"
            return true
        }
    }

    private fun step(name: String, answer: (ColorOutcome) -> Unit): (ColorOutcome) -> Unit = {
        log += "send:$name"
        answer(it)
    }

    private val both = ColorSendPlan.SetPlan(sendColour = true, sendLevel = true)

    @Test
    fun colourThenLevelCommitsOnce() {
        ColorSetChain.run(both, step("colour") { it.onResult(true, "") }, step("level") { it.onResult(true, "") }, outcome)
        assertEquals(listOf("send:colour", "send:level", "level:true:"), log)
    }

    @Test
    fun failedColourSkipsTheLevel() {
        ColorSetChain.run(both, step("colour") { it.onResult(false, "no") }, step("level") { it.onResult(true, "") }, outcome)
        assertEquals(listOf("send:colour", "result:false:no"), log)
    }

    @Test
    fun refusedLevelAfterColourIsABrightnessRefusal() {
        ColorSetChain.run(both, step("colour") { it.onResult(true, "") }, step("level") { it.onResult(false, "dim") }, outcome)
        assertEquals(listOf("send:colour", "send:level", "level:false:dim"), log)
    }

    @Test
    fun wrongCodeOnColourSkipsTheLevel() {
        ColorSetChain.run(both, step("colour") { it.onWrongCode() }, step("level") { it.onResult(true, "") }, outcome)
        assertEquals(listOf("send:colour", "wrong"), log)
    }

    @Test
    fun wrongCodeOnLevelIsReported() {
        ColorSetChain.run(both, step("colour") { it.onResult(true, "") }, step("level") { it.onWrongCode() }, outcome)
        assertEquals(listOf("send:colour", "send:level", "wrong"), log)
    }

    @Test
    fun levelOnlyPlanSendsNoColour() {
        ColorSetChain.run(
            ColorSendPlan.setPlan(null, true), step("colour") { it.onResult(true, "") }, step("level") { it.onResult(true, "") }, outcome
        )
        assertEquals(listOf("send:level", "level:true:"), log)
    }

    @Test
    fun colourOnlyPlanSendsNoLevel() {
        ColorSetChain.run(
            ColorSendPlan.setPlan(ColorValue.Rgb(0xFF112233.toInt()), true),
            step("colour") { it.onResult(true, "") }, step("level") { it.onResult(true, "") }, outcome
        )
        assertEquals(listOf("send:colour", "result:true:"), log)
    }

    @Test
    fun emptyPlanSucceedsWithoutSending() {
        ColorSetChain.run(ColorSendPlan.setPlan(null, false), step("colour") {}, step("level") {}, outcome)
        assertEquals(listOf("result:true:"), log)
    }

    @Test
    fun partialSuccessMapsToABrightnessRefusalEvent() {
        val events = mutableListOf<ColorEvent>()
        val c = ColorLightController(true, { 0L }, object : nl.hnogames.domoticz.ui.device.card.DebounceScheduler {
            override fun schedule(delayMs: Long, task: Runnable) {}
            override fun cancel(task: Runnable) {}
        }, events = { events += it })
        val commit = ColorLightController.Commit(ColorValue.Kelvin(5), 40, true)
        ColorSetChain.run(
            ColorSendPlan.setPlan(commit.value, commit.brightnessChanged),
            { it.onResult(true, "") }, { it.onResult(false, "dim") }, c.beginCommit(commit)
        )
        assertEquals(listOf<ColorEvent>(ColorEvent.Refused("dim", true)), events)
    }
}
