package nl.hnogames.domoticz.sensors.source

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs

/** The phone itself. None of this needs a permission the app does not have. */
class AndroidPhoneSource(context: Context) : PhoneSource {
    private val context = context.applicationContext

    private inline fun <reified T : Any> service(): T? = context.getSystemService(T::class.java)

    override fun battery(): BatteryRaw? {
        // a sticky broadcast: registering without a receiver only returns the last one
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        fun extra(name: String) = intent.getIntExtra(name, MISSING)
        return BatteryRaw(
            level = extra(BatteryManager.EXTRA_LEVEL),
            scale = extra(BatteryManager.EXTRA_SCALE),
            status = extra(BatteryManager.EXTRA_STATUS),
            plugged = extra(BatteryManager.EXTRA_PLUGGED),
            temperature = extra(BatteryManager.EXTRA_TEMPERATURE),
            health = extra(BatteryManager.EXTRA_HEALTH),
            present = intent.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true),
            voltage = extra(BatteryManager.EXTRA_VOLTAGE),
            cycles = if (Build.VERSION.SDK_INT >= 34) extra(BatteryManager.EXTRA_CYCLE_COUNT) else MISSING,
        )
    }

    override fun network(): NetworkRaw? {
        val manager = service<ConnectivityManager>() ?: return null
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork ?: return null) ?: return null
        return NetworkRaw(
            wifi = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
            mobile = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
            ethernet = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET),
        )
    }

    override fun freeBytes(): Long = StatFs(Environment.getDataDirectory().path).availableBytes

    override fun ringerMode(): Int? = service<AudioManager>()?.ringerMode

    override fun interruptionFilter(): Int? = service<NotificationManager>()?.currentInterruptionFilter

    override fun powerSaving(): Boolean? = service<PowerManager>()?.isPowerSaveMode

    override fun nextAlarm(): AlarmRaw? = service<AlarmManager>()?.let { AlarmRaw(it.nextAlarmClock?.triggerTime) }
}
