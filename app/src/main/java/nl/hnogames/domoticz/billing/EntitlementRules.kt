package nl.hnogames.domoticz.billing

/** What is known about premium. UNKNOWN only until the first definite answer of the store. */
enum class PremiumState { PREMIUM, FREE, UNKNOWN }

/** The last definite state. The times are of the store's server, in milliseconds. */
data class Entitlement(
    val state: PremiumState = PremiumState.UNKNOWN,
    val expiry: Long? = null,
    val requestDate: Long = 0,
    val sandbox: Boolean = false,
)

/** What one answer of the store says about the premium entitlement. */
data class StoreAnswer(
    val requestDate: Long,
    val present: Boolean,
    val active: Boolean = false,
    val expiry: Long? = null,
    val sandbox: Boolean = false,
    /** Worked out by the SDK itself while the server could not be reached, with the clock of the phone. */
    val onDevice: Boolean = false,
)

/**
 * Premium ends only when a date of the server lies past the end of the paid period, never by the clock of the phone,
 * by no answer or by an error. An older answer never undoes a newer one.
 */
object EntitlementRules {
    /** Whether a switch of a premium feature may change: turning off never needs premium. */
    @JvmStatic
    fun mayChange(premium: Boolean, turningOn: Boolean): Boolean = premium || !turningOn

    /** What a stored premium choice does now. It is never written back. */
    @JvmStatic
    fun effective(stored: Boolean, paused: Boolean): Boolean = stored && !paused

    /** A renewal can be processed late. */
    const val MARGIN_MS = 24 * 60 * 60 * 1000L

    fun next(known: Entitlement, answer: StoreAnswer): Entitlement {
        // such an answer may only give premium: its dates are the phone's
        if (answer.onDevice) {
            if (!answer.present || !answer.active || known.state == PremiumState.PREMIUM) return known
            return Entitlement(
                PremiumState.PREMIUM, answer.expiry ?: known.expiry ?: answer.requestDate,
                known.requestDate, answer.sandbox,
            )
        }
        if (answer.requestDate < known.requestDate) return known
        if (answer.present) {
            val over = ended(answer.requestDate, answer.expiry, answer.sandbox)
            val state = if (over) PremiumState.FREE else PremiumState.PREMIUM
            return Entitlement(state, answer.expiry, answer.requestDate, answer.sandbox)
        }
        if (known.state != PremiumState.PREMIUM) {
            return Entitlement(PremiumState.FREE, requestDate = answer.requestDate)
        }
        // gone while premium, as for another store account: it lasts as long as was paid for
        val over = ended(answer.requestDate, known.expiry, known.sandbox)
        return known.copy(
            state = if (over) PremiumState.FREE else PremiumState.PREMIUM,
            requestDate = answer.requestDate,
        )
    }

    /** The answer to a purchase: an active one counts at once. */
    fun purchased(known: Entitlement, answer: StoreAnswer): Entitlement {
        if (!answer.present || !answer.active || answer.onDevice) return next(known, answer)
        return Entitlement(
            PremiumState.PREMIUM, answer.expiry, maxOf(known.requestDate, answer.requestDate), answer.sandbox,
        )
    }

    /** No expiry is a purchase for life. */
    private fun ended(requestDate: Long, expiry: Long?, sandbox: Boolean) =
        expiry != null && requestDate > expiry + if (sandbox) 0 else MARGIN_MS

    /** A run of a routine or widget asks again when the last answer is this old. */
    const val OLD_MS = 12 * 60 * 60 * 1000L

    /** Not again this soon, so that runs without a network do not keep asking. */
    const val RETRY_MS = 15 * 60 * 1000L

    /**
     * Whether to ask the store again. [now] is the phone's clock, which here only starts a question and never decides
     * the answer; [askedAgo] is the time since this process last asked, or null.
     */
    fun shouldAsk(requestDate: Long, now: Long, askedAgo: Long?): Boolean =
        (askedAgo == null || askedAgo >= RETRY_MS) && (now - requestDate > OLD_MS || now < requestDate - OLD_MS)
}
