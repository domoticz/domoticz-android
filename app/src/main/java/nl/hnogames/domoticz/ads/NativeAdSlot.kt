package nl.hnogames.domoticz.ads

import android.content.Context
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdOptions
import nl.hnogames.domoticz.R
import java.util.concurrent.atomic.AtomicBoolean

/** Where ads come from. Callbacks are delivered on the main thread. */
interface NativeAdSource<A : Any> {
    fun load(onLoaded: (A) -> Unit, onFailed: () -> Unit)
}

/** Time source in milliseconds, replaceable in tests. */
fun interface AdClock {
    fun now(): Long
}

/**
 * Per-adapter holder of one native ad. The ad is loaded once, reloaded on bind only when it is
 * older than [MAX_AGE_MS], and must be released with [destroy].
 * Failed loads are not retried until [destroy]. Not thread-safe: use from the main thread.
 */
class NativeAdSlot<A : Any>(
    private val source: NativeAdSource<A>,
    private val clock: AdClock,
    private val destroyAd: (A) -> Unit,
    private val onChanged: () -> Unit,
) {
    enum class State { IDLE, LOADING, LOADED, FAILED }

    var state: State = State.IDLE
        private set

    /** The ad to show, or null when there is none (yet). An expired ad stays until its replacement arrives. */
    var ad: A? = null
        private set

    private var loadedAt = 0L
    private var reloading = false
    private var generation = 0

    /** Call whenever the ad row is bound: starts the first load, or a refresh when the ad has expired. */
    fun onBind() {
        when (state) {
            State.IDLE -> startLoad()
            State.LOADED -> if (!reloading && clock.now() - loadedAt > MAX_AGE_MS) startLoad()
            State.LOADING, State.FAILED -> Unit
        }
    }

    private fun startLoad() {
        val gen = ++generation
        reloading = state == State.LOADED
        if (!reloading) state = State.LOADING
        source.load(
            onLoaded = { loaded ->
                if (gen != generation) {
                    destroyAd(loaded)
                } else {
                    val old = ad
                    ad = loaded
                    loadedAt = clock.now()
                    state = State.LOADED
                    reloading = false
                    onChanged()
                    if (old != null && old !== loaded) destroyAd(old)
                }
            },
            onFailed = {
                if (gen == generation) {
                    reloading = false
                    // A failed refresh keeps showing the old ad.
                    if (ad == null) {
                        state = State.FAILED
                        onChanged()
                    } else {
                        // Retry only after another full expiry period.
                        loadedAt = clock.now()
                    }
                }
            },
        )
    }

    /** Releases the ad and goes back to idle; late results of earlier loads are discarded. */
    fun destroy() {
        generation++
        val old = ad
        ad = null
        reloading = false
        state = State.IDLE
        if (old != null) destroyAd(old)
    }

    companion object {
        const val MAX_AGE_MS = 60L * 60L * 1000L

        @JvmStatic
        fun create(context: Context, onChanged: () -> Unit): NativeAdSlot<NativeAd> =
            NativeAdSlot(AdMobNativeAdSource(context.applicationContext), AdClock { System.currentTimeMillis() }, { it.destroy() }, onChanged)
    }
}

/** The AdMob native ad loader. The SDK is initialised once per process, on the first load. */
class AdMobNativeAdSource(private val context: Context) : NativeAdSource<NativeAd> {
    override fun load(onLoaded: (NativeAd) -> Unit, onFailed: () -> Unit) {
        try {
            if (INITIALIZED.compareAndSet(false, true)) MobileAds.initialize(context)
            AdLoader.Builder(context, context.getString(R.string.ad_unit_id))
                .forNativeAd { onLoaded(it) }
                .withAdListener(object : AdListener() {
                    override fun onAdFailedToLoad(error: LoadAdError) = onFailed()
                })
                .withNativeAdOptions(NativeAdOptions.Builder().build())
                .build()
                .loadAd(AdRequest.Builder().build())
        } catch (e: Exception) {
            onFailed()
        }
    }

    private companion object {
        val INITIALIZED = AtomicBoolean(false)
    }
}
