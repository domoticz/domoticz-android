package nl.hnogames.domoticz.billing

import com.revenuecat.purchases.CustomerInfo
import nl.hnogames.domoticz.BuildConfig
import nl.hnogames.domoticz.app.AppController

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
        update(EntitlementRules.afterCustomerInfo(premium, !BuildConfig.NEW_VERSION, isActive(info)))
    }

    @JvmStatic
    fun onPurchaseCompleted(info: CustomerInfo) {
        update(EntitlementRules.afterPurchase(premium, isActive(info)))
    }

    // A missing entitlement means "not active".
    private fun isActive(info: CustomerInfo): Boolean =
        info.entitlements.get(ENTITLEMENT_ID)?.isActive == true

    private fun update(value: Boolean) {
        premium = value
        @Suppress("DEPRECATION")
        AppController.IsPremiumEnabled = value // legacy mirror, removed with the reader migration
    }
}
