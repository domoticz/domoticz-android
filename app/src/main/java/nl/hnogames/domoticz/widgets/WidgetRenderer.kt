package nl.hnogames.domoticz.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.util.SizeF
import android.text.format.DateFormat
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import nl.hnogames.domoticz.MainActivity
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.utils.DeviceIconBinder
import nl.hnogames.domoticz.widgets.data.WidgetEntity
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import java.util.Date

/** Builds the RemoteViews of a widget from its saved config, the cached device and the screen to show. */
object WidgetRenderer {
    private const val TAG = "WidgetRenderer"

    /** Keeps the upsell PendingIntent apart from the open-app one of the same widget (extras do not count for equality). */
    private const val UPSELL_REQUEST_BASE = 0x40000000

    @JvmStatic
    fun render(
        context: Context,
        appWidgetManager: AppWidgetManager,
        widgetId: Int,
        entity: WidgetEntity?,
        state: WidgetState,
        device: DevicesInfo?,
        notice: String? = null
    ): RemoteViews = when (state.screen) {
        WidgetScreen.UPSELL -> upsell(context, widgetId)
        WidgetScreen.CONFIGURE -> configure(context, widgetId)
        WidgetScreen.SERVER_MISSING -> placeholder(context, widgetId, entity, context.getString(R.string.widget_server_missing))
        WidgetScreen.WAITING -> placeholder(context, widgetId, entity, context.getString(R.string.widget_loading))
        WidgetScreen.CONTENT ->
            if (device != null && entity != null) content(context, appWidgetManager, widgetId, entity, state, device, notice)
            else placeholder(context, widgetId, entity, context.getString(R.string.widget_no_data))
    }

    private fun openApp(context: Context, widgetId: Int): PendingIntent =
        PendingIntent.getActivity(
            context, widgetId, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    /** Tap opens the app, which shows the Upgrade snackbar. Explicit target and immutable. */
    private fun upsell(context: Context, widgetId: Int): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_upsell)
        val intent = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_WIDGET_UPSELL, true)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        views.setOnClickPendingIntent(
            R.id.widget_container,
            PendingIntent.getActivity(
                context, UPSELL_REQUEST_BASE + widgetId, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )
        return views
    }

    private fun configure(context: Context, widgetId: Int): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_empty)
        val configIntent = Intent(context, WidgetConfigActivity::class.java)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        views.setOnClickPendingIntent(
            R.id.widget_container,
            PendingIntent.getActivity(
                context, widgetId, configIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )
        return views
    }

    /** Waiting for the first data, or the server is gone: the device name with a short message, never a cache-less guess. */
    private fun placeholder(context: Context, widgetId: Int, entity: WidgetEntity?, message: String): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_loading)
        val name = entity?.entityName
        views.setTextViewText(R.id.widget_title, if (name.isNullOrEmpty()) context.getString(R.string.widget_no_data) else name)
        views.setTextViewText(R.id.widget_status, message)
        views.setOnClickPendingIntent(R.id.widget_container, openApp(context, widgetId))
        return views
    }

    /** Temporary mapping onto the five existing layout files until the bucket layouts exist. */
    private fun layoutRes(bucket: WidgetBucket): Int = when (bucket) {
        WidgetBucket.SMALL -> R.layout.widget_tiny
        WidgetBucket.ROW -> R.layout.widget_compact
        WidgetBucket.WIDE -> R.layout.widget_standard
        WidgetBucket.SQUARE -> R.layout.widget_medium
        WidgetBucket.TALL, WidgetBucket.LARGE -> R.layout.widget_detailed
    }

    /** Everything that is the same in every bucket of one widget, computed once. */
    private class Draw(
        val context: Context,
        val widgetId: Int,
        val device: DevicesInfo,
        val password: String?,
        val data: WidgetContent,
        val iconBitmap: Bitmap?,
        val notice: String?,
        val footer: String?
    )

    private fun content(
        context: Context,
        appWidgetManager: AppWidgetManager,
        widgetId: Int,
        entity: WidgetEntity,
        state: WidgetState,
        device: DevicesInfo,
        notice: String?
    ): RemoteViews {
        val data = WidgetContent.of(device, WidgetLabels.from(context))
        // Rendered here because the host process cannot resolve the vector's theme-attribute tint; one bitmap for
        // every bucket of the responsive widget
        val tone = WidgetTone.of(data.isOn)
        val iconBitmap = DeviceIconBinder.renderTinted(
            context, data.iconRes, ContextCompat.getColor(context, tone.iconColor),
            Math.round(48 * context.resources.displayMetrics.density)
        )
        val draw = Draw(context, widgetId, device, entity.password, data, iconBitmap, notice, footerText(context, state, entity))

        // Android 12+: the launcher picks the entry from the space it has
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val map = LinkedHashMap<SizeF, RemoteViews>()
            for (entry in WidgetResponsive.entries()) {
                map[SizeF(entry.widthDp, entry.heightDp)] = bucket(draw, entry.bucket, entry.widthDp.toInt())
            }
            return RemoteViews(map)
        }
        // Android 8-11: one layout per orientation, from the space the launcher reports for each
        val options = appWidgetManager.getAppWidgetOptions(widgetId)
        val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).toFloat()
        val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT).toFloat()
        val maxWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH).toFloat().takeIf { it > 0f } ?: minWidth
        val maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).toFloat().takeIf { it > 0f } ?: minHeight
        val portrait = WidgetResponsive.entryFor(minWidth, maxHeight)
        val landscape = WidgetResponsive.entryFor(maxWidth, minHeight)
        Log.d(TAG, "Using ${portrait.bucket} (portrait) and ${landscape.bucket} (landscape) for widget $widgetId")
        return RemoteViews(
            bucket(draw, landscape.bucket, landscape.widthDp.toInt()),
            bucket(draw, portrait.bucket, portrait.widthDp.toInt())
        )
    }

    /** One bucket layout, bound to the widget's content. */
    private fun bucket(draw: Draw, layout: WidgetBucket, widthDp: Int): RemoteViews {
        val context = draw.context
        val data = draw.data
        val views = RemoteViews(context.packageName, layoutRes(layout))
        // Earlier builds dimmed off icons with setImageAlpha(128) and the host keeps that value on the
        // view, so always reset it to opaque (device and scene widgets).
        views.setInt(R.id.widget_icon, "setImageAlpha", 255)

        val tone = WidgetTone.of(data.isOn)
        views.setInt(R.id.widget_icon_container, "setBackgroundResource", tone.container)
        views.setTextViewText(R.id.widget_title, data.title)
        views.setTextViewText(R.id.widget_status, data.status)
        if (draw.iconBitmap != null) views.setImageViewBitmap(R.id.widget_icon, draw.iconBitmap)
        else views.setImageViewResource(R.id.widget_icon, R.mipmap.ic_launcher)

        val lines = WidgetLayoutSpec.lines(layout, draw.notice, draw.footer, data.extra)
        setLine(views, R.id.widget_notice, lines.notice)
        setLine(views, R.id.widget_extra_info, lines.extra)
        val dotText = listOfNotNull(draw.notice, draw.footer).joinToString(" • ")
        views.setViewVisibility(R.id.widget_notice_dot, if (lines.dot) View.VISIBLE else View.GONE)
        if (lines.dot) views.setCharSequence(R.id.widget_notice_dot, "setContentDescription", dotText)
        // the detailed bucket only: the app's own "last update" text
        setLine(views, R.id.widget_last_update, if (layout == WidgetBucket.TALL || layout == WidgetBucket.LARGE) data.lastUpdate else null)

        bindButtons(views, draw, layout, widthDp, tone)

        // Container always opens app
        views.setOnClickPendingIntent(R.id.widget_container, openApp(context, draw.widgetId))
        return views
    }

    private fun setLine(views: RemoteViews, id: Int, text: String?) {
        if (text.isNullOrEmpty()) {
            views.setViewVisibility(id, View.GONE)
        } else {
            views.setTextViewText(id, text)
            views.setViewVisibility(id, View.VISIBLE)
        }
    }

    private fun footerText(context: Context, state: WidgetState, entity: WidgetEntity): String? {
        val time by lazy { DateFormat.getTimeFormat(context).format(Date(entity.cachedAt)) }
        return when (WidgetScreens.footer(state, entity.cachedAt, entity.lastAttemptAt, entity.lastErrorCode)) {
            WidgetFooter.NONE -> null
            WidgetFooter.UPDATED_AT -> context.getString(R.string.widget_updated_at, time)
            WidgetFooter.OFFLINE -> context.getString(R.string.widget_offline_since, time)
        }
    }

    private fun actionIntent(context: Context, widgetId: Int, action: String, requestCode: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context, requestCode,
            Intent(context, WidgetActionReceiver::class.java)
                .setAction(action)
                .putExtra(WidgetActionReceiver.EXTRA_WIDGET_ID, widgetId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun bindButtons(views: RemoteViews, draw: Draw, layout: WidgetBucket, widthDp: Int, tone: WidgetTone) {
        val context = draw.context
        val widgetId = draw.widgetId
        val name = draw.data.title.orEmpty()
        val kind = WidgetActions.buttonKind(draw.device)
        // protected and no stored passcode: nothing can be sent from here, so the icon opens the app (decided now,
        // because the receiver cannot start an activity from the background)
        val needsApp = WidgetActions.needsApp(draw.device, draw.password)
        val controls = WidgetLayoutSpec.controls(layout, kind, needsApp, widthDp)

        views.setViewVisibility(R.id.widget_pill, View.GONE)
        views.setViewVisibility(R.id.widget_blind_row, View.GONE)

        // the icon container is the toggle for every kind but NONE; not toggleable or needing the app: it opens the app
        if (needsApp || kind == WidgetButtonKind.NONE) {
            views.setOnClickPendingIntent(R.id.widget_icon_container, openApp(context, widgetId))
        } else {
            views.setOnClickPendingIntent(
                R.id.widget_icon_container, actionIntent(context, widgetId, WidgetActionReceiver.ACTION_TOGGLE, widgetId)
            )
            views.setCharSequence(
                R.id.widget_icon_container, "setContentDescription", context.getString(R.string.widget_cd_toggle_named, name)
            )
        }

        when (controls) {
            WidgetControls.NONE -> {}
            WidgetControls.TOGGLE -> {
                showPill(context, views, tone, R.drawable.ic_widget_power, context.getString(R.string.widget_cd_toggle_named, name))
                views.setOnClickPendingIntent(
                    R.id.widget_pill, actionIntent(context, widgetId, WidgetActionReceiver.ACTION_TOGGLE, widgetId)
                )
            }
            WidgetControls.STOP -> {
                showPill(context, views, WidgetTone.OFF, R.drawable.ic_widget_stop, context.getString(R.string.widget_cd_stop_named, name))
                views.setOnClickPendingIntent(
                    R.id.widget_pill, actionIntent(context, widgetId, WidgetActionReceiver.ACTION_BLIND_STOP, widgetId + 7777)
                )
            }
            WidgetControls.BLIND_ROW -> {
                views.setViewVisibility(R.id.widget_blind_row, View.VISIBLE)
                views.setCharSequence(R.id.widget_blind_open, "setContentDescription", context.getString(R.string.widget_cd_open_named, name))
                views.setCharSequence(R.id.widget_blind_stop, "setContentDescription", context.getString(R.string.widget_cd_stop_named, name))
                views.setCharSequence(R.id.widget_blind_close, "setContentDescription", context.getString(R.string.widget_cd_close_named, name))
                views.setOnClickPendingIntent(
                    R.id.widget_blind_open, actionIntent(context, widgetId, WidgetActionReceiver.ACTION_BLIND_OPEN, widgetId + 8888)
                )
                views.setOnClickPendingIntent(
                    R.id.widget_blind_stop, actionIntent(context, widgetId, WidgetActionReceiver.ACTION_BLIND_STOP, widgetId + 7777)
                )
                views.setOnClickPendingIntent(
                    R.id.widget_blind_close, actionIntent(context, widgetId, WidgetActionReceiver.ACTION_BLIND_CLOSE, widgetId + 9999)
                )
            }
        }
    }

    private fun showPill(context: Context, views: RemoteViews, tone: WidgetTone, icon: Int, description: String) {
        views.setViewVisibility(R.id.widget_pill, View.VISIBLE)
        views.setInt(R.id.widget_pill, "setBackgroundResource", tone.pill)
        views.setImageViewResource(R.id.widget_pill, icon)
        views.setInt(R.id.widget_pill, "setColorFilter", ContextCompat.getColor(context, tone.iconColor))
        views.setCharSequence(R.id.widget_pill, "setContentDescription", description)
    }
}
