package nl.hnogames.domoticz.widgets;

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
        WidgetScheduler.refreshNow(context, true);
    }
}
