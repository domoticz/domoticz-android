package nl.hnogames.domoticz.billing

/** Pure entitlement rules. Premium is only ever switched on, never off. */
object EntitlementRules {
    @JvmStatic
    fun afterCustomerInfo(current: Boolean, isPaidFlavor: Boolean, premiumActive: Boolean): Boolean =
        current || isPaidFlavor || premiumActive

    @JvmStatic
    fun afterPurchase(current: Boolean, premiumActive: Boolean): Boolean =
        current || premiumActive
}
