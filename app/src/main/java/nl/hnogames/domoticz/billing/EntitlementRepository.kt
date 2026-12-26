package nl.hnogames.domoticz.billing

import com.revenuecat.purchases.CustomerInfo
import com.revenuecat.purchases.VerificationResult
import nl.hnogames.domoticz.BuildConfig

/** Single holder of the premium state. The paid flavour is premium by its build. */
object EntitlementRepository {
    const val ENTITLEMENT_ID = "premium"

    @Volatile
    internal var paid = !BuildConfig.NEW_VERSION

    @Volatile
    private var known = Entitlement()

    private var store: EntitlementStore? = null

    /** Run when [isPaused] changes, on the thread of the answer. */
    @JvmStatic
    var onPausedChange: Runnable? = null

    /** Once, at the start of the process. */
    @JvmStatic
    @Synchronized
    fun load(from: EntitlementStore) {
        store = from
        known = from.load()
    }

    @JvmStatic
    fun isPremium(): Boolean = paid || known.state == PremiumState.PREMIUM

    /** The store has said that there is no premium. Not knowing is not that. */
    @JvmStatic
    fun isPaused(): Boolean = !paid && known.state == PremiumState.FREE

    /** The store never gave a definite answer. */
    fun isUnknown(): Boolean = !paid && known.state == PremiumState.UNKNOWN

    /** The server time of the last answer that counted, 0 for none. */
    fun requestDate(): Long = known.requestDate

    @JvmStatic
    fun showAds(): Boolean = !isPremium()

    @JvmStatic
    fun onCustomerInfo(info: CustomerInfo) = apply(answer(info))

    @JvmStatic
    fun onPurchaseCompleted(info: CustomerInfo) = applyPurchase(answer(info))

    @Synchronized
    internal fun apply(answer: StoreAnswer) = keep(EntitlementRules.next(known, answer))

    @Synchronized
    internal fun applyPurchase(answer: StoreAnswer) = keep(EntitlementRules.purchased(known, answer))

    private fun keep(next: Entitlement) {
        if (next == known) return
        val was = isPaused()
        known = next
        store?.save(next)
        if (was != isPaused()) onPausedChange?.run()
    }

    @Synchronized
    internal fun resetForTest() {
        paid = !BuildConfig.NEW_VERSION
        known = Entitlement()
        store = null
        onPausedChange = null
    }

    private fun answer(info: CustomerInfo): StoreAnswer {
        val entitlement = info.entitlements[ENTITLEMENT_ID]
        return StoreAnswer(
            requestDate = info.requestDate.time,
            present = entitlement != null,
            active = entitlement?.isActive == true,
            expiry = entitlement?.expirationDate?.time,
            sandbox = entitlement?.isSandbox == true,
            onDevice = info.entitlements.verification == VerificationResult.VERIFIED_ON_DEVICE,
        )
    }
}
