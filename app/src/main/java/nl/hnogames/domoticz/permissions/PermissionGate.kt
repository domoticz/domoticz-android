package nl.hnogames.domoticz.permissions

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/**
 * Single place to check whether a [Feature] may be used. Safe to call from receivers, workers, tiles and
 * the application class (no Activity needed).
 */
object PermissionGate {
    private const val PREFS = "permission_state"

    @JvmStatic
    fun spec(feature: Feature): PermissionSpec = PermissionRegistry.specFor(feature, Build.VERSION.SDK_INT)

    @JvmStatic
    fun isGranted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    /**
     * Current status. Pass an [activity] to be able to tell "can still ask" from "permanently denied";
     * without it a denied permission is always reported as ASKABLE.
     */
    @JvmStatic
    @JvmOverloads
    fun status(context: Context, feature: Feature, activity: Activity? = null): FeatureStatus =
        PermissionRegistry.evaluate(
            spec(feature),
            { isGranted(context, it) },
            { permanentlyDenied(context, activity, it) }
        )

    /** True when the feature may run: everything required is granted or nothing is needed. */
    @JvmStatic
    fun isUsable(context: Context, feature: Feature): Boolean = status(context, feature).isUsable

    /** False when the phone cannot give the permission at all, see [PermissionRegistry.available]. */
    @JvmStatic
    fun isAvailable(context: Context, feature: Feature): Boolean =
        PermissionRegistry.available(spec(feature)) {
            try {
                context.packageManager.getPermissionInfo(it, 0)
                true
            } catch (e: PackageManager.NameNotFoundException) {
                false
            }
        }

    /** True when every required foreground permission of the feature is granted (background is not looked at). */
    @JvmStatic
    fun hasForeground(context: Context, feature: Feature): Boolean =
        spec(feature).requiredForeground.all { isGranted(context, it) }

    /** True when background location applies to the feature and is not granted (yet). */
    @JvmStatic
    fun isBackgroundMissing(context: Context, feature: Feature): Boolean =
        PermissionRegistry.backgroundMissing(spec(feature)) { isGranted(context, it) }

    @JvmStatic
    fun permanentlyDenied(context: Context, activity: Activity?, permission: String): Boolean {
        if (activity == null || isGranted(context, permission)) return false
        if (!wasAsked(context, permission)) return false
        return !ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)
    }

    @JvmStatic
    fun markAsked(context: Context, permissions: Collection<String>) {
        val editor = prefs(context).edit()
        permissions.forEach { editor.putBoolean(it, true) }
        editor.apply()
    }

    @JvmStatic
    fun wasAsked(context: Context, permission: String): Boolean = prefs(context).getBoolean(permission, false)

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
