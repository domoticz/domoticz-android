package nl.hnogames.domoticz.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetEntitlementResolverTest {
    private var premium = false
    private var configured = true
    private var fetches = 0
    private var onSuccess: (() -> Unit)? = null
    private var onError: (() -> Unit)? = null
    private var timeout: Runnable? = null
    private var timeoutDelay = -1L
    private val results = ArrayList<WidgetPremium>()

    private val resolver = WidgetEntitlementResolver(
        isPremium = { premium },
        configured = { configured },
        fetch = { ok, err -> fetches++; onSuccess = ok; onError = err },
        schedule = { delay, task -> timeoutDelay = delay; timeout = task },
        timeoutMs = 5_000L
    )

    private fun resolve() = resolver.resolve { results.add(it) }

    @Test
    fun alreadyPremiumDoesNotFetch() {
        premium = true
        resolve()
        assertEquals(listOf(WidgetPremium.PREMIUM), results)
        assertEquals(0, fetches)
    }

    @Test
    fun notConfiguredIsUnknownWithoutFetch() {
        configured = false
        resolve()
        assertEquals(listOf(WidgetPremium.UNKNOWN), results)
        assertEquals(0, fetches)
    }

    @Test
    fun fetchThatActivatesPremiumIsPremium() {
        resolve()
        assertTrue(results.isEmpty())
        premium = true
        onSuccess!!()
        assertEquals(listOf(WidgetPremium.PREMIUM), results)
    }

    @Test
    fun fetchWithoutPremiumIsFree() {
        resolve()
        onSuccess!!()
        assertEquals(listOf(WidgetPremium.FREE), results)
    }

    @Test
    fun anAnswerThatLeftItUnknownIsNotFree() {
        val unsure = WidgetEntitlementResolver(
            { false }, { true }, { ok, _ -> ok() }, { _, _ -> }, unknown = { true }
        )
        unsure.resolve { results.add(it) }
        assertEquals(listOf(WidgetPremium.UNKNOWN), results)
    }

    @Test
    fun errorIsUnknown() {
        resolve()
        onError!!()
        assertEquals(listOf(WidgetPremium.UNKNOWN), results)
    }

    @Test
    fun timeoutIsUnknownAndALateAnswerIsIgnored() {
        resolve()
        assertEquals(5_000L, timeoutDelay)
        timeout!!.run()
        assertEquals(listOf(WidgetPremium.UNKNOWN), results)
        onSuccess!!()
        assertEquals(listOf(WidgetPremium.UNKNOWN), results)
    }

    @Test
    fun throwingFetchIsUnknown() {
        val r = WidgetEntitlementResolver({ false }, { true }, { _, _ -> throw IllegalStateException() }, { _, _ -> })
        r.resolve { results.add(it) }
        assertEquals(listOf(WidgetPremium.UNKNOWN), results)
    }

    @Test
    fun paidFlavourIsPremiumImmediatelyWithoutRevenueCat() {
        val paid = WidgetEntitlementResolver(
            isPremium = WidgetEntitlementResolver.premiumCheck(paidFlavour = true) { false },
            configured = { configured },
            fetch = { _, _ -> fetches++ },
            schedule = { _, _ -> fetches++ }
        )
        paid.resolve { results.add(it) }
        assertEquals(listOf(WidgetPremium.PREMIUM), results)
        assertEquals(0, fetches)
    }

    @Test
    fun freeFlavourStillFollowsRepository() {
        val check = WidgetEntitlementResolver.premiumCheck(paidFlavour = false) { premium }
        assertEquals(false, check())
        premium = true
        assertEquals(true, check())
    }
}
