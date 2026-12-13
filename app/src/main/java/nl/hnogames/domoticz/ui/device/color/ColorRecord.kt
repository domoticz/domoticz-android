package nl.hnogames.domoticz.ui.device.color

import nl.hnogames.domoticz.speech.SwitchResponse

/** Which answers of the server make a colour a recent one. Pure, tested on the JVM. */
object ColorRecord {
    enum class Step {
        /** A JSON colour the server did not take: it goes out again as a hue, and nothing is recorded for the first try. */
        RETRY_AS_HUE,

        /** The server took a final colour. */
        RECORD,

        /** Nothing to remember: a live value, a transport error, a wrong code or a refusal. */
        NONE
    }

    fun decide(final: Boolean, error: Boolean, result: String?, plan: ColorSendPlan): Step = when {
        // a JSON colour the server did not take goes out again as a hue, live or final
        plan is ColorSendPlan.Json && ColorSendPlan.shouldFallBack(error, result) && ColorSendPlan.fallback(plan) != null -> Step.RETRY_AS_HUE
        !final -> Step.NONE
        error || result == null || result.contains("WRONG CODE") -> Step.NONE
        SwitchResponse.isOk(result) -> Step.RECORD
        else -> Step.NONE
    }

    /** True only for a final OK; the answer to a failed JSON try is not (the hue retry's answer is, once). */
    fun shouldRecord(final: Boolean, error: Boolean, result: String?, plan: ColorSendPlan): Boolean =
        decide(final, error, result, plan) == Step.RECORD
}
