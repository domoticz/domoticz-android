package nl.hnogames.domoticz.triggers

import nl.hnogames.domoticz.triggers.TriggerExecutor.PlannedStep
import nl.hnogames.domoticz.ui.device.DeviceFixtures
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class PlannedRunTest {
    private val device = DeviceFixtures.device()
    private var planned = 0
    private val sent = mutableListOf<PlannedStep.Send>()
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
}
