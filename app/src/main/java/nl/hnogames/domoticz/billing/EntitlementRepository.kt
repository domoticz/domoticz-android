package nl.hnogames.domoticz.billing

import com.revenuecat.purchases.CustomerInfo
import nl.hnogames.domoticz.BuildConfig

/** Single holder of the premium state. */
object EntitlementRepository {
    const val ENTITLEMENT_ID = "premium"

    @Volatile
    private var premium = false

    @JvmStatic
    fun isPremium(): Boolean = premium

    @JvmStatic
    fun showAds(): Boolean = !premium

    @JvmStatic
    fun onCustomerInfo(info: CustomerInfo) {
        applyCustomerInfo(!BuildConfig.NEW_VERSION, isActive(info))
    }

    @JvmStatic
    fun onPurchaseCompleted(info: CustomerInfo) {
        applyPurchase(isActive(info))
    }

    // Atomic read-compute-write: a true can never be overwritten by a concurrent update.
    @Synchronized
    internal fun applyCustomerInfo(isPaidFlavor: Boolean, premiumActive: Boolean) {
        premium = EntitlementRules.afterCustomerInfo(premium, isPaidFlavor, premiumActive)
    }

    @Synchronized
    internal fun applyPurchase(premiumActive: Boolean) {
        premium = EntitlementRules.afterPurchase(premium, premiumActive)
    }

    @Synchronized
    internal fun resetForTest() {
        premium = false
    }

    // A missing entitlement means "not active".
    private fun isActive(info: CustomerInfo): Boolean =
        info.entitlements.get(ENTITLEMENT_ID)?.isActive == true
}
