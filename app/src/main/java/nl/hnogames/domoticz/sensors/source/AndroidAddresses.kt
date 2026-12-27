package nl.hnogames.domoticz.sensors.source

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** The geocoder of the phone. It blocks, for [WAIT_MS] at most. */
class AndroidAddresses(context: Context) {
    private val app = context.applicationContext

    fun present(): Boolean = Geocoder.isPresent()

    fun line(fix: Fix): String? {
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(app, Locale.getDefault())
        return if (Build.VERSION.SDK_INT >= 33) listened(geocoder, fix) else within(WAIT_MS) { blocking(geocoder, fix) }
    }

    @Suppress("DEPRECATION")
    private fun blocking(geocoder: Geocoder, fix: Fix): String? =
        first(geocoder.getFromLocation(fix.latitude, fix.longitude, 1))

    @androidx.annotation.RequiresApi(33)
    private fun listened(geocoder: Geocoder, fix: Fix): String? {
        val line = AtomicReference<String?>()
        val latch = CountDownLatch(1)
        geocoder.getFromLocation(fix.latitude, fix.longitude, 1, object : Geocoder.GeocodeListener {
            override fun onGeocode(addresses: MutableList<Address>) {
                line.set(first(addresses))
                latch.countDown()
            }

            override fun onError(errorMessage: String?) = latch.countDown()
        })
        try {
            latch.await(WAIT_MS, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        return line.get()
    }

    private fun first(addresses: List<Address>?): String? = addresses?.firstOrNull()?.getAddressLine(0)

    private companion object {
        const val WAIT_MS = 5_000L
    }
}
