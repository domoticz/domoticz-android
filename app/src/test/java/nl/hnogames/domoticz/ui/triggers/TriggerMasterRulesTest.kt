package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerSwitchRules.Verdict
import nl.hnogames.domoticz.ui.triggers.TriggerMasterRules.AfterPermission
import org.junit.Assert.assertEquals
import org.junit.Test

class TriggerMasterRulesTest {
    private fun r(pending: Boolean = true, granted: Boolean = true, on: Boolean = false, verdict: Verdict = Verdict.ALLOW) =
        TriggerMasterRules.afterPermission(pending, granted, on, verdict)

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
}
