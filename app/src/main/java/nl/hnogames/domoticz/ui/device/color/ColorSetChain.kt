package nl.hnogames.domoticz.ui.device.color

/**
 * The sequence of an explicit Set of a protected device, without any I/O: the colour step and the level step are
 * lambdas that start the real command and report to the [ColorOutcome] they are given.
 *
 * The plan ([ColorSendPlan.SetPlan]) says which steps there are. The colour goes first; the level follows only when the
 * colour was taken. [run] reports one result to the final outcome: the first failure (a refused or failed colour, or a
 * level that failed as `onLevelResult`), a wrong code (nothing else is sent), or the success of the last step.
 *
 * A partial success (the colour applied, the level refused) is a failure of the Set: the sheet stays open and the
 * next Set resends both steps.
 */
object ColorSetChain {
    fun run(
        plan: ColorSendPlan.SetPlan,
        sendColour: (ColorOutcome) -> Unit,
        sendLevel: (ColorOutcome) -> Unit,
        outcome: ColorOutcome
    ) {
        val levelStep = object : ColorOutcome {
            override fun onResult(ok: Boolean, reason: String): Boolean = outcome.onLevelResult(ok, reason)

            override fun onLevelResult(ok: Boolean, reason: String): Boolean = outcome.onLevelResult(ok, reason)

            override fun onWrongCode(): Boolean = outcome.onWrongCode()
        }
        if (!plan.sendColour) {
            if (plan.sendLevel) sendLevel(levelStep) else outcome.onResult(true, "")
            return
        }
        sendColour(object : ColorOutcome {
            override fun onResult(ok: Boolean, reason: String): Boolean {
                if (ok && plan.sendLevel) {
                    sendLevel(levelStep)
                    return true
                }
                return outcome.onResult(ok, reason)
            }

            override fun onWrongCode(): Boolean = outcome.onWrongCode()
        })
    }
}
