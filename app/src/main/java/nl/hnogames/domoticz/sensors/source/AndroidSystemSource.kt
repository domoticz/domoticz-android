package nl.hnogames.domoticz.sensors.source

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.LauncherApps
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.Environment
import android.os.PowerManager
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import android.os.UserManager

/** The phone and the app. None of this needs a permission the app does not have. */
class AndroidSystemSource(context: Context) : SystemSource {
    private val context = context.applicationContext

    private inline fun <reified T : Any> service(): T? = context.getSystemService(T::class.java)

    override fun batteryCurrent(): Int? =
        service<BatteryManager>()?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)

    override fun chargeTime(): Long? =
        if (Build.VERSION.SDK_INT >= 28) service<BatteryManager>()?.computeChargeTimeRemaining() else null

    override fun androidVersion(): String? = Build.VERSION.RELEASE

    override fun securityPatch(): String? = Build.VERSION.SECURITY_PATCH

    override fun appVersion(): String? = context.packageManager.getPackageInfo(context.packageName, 0).versionName

    override fun traffic(traffic: Traffic): Long = when (traffic) {
        Traffic.APP_RECEIVED -> TrafficStats.getUidRxBytes(Process.myUid())
        Traffic.APP_SENT -> TrafficStats.getUidTxBytes(Process.myUid())
        Traffic.MOBILE_RECEIVED -> TrafficStats.getMobileRxBytes()
        Traffic.MOBILE_SENT -> TrafficStats.getMobileTxBytes()
        Traffic.TOTAL_RECEIVED -> TrafficStats.getTotalRxBytes()
        Traffic.TOTAL_SENT -> TrafficStats.getTotalTxBytes()
    }

    override fun memory(): Long = Debug.getPss()

    override fun dozing(): Boolean? = service<PowerManager>()?.isDeviceIdleMode

    override fun unrestrictedBattery(): Boolean? =
        service<PowerManager>()?.isIgnoringBatteryOptimizations(context.packageName)

    override fun appInactive(): Boolean? = service<UsageStatsManager>()?.isAppInactive(context.packageName)

    override fun standbyBucket(): Int? =
        if (Build.VERSION.SDK_INT >= 28) service<UsageStatsManager>()?.appStandbyBucket else null

    override fun startedAt(): Long = System.currentTimeMillis() - SystemClock.elapsedRealtime()

    override fun workProfile(): Boolean? {
        val profiles = service<UserManager>()?.userProfiles ?: return null
        if (Build.VERSION.SDK_INT < 35) return profiles.size > 1
        // a private space is a profile too
        val apps = service<LauncherApps>() ?: return null
        return SystemMapping.workProfile(
            profiles.map { profile ->
                apps.getLauncherUserInfo(profile)?.let { it.userType == UserManager.USER_TYPE_PROFILE_MANAGED }
            },
        )
    }

    override fun cardFreeBytes(): Long? {
        val card = context.getExternalFilesDirs(null).filterNotNull().firstOrNull {
            Environment.isExternalStorageRemovable(it) &&
                Environment.getExternalStorageState(it) == Environment.MEDIA_MOUNTED
        } ?: return null
        return StatFs(card.path).availableBytes
    }
}
