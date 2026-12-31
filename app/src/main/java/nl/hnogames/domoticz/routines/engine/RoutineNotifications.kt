package nl.hnogames.domoticz.routines.engine

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.ForegroundInfo
import nl.hnogames.domoticz.MainActivity
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.ui.routines.RoutineTexts
import nl.hnogames.domoticz.ui.routines.RoutinesActivity
import nl.hnogames.domoticz.utils.SharedPrefUtil

/** The routine notifications, on their own channel. */
object RoutineNotifications {
    private const val TAG = "RoutineNotifications"
    private const val CHANNEL = "routines"
    private const val PROGRESS_CHANNEL = "routines_progress"
    private const val FOREGROUND_ID = 7301
    private const val UNKNOWN_ID = 7302
    private const val UPGRADE_ID = 7303
    private const val LAPSED_ID = 7304
    private const val SENSORS_PAUSED_ID = 7305
    private const val SENSORS_CHANNEL = "phone_sensors"

    /** A success is only told for the kinds that have a notification setting, and then follows it. */
    fun show(context: Context, notice: RoutineNotice) {
        val name = RoutineTexts.name(context, notice.routine.name)
        val text = when (notice) {
            is RoutineNotice.Succeeded -> {
                if (!successWanted(context, notice.kind)) return
                context.getString(R.string.routine_succeeded)
            }
            is RoutineNotice.Failed -> context.getString(R.string.routine_failed)
            is RoutineNotice.Interrupted -> context.getString(R.string.routine_interrupted)
            is RoutineNotice.ChecksUnreadable ->
                if (notice.checks.isEmpty()) context.getString(R.string.routine_checks_unreadable)
                else context.getString(
                    R.string.routine_checks_unreadable_named, RoutineTexts.onlyIf(context, notice.checks),
                )
            is RoutineNotice.NotStarted -> context.getString(R.string.routine_not_started)
            is RoutineNotice.TooOld -> context.getString(R.string.routine_too_old)
        }
        // a dropped event must not replace what was told about an earlier run
        val id = if (notice is RoutineNotice.TooOld) "old|${notice.routine.id}".hashCode() else notice.routine.id.hashCode()
        post(context, id, name, text)
    }

    /** False when it could not be shown. It opens the Routines screen, where this can be resolved. */
    fun unknown(context: Context): Boolean = post(
        context, UNKNOWN_ID, context.getString(R.string.routine_unknown_title),
        context.getString(R.string.routine_unknown_text), routinesScreen(context),
    )

    /** The Routines screen by way of the app, which runs its startup lock first. */
    private fun routinesScreen(context: Context) =
        Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_ROUTINES, true)

    /**
     * The trigger lists are not converted. False when it could not be shown.
     */
    fun upgrade(context: Context, text: String): Boolean = post(
        context, UPGRADE_ID, context.getString(R.string.routine_upgrade_notice_title), text,
        conversionScreen(context), UPGRADE_ID,
    )

    /** What the Routines screen holds and cannot be reached without premium. False when it could not be shown. */
    fun lapsed(context: Context, title: String, text: String): Boolean = post(
        context, LAPSED_ID, title, text,
        conversionScreen(context), LAPSED_ID,
    )

    /** Premium sensors rest; it opens the sensors page, behind the app lock. False when it could not be shown. */
    fun sensorsPaused(context: Context, title: String, text: String): Boolean = post(
        context, SENSORS_PAUSED_ID, title, text,
        Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_SENSORS, true), SENSORS_PAUSED_ID,
        SENSORS_CHANNEL, R.string.sensors_title,
    )

    /** Takes [sensorsPaused] away, once premium is back. */
    fun sensorsResumed(context: Context) = NotificationManagerCompat.from(context).cancel(SENSORS_PAUSED_ID)

    /** [routinesScreen], which then tells how the conversion went to who may not see more. */
    private fun conversionScreen(context: Context) =
        routinesScreen(context).putExtra(RoutinesActivity.EXTRA_FROM_NOTICE, true)

    fun foreground(context: Context): ForegroundInfo {
        channel(context, PROGRESS_CHANNEL, R.string.routine_progress_channel, NotificationManagerCompat.IMPORTANCE_LOW)
        return ForegroundInfo(
            FOREGROUND_ID,
            build(context, PROGRESS_CHANNEL, context.getString(R.string.app_name_domoticz), context.getString(R.string.routine_running)),
        )
    }

    private fun successWanted(context: Context, kind: StarterKind): Boolean {
        val prefs = SharedPrefUtil(context)
        return when (kind) {
            StarterKind.WIFI -> prefs.isWifiNotificationsEnabled
            StarterKind.BLUETOOTH -> prefs.isBluetoothNotificationsEnabled
            StarterKind.BEACON -> prefs.isBeaconNotificationsEnabled
            StarterKind.GEOFENCE -> prefs.isGeofenceNotificationsEnabled
            StarterKind.NFC, StarterKind.QR, StarterKind.SPEECH -> false
        }
    }

    private fun channel(context: Context, id: String, name: Int, importance: Int) {
        NotificationManagerCompat.from(context).createNotificationChannel(
            NotificationChannelCompat.Builder(id, importance).setName(context.getString(name)).build()
        )
    }

    private fun build(
        context: Context, channel: String, title: String, text: String, target: Intent? = null, request: Int = UNKNOWN_ID,
    ): Notification {
        // a request code of its own, so the other notifications keep opening the main screen
        val open = PendingIntent.getActivity(
            context, if (target == null) 0 else request, target ?: Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.domoticz_white)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
    }

    /** A blocked channel shows nothing; [importance] is null when there is no channel. */
    internal fun visible(importance: Int?): Boolean = importance != NotificationManagerCompat.IMPORTANCE_NONE

    /** The app's own notification switch and suppressed texts. A null list means nothing was ever suppressed. */
    internal fun wanted(enabled: Boolean, suppressed: List<String>?, text: String): Boolean =
        enabled && suppressed?.contains(text) != true

    @SuppressLint("MissingPermission")
    private fun post(
        context: Context, id: Int, title: String, text: String, target: Intent? = null, request: Int = UNKNOWN_ID,
        channel: String = CHANNEL, channelName: Int = R.string.routine_channel,
    ): Boolean {
        try {
            val prefs = SharedPrefUtil(context)
            if (!wanted(prefs.isNotificationsEnabled, prefs.suppressedNotifications, text)) return false
            val manager = NotificationManagerCompat.from(context)
            if (!manager.areNotificationsEnabled()) return false
            channel(context, channel, channelName, NotificationManagerCompat.IMPORTANCE_DEFAULT)
            if (!visible(manager.getNotificationChannelCompat(channel)?.importance)) return false
            manager.notify(id, build(context, channel, title, text, target, request))
            return true
        } catch (e: Exception) {
            Log.w(TAG, "Could not notify: ${e.javaClass.simpleName}")
            return false
        }
    }
}
