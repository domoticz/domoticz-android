package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.KindSwitchRules.Verdict
import nl.hnogames.domoticz.ui.routines.KindMasterRules.AfterPermission
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KindMasterRulesTest {
    private fun r(pending: Boolean = true, granted: Boolean = true, on: Boolean = false, verdict: Verdict = Verdict.ALLOW) =
        KindMasterRules.afterPermission(pending, granted, on, verdict)

    @Test fun pendingGrantTurnsTheSwitchOn() = assertEquals(AfterPermission.APPLY, r())

    @Test fun grantFromFixWithoutPendingSwitchDoesNothing() = assertEquals(AfterPermission.NOTHING, r(pending = false))

    @Test fun denialDoesNothing() = assertEquals(AfterPermission.NOTHING, r(granted = false))

    @Test fun alreadyOnDoesNothing() = assertEquals(AfterPermission.NOTHING, r(on = true))

    @Test fun lapsedPremiumIsCaught() = assertEquals(AfterPermission.PREMIUM_REQUIRED, r(verdict = Verdict.PREMIUM_REQUIRED))

    @Test fun otherVerdictsDoNothing() {
        assertEquals(AfterPermission.NOTHING, r(verdict = Verdict.NFC_UNSUPPORTED))
        assertEquals(AfterPermission.NOTHING, r(verdict = Verdict.NEEDS_PERMISSION))
    }

    @Test fun lapsedPremiumWithoutPendingStaysQuiet() = assertEquals(AfterPermission.NOTHING, r(pending = false, verdict = Verdict.PREMIUM_REQUIRED))

    @Test fun mastersThatAskForPermissionsGoOneAfterTheOther() {
        val queue = TurnOnQueue()
        var asking = false
        val asked = ArrayList<StarterKind>()
        val turnOn = { kind: StarterKind -> asked.add(kind); asking = true }
        queue.add(listOf(StarterKind.WIFI, StarterKind.BLUETOOTH))
        queue.run({ !asking }, turnOn)
        queue.run({ !asking }, turnOn)
        assertEquals(listOf(StarterKind.WIFI), asked)
        // what waits survives a new process
        val restored = TurnOnQueue(queue.names())
        asking = false
        restored.run({ !asking }, turnOn)
        assertEquals(listOf(StarterKind.WIFI, StarterKind.BLUETOOTH), asked)
        assertEquals(emptyList<String>(), restored.names())
    }

    @Test fun theSwitchThatAsksSurvivesTheSavedForm() {
        val pending = PendingMaster().apply { flipped(StarterKind.WIFI) }
        val restored = PendingMaster().apply { restore(pending.names()) }
        assertTrue(restored.answered(StarterKind.WIFI))
        assertFalse(restored.answered(StarterKind.WIFI))
    }

    @Test fun aLaterGrantThatNoSwitchAskedForTurnsNothingOn() {
        val pending = PendingMaster()
        // flipped, and the question was left without an answer; later the Fix button of a banner asks
        pending.flipped(StarterKind.WIFI)
        pending.askedWithoutSwitch()
        assertFalse(pending.answered(StarterKind.WIFI))
        // another switch asks later: the earlier one no longer waits
        pending.flipped(StarterKind.WIFI)
        pending.flipped(StarterKind.BLUETOOTH)
        assertFalse(pending.answered(StarterKind.WIFI))
        assertTrue(pending.answered(StarterKind.BLUETOOTH))
        pending.flipped(StarterKind.WIFI)
        pending.switchedOff(StarterKind.WIFI)
        assertFalse(pending.answered(StarterKind.WIFI))
    }

    @Test fun unknownOrMissingSavedNamesAreDropped() {
        assertEquals(setOf(StarterKind.NFC), KindMasterRules.pendingFromNames(listOf("NFC", "GONE", "")))
        assertEquals(emptySet<StarterKind>(), KindMasterRules.pendingFromNames(null))
    }
}
