package nl.hnogames.domoticz.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.TransactionTooLargeException
import android.text.format.DateFormat
import android.util.Log
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.core.os.ConfigurationCompat
import androidx.core.text.TextUtilsCompat
import androidx.core.view.ViewCompat
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.detail.GraphRange
import nl.hnogames.domoticz.ui.graph.AndroidSummaryFormat
import nl.hnogames.domoticz.ui.graph.AndroidSummaryTexts
import nl.hnogames.domoticz.ui.graph.ChartPalette
import nl.hnogames.domoticz.ui.graph.ChartRenderer
import nl.hnogames.domoticz.ui.graph.ChartState
import nl.hnogames.domoticz.ui.graph.ChartSummary
import nl.hnogames.domoticz.ui.graph.RenderBudget
import nl.hnogames.domoticz.ui.graph.TimeFormatters
import nl.hnogames.domoticz.ui.graph.Viewport
import nl.hnogames.domoticz.widgets.data.WidgetEntity
import java.util.Locale

/**
 * Draws a graph widget: the chart as one bitmap (never a file or an image Uri) on the surface colour of the selected app theme, under
 * the name of the device. The screens without a chart (upsell, configure, waiting, server missing) are those of [WidgetRenderer].
 */
object GraphWidgetRenderer {
    private const val TAG = "GraphWidgetRenderer"

    /** Axis labels: the size of the small status text of the other widgets' extra line. */
    private const val AXIS_SP = 11f

    /** The sizes tried, each smaller than the one before, when the launcher refuses a bitmap. */
    private val SCALES = floatArrayOf(1f, 0.7f, 0.5f, 0.3f)

    /**
     * Decides the screen of [entity] and draws it with AppWidgetManager.updateAppWidget. A refused bitmap (too large for the
     * launcher or for the transaction) is retried smaller; when nothing fits, the waiting screen is drawn. A tap on the
     * chart runs [GraphWidgetTapActivity], which picks the target when tapped (see [GraphWidgetTap]).
     */
    @JvmStatic
    fun update(
        context: Context, awm: AppWidgetManager, widgetId: Int, entity: WidgetEntity,
        serverResolvable: Boolean, upsell: Boolean
    ) {
        val spec = GraphWidgetSpec.parse(entity.customValue)
        // a cache of another range (the widget was just reconfigured) is not shown
        val data = spec?.let { s -> GraphWidgetCache.decode(entity.cacheJson)?.takeIf { it.range == s.range } }
        val state = WidgetScreens.decide(
            configPresent = spec != null, serverResolvable = serverResolvable,
            cacheJson = if (data != null) entity.cacheJson else null,
            cachedAt = entity.cachedAt, lastAttemptAt = entity.lastAttemptAt, lastErrorCode = entity.lastErrorCode,
            now = System.currentTimeMillis(), upsell = upsell
        )
        if (state.screen == WidgetScreen.CONTENT && spec != null && data != null) {
            // like the graph screen: a single point is no line
            if (data.series.none { it.size >= 2 }) {
                val message = context.getString(R.string.widget_no_data)
                awm.updateAppWidget(widgetId, WidgetRenderer.placeholder(context, widgetId, entity, message, WidgetTheme.palette(context)))
                return
            }
            for (scale in SCALES) {
                val views = try {
                    content(context, awm, widgetId, entity, spec, data, state, scale)
                } catch (e: RuntimeException) {
                    Log.w(TAG, "Drawing the chart of widget $widgetId failed", e)
                    null
                } ?: break
                if (push(awm, widgetId, views.first, views.second)) return
            }
            Log.w(TAG, "No chart size was accepted for widget $widgetId")
            awm.updateAppWidget(widgetId, screen(context, widgetId, entity, WidgetState(WidgetScreen.WAITING)))
            return
        }
        awm.updateAppWidget(widgetId, screen(context, widgetId, entity, state))
    }

    /** True when the widget was updated; false when the launcher or the transaction refused the size (the caller tries smaller). */
    private fun push(awm: AppWidgetManager, widgetId: Int, views: RemoteViews, bitmap: Bitmap): Boolean {
        try {
            awm.updateAppWidget(widgetId, views)
            return true
        } catch (e: RuntimeException) {
            if (!isSizeRefusal(e)) throw e
            Log.w(TAG, "The launcher refused the chart of widget $widgetId", e)
            return false
        } finally {
            // updateAppWidget has parcelled the bitmap by now
            bitmap.recycle()
        }
    }

    /** An IllegalArgumentException (the bitmap is over the launcher's memory) or a transaction that was too large. */
    private fun isSizeRefusal(e: Throwable): Boolean {
        var c: Throwable? = e
        while (c != null) {
            if (c is TransactionTooLargeException) return true
            c = c.cause
        }
        return e is IllegalArgumentException
    }

    /** The screens that have no chart. */
    private fun screen(context: Context, widgetId: Int, entity: WidgetEntity, state: WidgetState): RemoteViews {
        val palette = WidgetTheme.palette(context)
        return when (state.screen) {
            WidgetScreen.UPSELL -> WidgetRenderer.upsell(context, widgetId, palette)
            WidgetScreen.CONFIGURE -> WidgetRenderer.configure(context, widgetId, palette)
            WidgetScreen.SERVER_MISSING ->
                WidgetRenderer.placeholder(context, widgetId, entity, context.getString(R.string.widget_server_missing), palette)
            else -> WidgetRenderer.placeholder(context, widgetId, entity, context.getString(R.string.widget_loading), palette)
        }
    }

    /** The views and their bitmap (recycled by the caller after the update), or null when nothing can be drawn. */
    private fun content(
        context: Context, awm: AppWidgetManager, widgetId: Int, entity: WidgetEntity, spec: GraphWidgetSpec,
        data: GraphWidgetCache.Data, state: WidgetState, scale: Float
    ): Pair<RemoteViews, Bitmap>? {
        val series = data.series
        val themed = WidgetTheme.themedContext(context)
        val chartPalette = ChartPalette.from(themed)
        val widgetPalette = WidgetTheme.palette(context)
        val locale = ConfigurationCompat.getLocales(themed.resources.configuration)[0] ?: Locale.getDefault()
        val start = series.minOf { it.t[0] }
        val end = series.maxOf { it.t[it.size - 1] }
        val chart = ChartState(
            series, series.mapTo(LinkedHashSet()) { it.id }, Viewport(start, end),
            locale = locale, is24h = DateFormat.is24HourFormat(context),
            timeFormatters = TimeFormatters { l, skeleton -> DateFormat.getBestDateTimePattern(l, skeleton) }
        )

        val metrics = themed.resources.displayMetrics
        val dp = size(awm, widgetId, themed.resources.configuration)
        val footer = WidgetRenderer.footerText(context, state, entity)
        // the chart view as the layout will make it: the title and footer lines grow with the font scale
        val view = RenderBudget.chartView(dp.width, dp.height, themed.resources.configuration.fontScale, !footer.isNullOrEmpty())
            ?: return null
        val px = RenderBudget.size(view.widthDp, view.heightDp, metrics.density, metrics.widthPixels, metrics.heightPixels, scale)
            ?: return null
        val rtl = TextUtilsCompat.getLayoutDirectionFromLocale(locale) == ViewCompat.LAYOUT_DIRECTION_RTL
        val bitmap = ChartRenderer.render(
            metrics, chartPalette, chart, px.width, px.height, rtl,
            AXIS_SP, RenderBudget.textScale(px.width, px.height, view.widthDp * metrics.density, view.heightDp * metrics.density)
        )

        val views = RemoteViews(context.packageName, R.layout.widget_graph)
        // the same colour as the bitmap's background, so the chart has no visible edge
        views.setInt(R.id.widget_bg, "setColorFilter", chartPalette.surface)
        views.setTextColor(R.id.widget_title, widgetPalette.onSurface)
        views.setTextViewText(R.id.widget_title, entity.entityName)
        views.setImageViewBitmap(R.id.widget_graph, bitmap)
        views.setContentDescription(R.id.widget_graph, description(themed, context, entity, chart, data.range))
        if (footer.isNullOrEmpty()) {
            views.setViewVisibility(R.id.widget_graph_footer, View.GONE)
        } else {
            views.setTextViewText(R.id.widget_graph_footer, footer)
            views.setTextColor(R.id.widget_graph_footer, widgetPalette.notice)
            views.setViewVisibility(R.id.widget_graph_footer, View.VISIBLE)
        }
        views.setOnClickPendingIntent(R.id.widget_container, tapIntent(context, widgetId, entity, spec))
        return views to bitmap
    }

    private fun description(themed: Context, context: Context, entity: WidgetEntity, chart: ChartState, range: GraphRange): String {
        val summary = try {
            ChartSummary.all(chart.drawn, range, AndroidSummaryTexts(themed), AndroidSummaryFormat(context))
        } catch (e: RuntimeException) {
            ""
        }
        return if (summary.isEmpty()) entity.entityName else "${entity.entityName}. $summary"
    }

    private fun size(awm: AppWidgetManager, widgetId: Int, config: Configuration): WidgetDp {
        val o: Bundle = awm.getAppWidgetOptions(widgetId)
        val sizes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            o.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)?.map { WidgetDp(it.width, it.height) }
        else null
        return GraphWidgetSizes.pick(
            sizes,
            o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH), o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH),
            o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT), o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT),
            config.orientation == Configuration.ORIENTATION_LANDSCAPE
        )
    }

    /**
     * Explicit, immutable, one request code per widget. It always goes to [GraphWidgetTapActivity]: the lock setting and the
     * active server are read when the widget is tapped, not baked in here, so the app lock cannot be bypassed by a stale draw.
     */
    private fun tapIntent(context: Context, widgetId: Int, entity: WidgetEntity, spec: GraphWidgetSpec): PendingIntent {
        val intent = Intent(context, GraphWidgetTapActivity::class.java)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            .putExtra(GraphWidgetTap.EXTRA_SERVER_ID, entity.serverId)
            .putExtra(GraphWidgetTap.EXTRA_SERVER_NAME, entity.serverName)
            .putExtra(GraphWidgetTap.EXTRA_IDX, entity.entityIdx)
            .putExtra(GraphWidgetTap.EXTRA_SENSOR, spec.sensor)
            .putExtra(GraphWidgetTap.EXTRA_RANGE, spec.range.param)
            .putExtra(GraphWidgetTap.EXTRA_TITLE, entity.entityName)
        return PendingIntent.getActivity(context, widgetId, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}
