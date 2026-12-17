package nl.hnogames.domoticz.utils;

import android.content.Context;

import nl.hnogames.domoticz.widgets.WidgetScheduler;

public class WidgetUtils {
    /** Boot and app update: a debounced background refresh through WorkManager (no broadcast). */
    public static void RefreshWidgets(Context context) {
        if (context == null)
            return;
        WidgetScheduler.refreshNow(context, false);
    }
}