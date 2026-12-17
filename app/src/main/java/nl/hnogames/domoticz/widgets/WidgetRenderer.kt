package nl.hnogames.domoticz.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.os.Build
import android.util.SizeF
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

    private fun openApp(context: Context, widgetId: Int): PendingIntent =
        PendingIntent.getActivity(
            context, widgetId, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    /** Tap opens the app, which shows the Upgrade snackbar. Explicit target and immutable. */
    private fun upsell(context: Context, widgetId: Int, palette: WidgetPalette): RemoteViews {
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

    private fun configure(context: Context, widgetId: Int, palette: WidgetPalette): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_empty)
        paintPlain(views, palette)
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
    private fun placeholder(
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

    private fun layoutRes(bucket: WidgetBucket): Int = when (bucket) {
        WidgetBucket.SMALL -> R.layout.widget_small
        WidgetBucket.ROW -> R.layout.widget_row
        WidgetBucket.WIDE -> R.layout.widget_wide
        WidgetBucket.NARROW -> R.layout.widget_narrow
        WidgetBucket.TALL -> R.layout.widget_tall
        WidgetBucket.SQUARE -> R.layout.widget_square
        WidgetBucket.PANEL -> R.layout.widget_panel
        WidgetBucket.LARGE -> R.layout.widget_large
        WidgetBucket.XL -> R.layout.widget_xl
    }

    /** Everything that is the same in every bucket of one widget, computed once. */
    private class Draw(
        val context: Context,
        val widgetId: Int,
        val device: DevicesInfo,
        val password: String?,
        val data: WidgetContent,
        val palette: WidgetPalette,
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
        notice: String?,
        palette: WidgetPalette
    ): RemoteViews {
        val data = WidgetContent.of(device, WidgetLabels.from(context))
        // Rendered here because the host process cannot resolve the vector's theme-attribute tint; one bitmap, shared
        // by every bucket of the responsive widget
        val iconBitmap = DeviceIconBinder.renderTinted(
            context, data.iconRes, palette.icon(data.isOn),
            // rendered once at the size of the largest icon (R.dimen.widget_icon_bitmap); the same Bitmap goes into every
            // bucket (small Binder payload)
            context.resources.getDimensionPixelSize(R.dimen.widget_icon_bitmap)
        )
        val draw = Draw(context, widgetId, device, entity.password, data, palette, iconBitmap, notice, footerText(context, state, entity))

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

        val palette = draw.palette
        val emphasis = WidgetLayoutSpec.emphasis(layout)
        views.setInt(R.id.widget_bg, "setColorFilter", palette.surface)
        views.setInt(R.id.widget_tile_bg, "setColorFilter", palette.tile(data.isOn))
        views.setTextColor(R.id.widget_title, if (emphasis.title) palette.onSurface else palette.onSurfaceVariant)
        views.setTextColor(R.id.widget_status, if (emphasis.status) palette.onSurface else palette.onSurfaceVariant)
        views.setTextColor(R.id.widget_extra_info, palette.onSurfaceVariant)
        views.setTextColor(R.id.widget_last_update, palette.onSurfaceVariant)
        views.setTextColor(R.id.widget_notice, palette.notice)
        views.setInt(R.id.widget_notice_dot, "setColorFilter", palette.notice)
        views.setTextViewText(R.id.widget_title, data.title)
        views.setTextViewText(R.id.widget_status, data.status)
        if (draw.iconBitmap != null) views.setImageViewBitmap(R.id.widget_icon, draw.iconBitmap)
        else views.setImageViewResource(R.id.widget_icon, R.mipmap.ic_launcher)

        val kind = WidgetActions.buttonKind(draw.device)
        // protected and no stored passcode: nothing can be sent from here, so the icon opens the app (decided now,
        // because the receiver cannot start an activity from the background)
        val needsApp = WidgetActions.needsApp(draw.device, draw.password)
        // the notice (stale, offline, command) and the extras are separate views: one never replaces the other
        val warning = listOfNotNull(draw.notice, draw.footer).joinToString(" • ").ifEmpty { null }
        val spec = WidgetLayoutSpec.spec(layout, kind, needsApp, data.levelPercent, hasNotice = warning != null)
        val isDot = spec.notice == WidgetNoticeMode.DOT
        setLine(views, R.id.widget_notice, if (isDot) null else warning)
        views.setViewVisibility(R.id.widget_notice_dot, if (isDot && warning != null) View.VISIBLE else View.GONE)
        if (isDot && warning != null) views.setCharSequence(R.id.widget_notice_dot, "setContentDescription", warning)

        val columns = WidgetLayoutSpec.splitColumns(data.extras, spec.extrasMaxLines, spec.extrasColumns)
        val separator = if (spec.extrasStacked) "\n" else " • "
        setLine(views, R.id.widget_extra_info, columns[0].joinToString(separator))
        if (spec.extrasStacked && columns[0].isNotEmpty()) views.setInt(R.id.widget_extra_info, "setMaxLines", columns[0].size)
        // the second column; a no-op in the layouts that have none
        setLine(views, R.id.widget_extra_info_2, columns.getOrNull(1)?.joinToString(separator))
        views.setTextColor(R.id.widget_extra_info_2, palette.onSurfaceVariant)
        if (spec.showLevelBar && data.levelPercent != null) {
            views.setProgressBar(R.id.widget_level_bar, 100, data.levelPercent, false)
            // the theme's colours where the host can tint the bar (Android 12+); the resource colours below that
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                views.setColorStateList(R.id.widget_level_bar, "setProgressTintList", ColorStateList.valueOf(palette.levelFill))
                views.setColorStateList(
                    R.id.widget_level_bar, "setProgressBackgroundTintList", ColorStateList.valueOf(palette.levelTrack)
                )
            }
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

    /** The background and icon view of each blind button. */
    private val blindButtons = listOf(
        R.id.widget_blind_open_bg to R.id.widget_blind_open_icon,
        R.id.widget_blind_stop_bg to R.id.widget_blind_stop_icon,
        R.id.widget_blind_close_bg to R.id.widget_blind_close_icon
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

        if (spec.showBlindRow || spec.showBlindOpenClose) {
            val withStop = spec.showBlindRow
            views.setViewVisibility(R.id.widget_blind_row, View.VISIBLE)
            for ((background, icon) in blindButtons) {
                if (!withStop && background == R.id.widget_blind_stop_bg) continue
                views.setInt(background, "setColorFilter", draw.palette.tileOff)
                views.setInt(icon, "setColorFilter", draw.palette.iconOff)
            }
            views.setCharSequence(R.id.widget_blind_open, "setContentDescription", context.getString(R.string.widget_cd_open_named, name))
            if (withStop) views.setCharSequence(R.id.widget_blind_stop, "setContentDescription", context.getString(R.string.widget_cd_stop_named, name))
            views.setCharSequence(R.id.widget_blind_close, "setContentDescription", context.getString(R.string.widget_cd_close_named, name))
            views.setOnClickPendingIntent(
                R.id.widget_blind_open, actionIntent(context, widgetId, WidgetActionReceiver.ACTION_BLIND_OPEN, widgetId + 8888)
            )
            if (withStop) views.setOnClickPendingIntent(
                R.id.widget_blind_stop, actionIntent(context, widgetId, WidgetActionReceiver.ACTION_BLIND_STOP, widgetId + 7777)
            )
            views.setOnClickPendingIntent(
                R.id.widget_blind_close, actionIntent(context, widgetId, WidgetActionReceiver.ACTION_BLIND_CLOSE, widgetId + 9999)
            )
        }
    }
}
