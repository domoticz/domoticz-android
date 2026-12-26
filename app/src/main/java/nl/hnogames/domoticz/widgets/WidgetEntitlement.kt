package nl.hnogames.domoticz.widgets

import android.os.Handler
import android.os.Looper
import android.util.Log
import com.revenuecat.purchases.CustomerInfo
import com.revenuecat.purchases.Purchases
import com.revenuecat.purchases.PurchasesError
import com.revenuecat.purchases.interfaces.ReceiveCustomerInfoCallback
import nl.hnogames.domoticz.BuildConfig
import nl.hnogames.domoticz.app.AppController
import nl.hnogames.domoticz.billing.EntitlementRepository
import java.util.concurrent.atomic.AtomicBoolean

enum class WidgetPremium { PREMIUM, FREE, UNKNOWN }

fun interface WidgetPremiumCallback {
    fun onResolved(status: WidgetPremium)
}

/**
 * Resolves the premium status. [EntitlementRepository] holds the last definite answer, stored between processes, and
 * knows nothing before the first one. So "not premium" is not taken as it is: RevenueCat is asked, and the result goes
 * through the existing [EntitlementRepository.onCustomerInfo] rules. No answer in time is UNKNOWN, never FREE.
 * Pure core: [isPremium], [configured], [fetch] and [schedule] are injected.
 */
class WidgetEntitlementResolver(
    private val isPremium: () -> Boolean,
    private val configured: () -> Boolean,
    /** Applies the customer info to the repository itself, then calls exactly one of the two. */
    private val fetch: (onSuccess: () -> Unit, onError: () -> Unit) -> Unit,
    private val schedule: (delayMs: Long, task: Runnable) -> Unit,
    private val timeoutMs: Long = WidgetEntitlement.TIMEOUT_MS,
    /** The store never gave a definite answer, so "not premium" after a fetch is no answer either. */
    private val unknown: () -> Boolean = { false }
) {
    companion object {
        /** The paid flavour is premium by build, so it never waits on RevenueCat (offline paid users keep their widgets). */
        @JvmStatic
        fun premiumCheck(paidFlavour: Boolean, repository: () -> Boolean): () -> Boolean =
            { paidFlavour || repository() }
    }

    fun resolve(callback: WidgetPremiumCallback) {
        if (isPremium()) {
            callback.onResolved(WidgetPremium.PREMIUM)
            return
        }
        if (!configured()) {
            callback.onResolved(WidgetPremium.UNKNOWN)
            return
        }
        val done = AtomicBoolean(false)
        val complete = { status: WidgetPremium ->
            if (done.compareAndSet(false, true)) callback.onResolved(status)
        }
        schedule(timeoutMs, Runnable { complete(WidgetPremium.UNKNOWN) })
        try {
            fetch(
                {
                    complete(
                        when {
                            isPremium() -> WidgetPremium.PREMIUM
                            unknown() -> WidgetPremium.UNKNOWN
                            else -> WidgetPremium.FREE
                        }
                    )
                },
                { complete(WidgetPremium.UNKNOWN) }
            )
        } catch (e: Exception) {
            complete(WidgetPremium.UNKNOWN)
        }
    }
}

object WidgetEntitlement {
    private const val TAG = "WidgetEntitlement"

    /** Leaves about 4 s of the 9 s goAsync window for the draw and the fetch. */
    const val TIMEOUT_MS = 5_000L

    private val main = Handler(Looper.getMainLooper())

    private val resolver = resolver(
        WidgetEntitlementResolver.premiumCheck(paidFlavour = !BuildConfig.NEW_VERSION) { EntitlementRepository.isPremium() }
    )

    /** Premium is what [EntitlementRepository] says. */
    private val repositoryResolver = resolver { EntitlementRepository.isPremium() }

    private fun resolver(isPremium: () -> Boolean) = WidgetEntitlementResolver(
        isPremium = isPremium,
        configured = { Purchases.isConfigured },
        fetch = { onSuccess, onError ->
            Purchases.sharedInstance.getCustomerInfo(object : ReceiveCustomerInfoCallback {
                override fun onReceived(customerInfo: CustomerInfo) {
                    EntitlementRepository.onCustomerInfo(customerInfo)
                    onSuccess()
                }

                override fun onError(error: PurchasesError) {
                    Log.w(TAG, "Customer info failed: ${error.message}")
                    onError()
                }
            })
        },
        schedule = { delay, task -> main.postDelayed(task, delay) },
        unknown = { EntitlementRepository.isUnknown() }
    )

    /** [callback] runs once, on whichever thread answers first (usually main). */
    @JvmStatic
    fun resolve(callback: WidgetPremiumCallback) {
        AppController.refreshEntitlementIfOld()
        resolver.resolve(callback)
    }

    /** [resolve] for screens gated on [EntitlementRepository.isPremium] alone. */
    fun resolveRepository(callback: WidgetPremiumCallback) = repositoryResolver.resolve(callback)
}
