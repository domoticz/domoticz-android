package nl.hnogames.domoticz.permissions

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.os.Build
import android.service.quicksettings.TileService

/** Permission handling for Quick Settings tiles: a tile never enables a feature that is missing its permissions. */
object TilePermissions {
    /**
     * @return true when [feature] is usable. Otherwise the permission flow is opened (the shade is collapsed)
     * and false is returned: the tile must not enable the feature.
     */
    @JvmStatic
    @SuppressLint("StartActivityAndCollapseDeprecated")
    fun ensure(service: TileService, feature: Feature): Boolean {
        if (PermissionGate.isUsable(service, feature)) return true
        val intent = PermissionRequestActivity.intent(service, feature, fromTile = true)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            service.startActivityAndCollapse(
                PendingIntent.getActivity(service, feature.ordinal, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            )
        } else {
            @Suppress("DEPRECATION")
            service.startActivityAndCollapse(intent)
        }
        return false
    }
}
