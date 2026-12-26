package nl.hnogames.domoticz.service

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class DeviceControlTapTest {
    private val answers = ArrayList<Boolean>()
    private val sent = ArrayList<String>()

    private fun tap(
        known: List<String>? = null,
        loads: List<String>? = listOf("lamp"),
        send: (DeviceControlTap.Answer) -> Boolean = { it.done(true); true },
    ) = DeviceControlTap.run<List<String>, String>(
        known,
        { it.done(loads) },
        { list -> list.firstOrNull { it == "lamp" } },
        { device, answer -> sent.add(device); send(answer) },
        { answers.add(it) },
    )

    @Test fun aTapBeforeTheListIsReadRunsOnceItIsThere() {
        tap()
        assertEquals(listOf("lamp"), sent)
        assertEquals(listOf(true), answers)
    }

    @Test fun everyOtherWayIsAnsweredOnceWithAFailure() {
        tap(loads = null)
        tap(loads = emptyList())
        tap(known = listOf("other"))
        tap(send = { false })
        tap(send = { throw NumberFormatException() })
        DeviceControlTap.run<List<String>, String>(
            null, { throw IllegalStateException() }, { null }, { _, _ -> true }, { answers.add(it) },
        )
        assertEquals(List(6) { false }, answers)
    }

    @Test fun aSecondAnswerIsDropped() {
        tap(send = { it.done(false); it.done(true); throw IllegalStateException() })
        assertEquals(listOf(false), answers)
    }

    @Test fun theServiceReadsItsListUnlessPremiumEnded() {
        val source = File("src/main/java/nl/hnogames/domoticz/service/CustomControlService.java").readText()
        assertEquals(false, source.contains("EntitlementRepository.isPremium()"))
    }
}
