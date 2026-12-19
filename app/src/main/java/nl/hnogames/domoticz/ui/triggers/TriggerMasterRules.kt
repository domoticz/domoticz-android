package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerSwitchRules

/** Pure rule for what a permission result does to the master switch of a kind. */
object TriggerMasterRules {
    enum class AfterPermission {
        /** Turn the master switch on. */
        APPLY,

        /** The user asked for the switch, but the premium check now fails (it lapsed meanwhile). */
        PREMIUM_REQUIRED,

        /** Leave the switch as it is. */
        NOTHING,
    }

    /**
     * [pending]: the user flipped the master switch of this kind and it waited for the permission (a Fix button or banner
     * does not count). [verdict] is [TriggerSwitchRules.verdict] evaluated again now, with the permission as granted.
     */
    fun afterPermission(pending: Boolean, granted: Boolean, alreadyOn: Boolean, verdict: TriggerSwitchRules.Verdict): AfterPermission = when {
        !pending || !granted || alreadyOn -> AfterPermission.NOTHING
        verdict == TriggerSwitchRules.Verdict.ALLOW -> AfterPermission.APPLY
        verdict == TriggerSwitchRules.Verdict.PREMIUM_REQUIRED -> AfterPermission.PREMIUM_REQUIRED
        else -> AfterPermission.NOTHING
    }
}
