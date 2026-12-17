package nl.hnogames.domoticz.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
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

    private fun layoutRes(layout: WidgetSizing.Layout): Int = when (layout) {
        WidgetSizing.Layout.TINY -> R.layout.widget_tiny
        WidgetSizing.Layout.COMPACT -> R.layout.widget_compact
        WidgetSizing.Layout.MEDIUM -> R.layout.widget_medium
        WidgetSizing.Layout.STANDARD -> R.layout.widget_standard
        else -> R.layout.widget_detailed
    }

    private fun content(
        context: Context,
        appWidgetManager: AppWidgetManager,
        widgetId: Int,
        entity: WidgetEntity,
        state: WidgetState,
        device: DevicesInfo,
        notice: String?
    ): RemoteViews {
        val options = appWidgetManager.getAppWidgetOptions(widgetId)
        val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        val layout = WidgetSizing.layoutFor(minWidth, minHeight)
        val layoutId = layoutRes(layout)
        Log.d(TAG, "Using $layout layout for widget $widgetId (size: ${minWidth}x$minHeight)")

        val views = RemoteViews(context.packageName, layoutId)
        // Earlier builds dimmed off icons with setImageAlpha(128) and the host keeps that value on the
        // view, so always reset it to opaque (device and scene widgets).
        views.setInt(R.id.widget_icon, "setImageAlpha", 255)

        val data = WidgetContent.of(device, WidgetLabels.from(context))
        views.setTextViewText(R.id.widget_title, data.title)
        views.setTextViewText(R.id.widget_status, data.status)

        // The widget background (widget_background.xml) is a 30-40% translucent black gradient, so the icon is
        // always light: white when on, translucent white when off. Rendered here because the host process
        // cannot resolve the vector's theme-attribute tint.
        val iconBitmap = DeviceIconBinder.renderTinted(
            context, data.iconRes,
            ContextCompat.getColor(context, if (data.isOn) R.color.widget_icon_on else R.color.widget_icon_off),
            Math.round(48 * context.resources.displayMetrics.density)
        )
        if (iconBitmap != null) views.setImageViewBitmap(R.id.widget_icon, iconBitmap)
        else views.setImageViewResource(R.id.widget_icon, R.mipmap.ic_launcher)

        val footer = footerText(context, state, entity)
        val extra = listOfNotNull(notice, data.extra, footer).joinToString(" • ")
        if (extra.isNotEmpty()) {
            views.setTextViewText(R.id.widget_extra_info, extra)
            views.setViewVisibility(R.id.widget_extra_info, View.VISIBLE)
        } else {
            views.setViewVisibility(R.id.widget_extra_info, View.GONE)
        }
        if (data.lastUpdate != null) {
            views.setTextViewText(R.id.widget_last_update, data.lastUpdate)
            views.setViewVisibility(R.id.widget_last_update, View.VISIBLE)
        } else {
            views.setViewVisibility(R.id.widget_last_update, View.GONE)
        }

        bindButtons(context, views, widgetId, device, entity.password)

        // Container always opens app
        views.setOnClickPendingIntent(R.id.widget_container, openApp(context, widgetId))

        // Tiny 1x1 layout has no room for a toggle button, so it stays hidden
        if (layoutId == R.layout.widget_tiny) views.setViewVisibility(R.id.widget_toggle_button, View.GONE)
        return views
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

    private fun bindButtons(context: Context, views: RemoteViews, widgetId: Int, device: DevicesInfo, password: String?) {
        // Hide all buttons by default
        views.setViewVisibility(R.id.widget_toggle_button, View.GONE)
        // protected and no stored passcode: nothing can be sent from here, so the icon opens the app (decided now,
        // because the receiver cannot start an activity from the background)
        if (WidgetActions.needsApp(device, password)) {
            views.setOnClickPendingIntent(R.id.widget_icon, openApp(context, widgetId))
            return
        }
        when (WidgetActions.buttonKind(device)) {
            WidgetButtonKind.SINGLE, WidgetButtonKind.ON_OFF ->
                // the icon is the toggle
                views.setOnClickPendingIntent(
                    R.id.widget_icon, actionIntent(context, widgetId, WidgetActionReceiver.ACTION_TOGGLE, widgetId)
                )

            WidgetButtonKind.BLIND_STOP -> {
                // the icon toggles up/down, a stop button sits next to it
                views.setOnClickPendingIntent(
                    R.id.widget_icon, actionIntent(context, widgetId, WidgetActionReceiver.ACTION_TOGGLE, widgetId)
                )
                views.setViewVisibility(R.id.widget_toggle_button, View.VISIBLE)
                views.setImageViewResource(R.id.widget_toggle_button, android.R.drawable.ic_media_pause)
                views.setInt(R.id.widget_toggle_button, "setColorFilter", 0xFFFF9800.toInt()) // orange for stop
                views.setOnClickPendingIntent(
                    R.id.widget_toggle_button,
                    actionIntent(context, widgetId, WidgetActionReceiver.ACTION_BLIND_STOP, widgetId + 7777)
                )
            }

            // not toggleable: the icon opens the app
            else -> views.setOnClickPendingIntent(R.id.widget_icon, openApp(context, widgetId))
        }
    }
}
