package nl.hnogames.domoticz.triggers

import nl.hnogames.domoticz.triggers.TriggerExecutor.PlannedStep
import nl.hnogames.domoticz.ui.device.DeviceFixtures
import nl.hnogames.domoticz.ui.device.color.ColorSendPlan
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class PlannedRunTest {
    private val device = DeviceFixtures.device()
    private var planned = 0
    private val sent = mutableListOf<PlannedStep>()
    private val finished = mutableListOf<TriggerOutcome>()
    private var isDone = false

    private fun run(planner: (DevicesInfo) -> PlannedStep) =
        PlannedRun({ isDone }, { planned++; planner(it) }, { sent += it }, { o, _ -> finished += o })

    @Test
    fun alreadyDone_plansAndSendsNothing() {
        isDone = true
        run { PlannedStep.Send(1, 2, 3) }.onDevice(device)
        assertEquals(0, planned)
        assertEquals(0, sent.size)
        assertEquals(0, finished.size)
    }

    @Test
    fun doneDuringPlanning_doesNotSend() {
        run { isDone = true; PlannedStep.Send(1, 2, 3) }.onDevice(device)
        assertEquals(1, planned)
        assertEquals(0, sent.size)
        assertEquals(0, finished.size)
    }

    @Test
    fun nullDevice_fails() {
        run { PlannedStep.NoOp }.onDevice(null)
        assertEquals(listOf(TriggerOutcome.FAILED), finished)
        assertEquals(0, planned)
    }

    @Test
    fun plannerException_fails() {
        run { throw IllegalStateException("x") }.onDevice(device)
        assertEquals(listOf(TriggerOutcome.FAILED), finished)
        assertEquals(0, sent.size)
    }

    @Test
    fun noOpAndRefuse_endWithoutSending() {
        run { PlannedStep.NoOp }.onDevice(device)
        run { PlannedStep.Refuse }.onDevice(device)
        assertEquals(listOf(TriggerOutcome.NOTHING_TO_SEND, TriggerOutcome.REFUSED), finished)
        assertEquals(0, sent.size)
    }

    @Test
    fun send_callsSendOnce() {
        val step = PlannedStep.Send(1, 2, 3)
        run { step }.onDevice(device)
        assertEquals(listOf(step), sent)
        assertEquals(0, finished.size)
    }

    @Test
    fun nullDevice_reportsNoDeviceBeforeItEnds() {
        val calls = mutableListOf<String>()
        PlannedRun({ false }, { PlannedStep.NoOp }, {}, { _, _ -> calls += "done" }, { calls += "missing" }).onDevice(null)
        assertEquals(listOf("missing", "done"), calls)
    }

    @Test
    fun nullDevice_afterTheDeadline_reportsNothing() {
        var missing = false
        PlannedRun({ true }, { PlannedStep.NoOp }, {}, { _, _ -> }, { missing = true }).onDevice(null)
        assertEquals(false, missing)
    }

    @Test
    fun colour_isSentNotEnded() {
        val step = PlannedStep.Colour(ColorSendPlan.Kelvin(5), 40)
        run { step }.onDevice(device)
        assertEquals(listOf<PlannedStep>(step), sent)
        assertEquals(0, finished.size)
    }

    private val ok = TriggerExecutor.Reply(false, "{\"status\":\"OK\"}")
    private val err = TriggerExecutor.Reply(false, "{\"status\":\"ERR\"}")
    private val calls = mutableListOf<Any>()
    private var marked = 0

    private fun colour(step: PlannedStep.Colour, vararg replies: TriggerExecutor.Reply) {
        val answers = replies.toMutableList()
        TriggerExecutor.sendColour(
            step, { isDone },
            colour = { plan, reply -> calls += plan; reply(answers.removeAt(0)) },
            level = { raw, reply -> calls += raw; reply(answers.removeAt(0)) },
            jsonFailed = { marked++ },
            done = { o, _ -> finished += o },
        )
    }

    private val json = ColorSendPlan.Json(255, 0, 0, 80)

    @Test
    fun colour_thatIsTakenIsOneCommand() {
        colour(PlannedStep.Colour(json, null), ok)
        assertEquals(listOf<Any>(json), calls)
        assertEquals(listOf(TriggerOutcome.SENT), finished)
        assertEquals(0, marked)
    }

    @Test
    fun colour_refusedJsonIsTriedOnceAsAHue() {
        colour(PlannedStep.Colour(json, null), err, err)
        assertEquals(listOf<Any>(json, ColorSendPlan.Hue(0, 80, false)), calls)
        assertEquals(listOf(TriggerOutcome.REJECTED), finished)
        assertEquals(1, marked)
    }

    @Test
    fun colour_transportErrorIsNotRetried() {
        colour(PlannedStep.Colour(json, null), TriggerExecutor.Reply(true, null))
        assertEquals(listOf<Any>(json), calls)
        assertEquals(listOf(TriggerOutcome.FAILED), finished)
        assertEquals(0, marked)
    }

    @Test
    fun colour_kelvinIsFollowedByTheLevelOnlyWhenTaken() {
        val step = PlannedStep.Colour(ColorSendPlan.Kelvin(5), 40)
        colour(step, ok, err)
        assertEquals(listOf<Any>(step.plan, 40), calls)
        assertEquals(listOf(TriggerOutcome.REJECTED), finished)
        calls.clear()
        colour(step, err)
        assertEquals(listOf<Any>(step.plan), calls)
    }

    @Test
    fun colour_nothingFollowsAfterTheDeadline() {
        isDone = true
        colour(PlannedStep.Colour(ColorSendPlan.Kelvin(5), 40), ok)
        colour(PlannedStep.Colour(json, null), err)
        assertEquals(listOf<Any>(ColorSendPlan.Kelvin(5), json), calls)
    }
}
