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

    /** The icon is rendered once at this size and the same Bitmap goes into every bucket (small Binder payload). */
    private const val ICON_DP = 32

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

    private fun layoutRes(bucket: WidgetBucket): Int = when (bucket) {
        WidgetBucket.SMALL -> R.layout.widget_small
        WidgetBucket.ROW -> R.layout.widget_row
        WidgetBucket.WIDE -> R.layout.widget_wide
        WidgetBucket.TALL -> R.layout.widget_tall
        WidgetBucket.SQUARE -> R.layout.widget_square
        WidgetBucket.LARGE -> R.layout.widget_large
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
        // Rendered here because the host process cannot resolve the vector's theme-attribute tint; one bitmap, shared
        // by every bucket of the responsive widget
        val tone = WidgetTone.of(data.isOn)
        val iconBitmap = DeviceIconBinder.renderTinted(
            context, data.iconRes, ContextCompat.getColor(context, tone.iconColor),
            Math.round(ICON_DP * context.resources.displayMetrics.density)
        )
        val draw = Draw(context, widgetId, device, entity.password, data, iconBitmap, notice, footerText(context, state, entity))

        // Android 12+: the launcher picks the entry from the space it has
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val map = LinkedHashMap<SizeF, RemoteViews>()
            for (entry in WidgetResponsive.entries()) {
                map[SizeF(entry.widthDp, entry.heightDp)] = bucket(draw, entry.bucket)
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
            bucket(draw, landscape.bucket),
            bucket(draw, portrait.bucket)
        )
    }

    /** One bucket layout, bound to the widget's content. */
    private fun bucket(draw: Draw, layout: WidgetBucket): RemoteViews {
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

        val kind = WidgetActions.buttonKind(draw.device)
        // protected and no stored passcode: nothing can be sent from here, so the icon opens the app (decided now,
        // because the receiver cannot start an activity from the background)
        val needsApp = WidgetActions.needsApp(draw.device, draw.password)
        val spec = WidgetLayoutSpec.spec(layout, kind, needsApp, data.levelPercent)

        // the notice (stale, offline, command) and the extras are separate views: one never replaces the other
        val warning = listOfNotNull(draw.notice, draw.footer).joinToString(" • ").ifEmpty { null }
        val isDot = spec.notice == WidgetNoticeMode.DOT
        setLine(views, R.id.widget_notice, if (isDot) null else warning)
        views.setViewVisibility(R.id.widget_notice_dot, if (isDot && warning != null) View.VISIBLE else View.GONE)
        if (isDot && warning != null) views.setCharSequence(R.id.widget_notice_dot, "setContentDescription", warning)

        val shown = data.extras.take(spec.extrasMaxLines)
        setLine(views, R.id.widget_extra_info, if (spec.extrasStacked) shown.joinToString("\n") else shown.joinToString(" • "))
        if (spec.extrasMaxLines > 0) views.setInt(R.id.widget_extra_info, "setMaxLines", spec.extrasMaxLines)
        if (spec.showLevelBar && data.levelPercent != null) {
            views.setProgressBar(R.id.widget_level_bar, 100, data.levelPercent, false)
            views.setViewVisibility(R.id.widget_level_bar, View.VISIBLE)
        } else {
            views.setViewVisibility(R.id.widget_level_bar, View.GONE)
        }
        setLine(views, R.id.widget_last_update, if (spec.showLastUpdate) data.lastUpdateShort else null)

        bindButtons(views, draw, spec, kind, needsApp)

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

    private fun bindButtons(views: RemoteViews, draw: Draw, spec: WidgetSpec, kind: WidgetButtonKind, needsApp: Boolean) {
        val context = draw.context
        val widgetId = draw.widgetId
        val name = draw.data.title.orEmpty()

        views.setViewVisibility(R.id.widget_blind_row, View.GONE)

        // the icon tile is the toggle for every kind but NONE; not toggleable or needing the app: it opens the app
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

        if (spec.showBlindRow) {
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
