package nl.hnogames.domoticz.billing

import nl.hnogames.domoticz.billing.EntitlementRules.afterCustomerInfo
import nl.hnogames.domoticz.billing.EntitlementRules.afterPurchase
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EntitlementRulesTest {
    @Test
    fun paidFlavor_anyInfoGivesPremium() {
        assertTrue(afterCustomerInfo(current = false, isPaidFlavor = true, premiumActive = false))
        assertTrue(afterCustomerInfo(current = false, isPaidFlavor = true, premiumActive = true))
    }

    @Test
    fun freeFlavor_inactiveOrMissingEntitlementIsNotPremium() {
        // a missing entitlement is passed as premiumActive = false
        assertFalse(afterCustomerInfo(current = false, isPaidFlavor = false, premiumActive = false))
    }

    @Test
    fun freeFlavor_activeEntitlementIsPremium() {
        assertTrue(afterCustomerInfo(current = false, isPaidFlavor = false, premiumActive = true))
    }

    @Test
    fun premiumNeverTurnsOff() {
        assertTrue(afterCustomerInfo(current = true, isPaidFlavor = false, premiumActive = false))
        assertTrue(afterPurchase(current = true, premiumActive = false))
    }

    @Test
    fun purchase_ignoresFlavor() {
        assertFalse(afterPurchase(current = false, premiumActive = false))
        assertTrue(afterPurchase(current = false, premiumActive = true))
    }
}
