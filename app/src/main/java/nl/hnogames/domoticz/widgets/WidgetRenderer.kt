package nl.hnogames.domoticz.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Build
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.format.DateFormat
import android.util.Log
import android.view.View
import android.widget.RemoteViews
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
    ): RemoteViews {
        // one palette per render, from the app theme the user selected, for every screen of the widget
        val palette = WidgetTheme.palette(context)
        return when (state.screen) {
            WidgetScreen.UPSELL -> upsell(context, widgetId, palette)
            WidgetScreen.CONFIGURE -> configure(context, widgetId, palette)
            WidgetScreen.SERVER_MISSING ->
                placeholder(context, widgetId, entity, context.getString(R.string.widget_server_missing), palette)
            WidgetScreen.WAITING -> placeholder(context, widgetId, entity, context.getString(R.string.widget_loading), palette)
            WidgetScreen.CONTENT ->
                if (device != null && entity != null) content(context, appWidgetManager, widgetId, entity, state, device, notice, palette)
                else placeholder(context, widgetId, entity, context.getString(R.string.widget_no_data), palette)
        }
    }

    /**
     * Surface and tile of the screens without content. The surface is a rounded ImageView coloured with a colour
     * filter (a background colour on the root would lose the corners); the texts take the theme's text colours.
     */
    private fun paintPlain(views: RemoteViews, palette: WidgetPalette) {
        views.setInt(R.id.widget_bg, "setColorFilter", palette.surface)
        views.setInt(R.id.widget_tile_bg, "setColorFilter", palette.tileOff)
        views.setTextColor(R.id.widget_title, palette.onSurface)
        views.setTextColor(R.id.widget_status, palette.onSurfaceVariant)
    }

    internal fun openApp(context: Context, widgetId: Int): PendingIntent =
        PendingIntent.getActivity(
            context, widgetId, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    /** Tap opens the app, which shows the Upgrade snackbar. Explicit target and immutable. */
    internal fun upsell(context: Context, widgetId: Int, palette: WidgetPalette): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_upsell)
        paintPlain(views, palette)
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

    internal fun configure(context: Context, widgetId: Int, palette: WidgetPalette): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_empty)
        paintPlain(views, palette)
        // the layout's own default is the loading text (see widget_empty.xml)
        views.setTextViewText(R.id.widget_title, context.getString(R.string.widget_empty_title))
        views.setTextViewText(R.id.widget_status, context.getString(R.string.widget_empty_subtitle))
        views.setViewVisibility(R.id.widget_status, View.VISIBLE)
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
    internal fun placeholder(
        context: Context, widgetId: Int, entity: WidgetEntity?, message: String, palette: WidgetPalette
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_loading)
        paintPlain(views, palette)
        val name = entity?.entityName
        views.setTextViewText(R.id.widget_title, if (name.isNullOrEmpty()) context.getString(R.string.widget_no_data) else name)
        views.setTextViewText(R.id.widget_status, message)
        views.setOnClickPendingIntent(R.id.widget_container, openApp(context, widgetId))
        return views
    }

    private fun layoutRes(layout: WidgetLayout): Int = when (layout) {
        WidgetLayout.TINY -> R.layout.widget_tiny
        WidgetLayout.COMPACT -> R.layout.widget_compact
        WidgetLayout.MEDIUM -> R.layout.widget_medium
        WidgetLayout.STANDARD -> R.layout.widget_standard
        WidgetLayout.DETAILED -> R.layout.widget_detailed
    }

    /** The most lines the extras of the detailed layout take, the notice included. */
    private const val DETAILED_MAX_LINES = 3

    private fun content(
        context: Context,
        appWidgetManager: AppWidgetManager,
        widgetId: Int,
        entity: WidgetEntity,
        state: WidgetState,
        device: DevicesInfo,
        notice: String?,
        palette: WidgetPalette
    ): RemoteViews {
        val data = WidgetContent.of(device, WidgetLabels.from(context))
        // the layout comes from the space the launcher reports; it is redrawn when the widget is resized
        val options = appWidgetManager.getAppWidgetOptions(widgetId)
        val layout = WidgetLayoutPicker.pick(
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH),
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        )
        Log.d(TAG, "Using $layout for widget $widgetId")
        val views = RemoteViews(context.packageName, layoutRes(layout))

        // Earlier builds dimmed off icons with setImageAlpha(128) and the host keeps that value on the
        // view, so always reset it to opaque (device and scene widgets).
        views.setInt(R.id.widget_icon, "setImageAlpha", 255)
        views.setInt(R.id.widget_bg, "setColorFilter", palette.surface)
        views.setInt(R.id.widget_tile_bg, "setColorFilter", palette.tile(data.isOn))
        views.setTextColor(R.id.widget_title, palette.onSurface)
        views.setTextColor(R.id.widget_status, palette.onSurfaceVariant)
        views.setTextColor(R.id.widget_extra_info, palette.onSurfaceVariant)
        views.setTextColor(R.id.widget_last_update, palette.onSurfaceVariant)
        views.setTextViewText(R.id.widget_title, data.title)
        views.setTextViewText(R.id.widget_status, data.status)

        // Rendered here because the host process cannot resolve the vector's theme-attribute tint
        val iconBitmap = DeviceIconBinder.renderTinted(
            context, data.iconRes, palette.icon(data.isOn),
            context.resources.getDimensionPixelSize(R.dimen.widget_icon_bitmap)
        )
        if (iconBitmap != null) views.setImageViewBitmap(R.id.widget_icon, iconBitmap)
        else views.setImageViewResource(R.id.widget_icon, R.mipmap.ic_launcher)

        val kind = WidgetActions.buttonKind(device)
        // protected and no stored passcode: nothing can be sent from here, so the icon opens the app (decided now,
        // because the receiver cannot start an activity from the background)
        val needsApp = WidgetActions.needsApp(device, WidgetCodes.open(entity.password))

        // the notice (stale, offline, command) leads the extras; tiny and compact have no room for either
        val warning = listOfNotNull(notice, footerText(context, state, entity)).joinToString(" • ").ifEmpty { null }
        val hasExtras = layout == WidgetLayout.MEDIUM || layout == WidgetLayout.STANDARD || layout == WidgetLayout.DETAILED
        setExtras(views, if (hasExtras) extrasText(layout, warning, data.extras, palette) else null)
        setLine(views, R.id.widget_last_update, if (layout == WidgetLayout.DETAILED) data.lastUpdateShort else null)

        bindToggle(views, context, widgetId, layout, kind, needsApp, data.title.orEmpty(), palette)

        // Container always opens app
        views.setOnClickPendingIntent(R.id.widget_container, openApp(context, widgetId))
        return views
    }

    /** The notice in the notice colour, then the extras: on one line with " • ", on up to three lines in the detailed layout. */
    private fun extrasText(layout: WidgetLayout, warning: String?, extras: List<String>, palette: WidgetPalette): CharSequence? {
        val stacked = layout == WidgetLayout.DETAILED
        val items = if (stacked) extras.take(DETAILED_MAX_LINES - if (warning != null) 1 else 0) else extras
        if (warning == null && items.isEmpty()) return null
        val separator = if (stacked) "\n" else " • "
        val text = SpannableStringBuilder()
        if (warning != null) {
            text.append(warning)
            text.setSpan(ForegroundColorSpan(palette.notice), 0, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (items.isNotEmpty()) text.append(separator)
        }
        text.append(items.joinToString(separator))
        return text
    }

    private fun setExtras(views: RemoteViews, text: CharSequence?) {
        if (text.isNullOrEmpty()) {
            views.setViewVisibility(R.id.widget_extra_info, View.GONE)
        } else {
            views.setTextViewText(R.id.widget_extra_info, text)
            views.setViewVisibility(R.id.widget_extra_info, View.VISIBLE)
        }
    }

    private fun setLine(views: RemoteViews, id: Int, text: String?) {
        if (text.isNullOrEmpty()) {
            views.setViewVisibility(id, View.GONE)
        } else {
            views.setTextViewText(id, text)
            views.setViewVisibility(id, View.VISIBLE)
        }
    }

    internal fun footerText(context: Context, state: WidgetState, entity: WidgetEntity): String? {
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

    private fun bindToggle(
        views: RemoteViews, context: Context, widgetId: Int, layout: WidgetLayout,
        kind: WidgetButtonKind, needsApp: Boolean, name: String, palette: WidgetPalette
    ) {
        // the icon is the toggle for every kind but NONE; not toggleable or needing the app: it opens the app
        if (needsApp || kind == WidgetButtonKind.NONE) {
            val open = openApp(context, widgetId)
            views.setOnClickPendingIntent(R.id.widget_icon_container, open)
            views.setOnClickPendingIntent(R.id.widget_icon, open)
        } else {
            val toggle = actionIntent(context, widgetId, WidgetActionReceiver.ACTION_TOGGLE, widgetId)
            views.setOnClickPendingIntent(R.id.widget_icon_container, toggle)
            views.setOnClickPendingIntent(R.id.widget_icon, toggle)
            views.setCharSequence(
                R.id.widget_icon_container, "setContentDescription", context.getString(R.string.widget_cd_toggle_named, name)
            )
        }

        // the stop button of the blinds that have one, where the layout has room for it
        if (kind == WidgetButtonKind.BLIND_STOP && !needsApp && layout != WidgetLayout.TINY) {
            views.setViewVisibility(R.id.widget_toggle_button, View.VISIBLE)
            views.setInt(R.id.widget_toggle_button, "setColorFilter", palette.iconOff)
            // the host can tint the background from Android 12
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                views.setColorStateList(R.id.widget_toggle_button, "setBackgroundTintList", ColorStateList.valueOf(palette.tileOff))
            }
            views.setCharSequence(
                R.id.widget_toggle_button, "setContentDescription", context.getString(R.string.widget_cd_stop_named, name)
            )
            views.setOnClickPendingIntent(
                R.id.widget_toggle_button, actionIntent(context, widgetId, WidgetActionReceiver.ACTION_BLIND_STOP, widgetId + 7777)
            )
        } else {
            views.setViewVisibility(R.id.widget_toggle_button, View.GONE)
        }
    }
}
