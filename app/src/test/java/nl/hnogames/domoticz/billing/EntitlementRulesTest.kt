package nl.hnogames.domoticz.billing

import nl.hnogames.domoticz.billing.EntitlementRules.next
import nl.hnogames.domoticz.billing.EntitlementRules.purchased
import nl.hnogames.domoticz.billing.EntitlementRules.shouldAsk
import nl.hnogames.domoticz.billing.PremiumState.FREE
import nl.hnogames.domoticz.billing.PremiumState.PREMIUM
import nl.hnogames.domoticz.billing.PremiumState.UNKNOWN
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EntitlementRulesTest {
    private val day = 24 * 60 * 60 * 1000L
    private val expiry = 100 * day
    private val premium = Entitlement(PREMIUM, expiry, 90 * day)

    private fun present(requestDate: Long, expiry: Long? = this.expiry, sandbox: Boolean = false) =
        StoreAnswer(requestDate, present = true, active = true, expiry = expiry, sandbox = sandbox)

    private fun absent(requestDate: Long) = StoreAnswer(requestDate, present = false)

    @Test fun premiumLastsUntilOneDayPastTheExpiry() {
        assertEquals(PREMIUM, next(Entitlement(), present(expiry - day)).state)
        assertEquals(PREMIUM, next(premium, present(expiry + day)).state)
        assertEquals(FREE, next(premium, present(expiry + day + 1)).state)
    }

    @Test fun theSandboxHasNoMargin() {
        assertEquals(PREMIUM, next(premium, present(expiry, sandbox = true)).state)
        assertEquals(FREE, next(premium, present(expiry + 1, sandbox = true)).state)
    }

    @Test fun aPurchaseForLifeNeverEnds() {
        val life = next(Entitlement(), present(day, expiry = null))
        assertEquals(PREMIUM, life.state)
        assertEquals(PREMIUM, next(life, absent(1000 * day)).state)
    }

    @Test fun anEntitlementThatIsGoneLastsAsLongAsWasPaidFor() {
        assertEquals(PREMIUM, next(premium, absent(expiry + day)).state)
        val over = next(premium, absent(expiry + day + 1))
        assertEquals(FREE, over.state)
        assertEquals(FREE, next(over, absent(expiry + 2 * day)).state)
    }

    @Test fun withoutPremiumBeforeNoEntitlementIsFree() {
        assertEquals(FREE, next(Entitlement(), absent(day)).state)
        assertEquals(FREE, next(Entitlement(FREE, requestDate = day), absent(2 * day)).state)
    }

    @Test fun aRenewalComesBack() {
        val over = next(premium, present(expiry + 2 * day))
        assertEquals(PREMIUM, next(over, present(expiry + 3 * day, expiry = expiry + 30 * day)).state)
    }

    @Test fun anOlderAnswerChangesNothing() {
        val over = next(premium, present(expiry + 2 * day))
        assertEquals(over, next(over, present(expiry - day, expiry = expiry + 30 * day)))
        val renewed = next(over, present(expiry + 3 * day, expiry = expiry + 30 * day))
        assertEquals(renewed, next(renewed, present(expiry + 2 * day)))
        assertEquals(renewed, next(renewed, absent(expiry + 2 * day)))
    }

    @Test fun anAnswerMadeOnThePhoneNeverEndsPremium() {
        val later = StoreAnswer(expiry + 100 * day, present = false, onDevice = true)
        assertEquals(premium, next(premium, later))
        assertEquals(premium, next(premium, present(expiry + 100 * day).copy(active = false, onDevice = true)))
        assertEquals(Entitlement(), next(Entitlement(), later))
    }

    @Test fun anAnswerMadeOnThePhoneCanGivePremiumAndTheServerStillDecides() {
        val free = Entitlement(FREE, requestDate = 10 * day)
        val given = next(free, present(expiry - day).copy(onDevice = true))
        assertEquals(PREMIUM, given.state)
        assertEquals(10 * day, given.requestDate)
        assertEquals(FREE, next(given, absent(expiry + 2 * day)).state)
    }

    @Test fun anActivePurchaseCountsAtOnce() {
        val free = Entitlement(FREE, requestDate = 10 * day)
        val bought = purchased(free, present(day, expiry = expiry))
        assertEquals(PREMIUM, bought.state)
        assertEquals(10 * day, bought.requestDate)
        assertEquals(FREE, purchased(free, absent(11 * day)).state)
        assertEquals(UNKNOWN, purchased(Entitlement(), absent(day).copy(onDevice = true)).state)
    }

    @Test fun theStoreIsAskedAgainAfterHalfADayButNotAllTheTime() {
        val asked = 100 * day
        val hour = 60 * 60 * 1000L
        assertFalse(shouldAsk(asked, asked + 12 * hour, null))
        assertTrue(shouldAsk(asked, asked + 12 * hour + 1, null))
        assertFalse(shouldAsk(asked, asked + day, 60_000L))
        assertTrue(shouldAsk(asked, asked + day, EntitlementRules.RETRY_MS))
        // a phone clock that was set back asks too: the answer brings the server's time
        assertTrue(shouldAsk(asked, asked - day, null))
    }

    @Test
    fun onlyTurningOnNeedsPremium() {
        assertFalse(EntitlementRules.mayChange(premium = false, turningOn = true))
        assertTrue(EntitlementRules.mayChange(premium = false, turningOn = false))
        assertTrue(EntitlementRules.mayChange(premium = true, turningOn = true))
        assertTrue(EntitlementRules.mayChange(premium = true, turningOn = false))
    }

    @Test
    fun aPausedChoiceIsOffAndReturns() {
        assertFalse(EntitlementRules.effective(stored = true, paused = true))
        assertTrue(EntitlementRules.effective(stored = true, paused = false))
        assertFalse(EntitlementRules.effective(stored = false, paused = false))
    }
}
