package nl.hnogames.domoticz.widgets;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.util.Log;

/**
 * Helper to trigger widget reloads from the app (on open, after a purchase, on a network change).
 */
public class WidgetUpdateHelper {
    private static final String TAG = "WidgetUpdateHelper";

    /**
     * Refresh all widgets via WorkManager. Forced: bypasses the 60 s debounce, as these callers are a user action or
     * a purchase (a REPLACE of the pending work keeps repeated calls cheap).
     */
    public static void requestImmediateReload(Context context) {
        Log.d(TAG, "Requesting immediate widget reload");
        redrawFromCache(context, true);
        WidgetScheduler.refreshNow(context, true);
    }

    /**
     * Same, for callers that run often (the app coming to the front, a finished config load): the 60 s debounce applies
     * to the fetch, so only a widget that has not been tried for a minute is fetched again.
     */
    public static void requestReload(Context context) {
        Log.d(TAG, "Requesting widget reload");
        redrawFromCache(context, false);
        WidgetScheduler.refreshNow(context, false);
    }

    /**
     * Redraws the widgets from the cache, without a fetch and without the throttle: the app theme or night mode
     * changed, so every widget has to pick up the new colours at once.
     */
    public static void redrawNow(Context context) {
        redrawFromCache(context, true);
    }

    /**
     * Draws the widgets from the cache at once, so a new state (a purchase, another server) shows without waiting for
     * the worker, which needs a network. Nothing happens when no widget is placed. Non-forced calls within a few
     * seconds of the last redraw are skipped (resume and the finished config load both call this).
     */
    private static void redrawFromCache(Context context, boolean force) {
        if (!WidgetRedrawThrottle.tryAcquire(force)) return;
        try {
            Context app = context.getApplicationContext();
            int[] ids = AppWidgetManager.getInstance(app).getAppWidgetIds(new ComponentName(app, DomoticzWidget.class));
            if (ids.length > 0) WidgetRefresher.redraw(app, ids, null, null);
        } catch (Exception e) {
            Log.w(TAG, "Redrawing the widgets from the cache failed", e);
        }
    }
}
