package nl.hnogames.domoticz.service;

import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

import nl.hnogames.domoticz.utils.WidgetUtils;
import nl.hnogames.domoticz.widgets.DomoticzWidget;
import nl.hnogames.domoticz.widgets.WidgetRefresher;

public class UpdateReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) {
            // Refresh your widgets here
            WidgetUtils.RefreshWidgets(context.getApplicationContext());
            // buttons drawn by an older version still point at the old component: redraw them from the cache now,
            // without waiting for the network-constrained worker
            final Context app = context.getApplicationContext();
            final int[] ids = AppWidgetManager.getInstance(app)
                    .getAppWidgetIds(new ComponentName(app, DomoticzWidget.class));
            if (ids.length > 0) {
                final PendingResult pending = goAsync();
                WidgetRefresher.redraw(app, ids, pending::finish, null);
            }
        }
    }
}