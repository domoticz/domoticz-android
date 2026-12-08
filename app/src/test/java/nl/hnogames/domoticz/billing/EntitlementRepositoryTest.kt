package nl.hnogames.domoticz.billing

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class EntitlementRepositoryTest {
    @Before
    fun reset() = EntitlementRepository.resetForTest()

    @Test
    fun customerInfo_trueNeverBecomesFalse() {
        EntitlementRepository.applyCustomerInfo(false, true)
        assertTrue(EntitlementRepository.isPremium())
        EntitlementRepository.applyCustomerInfo(false, false)
        assertTrue(EntitlementRepository.isPremium())
        EntitlementRepository.applyPurchase(false)
        assertTrue(EntitlementRepository.isPremium())
        assertFalse(EntitlementRepository.showAds())
    }

    @Test
    fun inactive_staysFalse() {
        EntitlementRepository.applyPurchase(false)
        assertFalse(EntitlementRepository.isPremium())
    }

    @Test
    fun concurrentUpdates_neverLoseTrue() {
        repeat(200) {
            EntitlementRepository.resetForTest()
            val t1 = Thread { EntitlementRepository.applyCustomerInfo(false, true) }
            val t2 = Thread { EntitlementRepository.applyPurchase(false) }
            t1.start(); t2.start(); t1.join(); t2.join()
            assertTrue(EntitlementRepository.isPremium())
        }
    }
}
