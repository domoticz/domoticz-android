package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.ui.dialog.DevicePickerResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerLinkChainTest {
    private fun dev(selector: Boolean = false, prot: Boolean = false, levels: List<String> = emptyList()) =
        DevicePickerResult(7, "Lamp", false, prot, selector, levels)

    private fun cont(s: TriggerLinkChain.Step) = (s as TriggerLinkChain.Step.Continue).state
    private fun done(s: TriggerLinkChain.Step) = (s as TriggerLinkChain.Step.Done).result

    @Test fun plainDeviceFinishesAtOnce() {
        val r = done(TriggerLinkChain.picked(TriggerLinkChain.start("t"), dev()))
        assertEquals(LinkResult("t", 7, "Lamp", false, null, null), r)
    }

    @Test fun selectorAsksForLevelThenFinishes() {
        val s = cont(TriggerLinkChain.picked(TriggerLinkChain.start("t"), dev(selector = true, levels = listOf("Off", "Level 2"))))
        assertEquals(LinkStep.PICK_LEVEL, s.step)
        val r = done(TriggerLinkChain.levelChosen(s, 1))
        assertEquals("Level 2", r.value)
        assertNull(r.password)
    }

    @Test fun protectedAsksForPasswordLast() {
        val s = cont(TriggerLinkChain.picked(TriggerLinkChain.start("t"), dev(prot = true)))
        assertEquals(LinkStep.PICK_PASSWORD, s.step)
        assertEquals("pw", done(TriggerLinkChain.passwordEntered(s, "pw")).password)
    }

    @Test fun selectorAndProtectedAskLevelThenPassword() {
        val s1 = cont(TriggerLinkChain.picked(TriggerLinkChain.start(null), dev(selector = true, prot = true, levels = listOf("A", "B"))))
        val s2 = cont(TriggerLinkChain.levelChosen(s1, 0))
        assertEquals(LinkStep.PICK_PASSWORD, s2.step)
        val r = done(TriggerLinkChain.passwordEntered(s2, "x"))
        assertEquals("A", r.value)
        assertEquals("x", r.password)
    }

    @Test fun selectorWithoutLevelsSkipsLevelStep() {
        assertTrue(TriggerLinkChain.picked(TriggerLinkChain.start("t"), dev(selector = true)) is TriggerLinkChain.Step.Done)
    }

    @Test fun outOfOrderStepsAreIgnored() {
        val idle = TriggerLinkChain.cancel()
        assertTrue(TriggerLinkChain.picked(idle, dev()) is TriggerLinkChain.Step.Ignored)
        assertTrue(TriggerLinkChain.levelChosen(TriggerLinkChain.start("t"), 0) is TriggerLinkChain.Step.Ignored)
        assertTrue(TriggerLinkChain.passwordEntered(TriggerLinkChain.start("t"), "p") is TriggerLinkChain.Step.Ignored)
        val s = cont(TriggerLinkChain.picked(TriggerLinkChain.start("t"), dev(selector = true, levels = listOf("A"))))
        assertTrue(TriggerLinkChain.levelChosen(s, 5) is TriggerLinkChain.Step.Ignored)
    }

    @Test fun stateSurvivesMapRoundTripAndHoldsNoPassword() {
        val s = cont(TriggerLinkChain.picked(TriggerLinkChain.start("QR|a|0"), dev(selector = true, prot = true, levels = listOf("A", "B"))))
        assertEquals(s, LinkChainState.fromMap(s.toMap()))
        assertFalse(s.toMap().keys.any { it.contains("assword") })
        assertEquals(LinkChainState(), LinkChainState.fromMap(null))
        assertEquals(LinkChainState(), LinkChainState.fromMap(mapOf("step" to "BOGUS")))
    }

    @Test fun resultNeverPrintsThePassword() {
        assertFalse(LinkResult("t", 1, "n", false, null, "secret").toString().contains("secret"))
    }

    @Test fun targetRoundTripsIncludingSeparatorAndNullId() {
        val k = TriggerKey("a|b|c", 2)
        assertEquals(nl.hnogames.domoticz.triggers.TriggerKind.QR to k, TriggerLinkTarget.decode(TriggerLinkTarget.encode(nl.hnogames.domoticz.triggers.TriggerKind.QR, k)))
        val n = TriggerKey(null, 0)
        assertEquals(nl.hnogames.domoticz.triggers.TriggerKind.QR to n, TriggerLinkTarget.decode(TriggerLinkTarget.encode(nl.hnogames.domoticz.triggers.TriggerKind.QR, n)))
        assertNull(TriggerLinkTarget.decode("QR|x"))
        assertNull(TriggerLinkTarget.decode("NOPE|0|a"))
        assertNull(TriggerLinkTarget.decode("QR|-1|a"))
        assertNull(TriggerLinkTarget.decode(null))
    }
}
