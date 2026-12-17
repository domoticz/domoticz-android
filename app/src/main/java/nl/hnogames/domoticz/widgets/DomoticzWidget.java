package nl.hnogames.domoticz.widgets;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.widget.RemoteViews;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.utils.DeviceIconBinder;
import nl.hnogames.domoticz.widgets.data.WidgetRepository;
import nl.hnogames.domoticz.widgets.database.WidgetDatabase;

/**
 * Flexible widget provider that adapts to all sizes
 * Provides beautiful Material Design 3 UI for Domoticz devices
 */
public class DomoticzWidget extends AppWidgetProvider {
    private static final String TAG = "DomoticzWidget";
    private static final String ACTION_TOGGLE = "nl.hnogames.domoticz.widgets.ACTION_TOGGLE";
    private static final String ACTION_BLIND_STOP = "nl.hnogames.domoticz.widgets.ACTION_BLIND_STOP";
    private static final String EXTRA_WIDGET_ID = "EXTRA_WIDGET_ID";

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);

        // Trigger widget reload on network/connectivity changes so switching between
        // local and remote networks doesn't leave widgets without data.
        try {
            String action = intent != null ? intent.getAction() : null;
            if (action != null && (action.equals("android.net.conn.CONNECTIVITY_CHANGE") ||
                                   action.equals("android.net.wifi.STATE_CHANGE") ||
                                   action.equals("android.net.wifi.WIFI_STATE_CHANGED"))) {
                Log.d(TAG, "Connectivity change detected (" + action + ") - reloading widgets");
                WidgetUpdateHelper.requestImmediateReload(context);
                return; // handled
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed handling connectivity change in widget onReceive", e);
        }

        if (ACTION_TOGGLE.equals(intent.getAction())) {
            int widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
            if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                Log.d(TAG, "Toggle action received for widget ID: " + widgetId);
                toggleDevice(context, widgetId);
            }
        } else if (ACTION_BLIND_STOP.equals(intent.getAction())) {
            int widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
            if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                Log.d(TAG, "Blind stop action received for widget ID: " + widgetId);
                blindStopAction(context, widgetId);
            }
        }
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        super.onUpdate(context, appWidgetManager, appWidgetIds);

        Log.d(TAG, "onUpdate called for " + appWidgetIds.length + " widgets");
        for (int widgetId : appWidgetIds) {
            Log.d(TAG, "Updating widget ID: " + widgetId);
            updateAppWidget(context, appWidgetManager, widgetId);
        }
    }

    @Override
    public void onDeleted(Context context, int[] appWidgetIds) {
        super.onDeleted(context, appWidgetIds);

        Log.d(TAG, "onDeleted called for " + appWidgetIds.length + " widgets");
        WidgetRepository repository = getRepository(context);
        for (int widgetId : appWidgetIds) {
            Log.d(TAG, "Deleting widget ID: " + widgetId);
            repository.deleteWidget(widgetId);
        }
    }

    @Override
    public void onEnabled(Context context) {
        super.onEnabled(context);
        Log.d(TAG, "Widget enabled - first widget added to home screen");
    }

    @Override
    public void onDisabled(Context context) {
        super.onDisabled(context);
        Log.d(TAG, "Widget disabled - last widget removed from home screen");
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager appWidgetManager,
                                         int appWidgetId, Bundle newOptions) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions);

        int minWidth = newOptions.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
        int minHeight = newOptions.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT);
        Log.d(TAG, "Widget " + appWidgetId + " size changed to: " + minWidth + "x" + minHeight);

        updateAppWidget(context, appWidgetManager, appWidgetId);
    }

    public static void updateAppWidget(Context context, AppWidgetManager appWidgetManager, int widgetId) {
        Log.d(TAG, "updateAppWidget called for widget ID: " + widgetId);
        WidgetRepository repository = getRepository(context);

        repository.getWidgetData(widgetId, data -> {
            Log.d(TAG, "Widget data received for ID " + widgetId + ", data is null: " + (data == null));

            if (data == null) {
                Log.w(TAG, "No widget configuration found for ID " + widgetId + ", showing empty view");
                // Show empty/configuration needed view
                RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_empty);

                // Set click to open configuration
                Intent configIntent = new Intent(context, WidgetConfigActivity.class);
                configIntent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
                configIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                PendingIntent configPendingIntent = PendingIntent.getActivity(context, widgetId, configIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                views.setOnClickPendingIntent(R.id.widget_container, configPendingIntent);

                appWidgetManager.updateAppWidget(widgetId, views);
                return;
            }

            Log.d(TAG, "Creating widget view for ID " + widgetId);
            // Determine layout based on widget size
            RemoteViews views = createWidgetView(context, widgetId, data, appWidgetManager);
            appWidgetManager.updateAppWidget(widgetId, views);
            Log.d(TAG, "Widget updated successfully for ID " + widgetId);
        });
    }

    private static RemoteViews createWidgetView(Context context, int widgetId,
                                               WidgetRepository.WidgetData data,
                                               AppWidgetManager appWidgetManager) {
        // Get widget dimensions
        Bundle options = appWidgetManager.getAppWidgetOptions(widgetId);
        int minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
        int minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT);

        // Choose layout based on aspect ratio and size
        WidgetSizing.Layout layout = WidgetSizing.layoutFor(minWidth, minHeight);
        int layoutId;
        switch (layout) {
            case TINY:
                layoutId = R.layout.widget_tiny;
                break;
            case COMPACT:
                layoutId = R.layout.widget_compact;
                break;
            case MEDIUM:
                layoutId = R.layout.widget_medium;
                break;
            case STANDARD:
                layoutId = R.layout.widget_standard;
                break;
            default:
                layoutId = R.layout.widget_detailed;
                break;
        }

        Log.d(TAG, "Using " + layout + " layout for widget " + widgetId +
            " (size: " + minWidth + "x" + minHeight + ", aspect ratio: " +
            String.format("%.2f", WidgetSizing.aspectRatio(minWidth, minHeight)) + ")");

        RemoteViews views = new RemoteViews(context.getPackageName(), layoutId);

        // Populate widget data
        populateWidgetData(context, views, data, widgetId);

        // Tiny 1x1 layout has no room for a toggle button — ensure it stays hidden
        if (layoutId == R.layout.widget_tiny) {
            views.setViewVisibility(R.id.widget_toggle_button, android.view.View.GONE);
        }

        return views;
    }

    private static void populateWidgetData(Context context, RemoteViews views,
                                          WidgetRepository.WidgetData data, int widgetId) {
        // Earlier builds dimmed off icons with setImageAlpha(128) and the host keeps that value on the
        // view, so always reset it to opaque (device and scene widgets).
        views.setInt(R.id.widget_icon, "setImageAlpha", 255);
        Log.d(TAG, "Populating widget data - Device: " + (data.deviceInfo != null) +
            ", IsScene: " + (data.config != null && data.config.isScene) +
            ", Config: " + (data.config != null ? data.config.entityName : "null"));

        if (data.deviceInfo != null) {
            // Device widget
            WidgetContent content = WidgetContent.of(data.deviceInfo, WidgetLabels.from(context));
            String deviceName = content.getTitle();
            String deviceStatus = content.getStatus();
            int deviceIcon = content.getIconRes();

            Log.d(TAG, "Device widget - Name: " + deviceName + ", Status: " + deviceStatus +
                ", Icon: " + deviceIcon + ", Type: " + data.deviceInfo.getType());

            views.setTextViewText(R.id.widget_title, deviceName);
            views.setTextViewText(R.id.widget_status, deviceStatus);
            // The widget background (widget_background.xml) is a 30-40% translucent black gradient, so the icon is
            // always light: white when on, translucent white when off. Rendered here because the host process
            // cannot resolve the vector's theme-attribute tint.
            android.graphics.Bitmap iconBitmap = DeviceIconBinder.renderTinted(context, deviceIcon,
                androidx.core.content.ContextCompat.getColor(context,
                    content.isOn() ? R.color.widget_icon_on : R.color.widget_icon_off),
                Math.round(48 * context.getResources().getDisplayMetrics().density));
            if (iconBitmap != null)
                views.setImageViewBitmap(R.id.widget_icon, iconBitmap);
            else
                views.setImageViewResource(R.id.widget_icon, R.mipmap.ic_launcher);

            // Populate extra info for larger widgets
            populateExtraInfo(views, content);

            WidgetButtonKind buttonType = WidgetActions.buttonKind(data.deviceInfo);

            // Hide all buttons by default
            views.setViewVisibility(R.id.widget_toggle_button, android.view.View.GONE);

            if (buttonType == WidgetButtonKind.SINGLE) {
                // Single toggle button - make icon clickable for toggle
                Intent toggleIntent = new Intent(context, DomoticzWidget.class);
                toggleIntent.setAction(ACTION_TOGGLE);
                toggleIntent.putExtra(EXTRA_WIDGET_ID, widgetId);
                PendingIntent togglePendingIntent = PendingIntent.getBroadcast(context, widgetId,
                    toggleIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                views.setOnClickPendingIntent(R.id.widget_icon, togglePendingIntent);
                Log.d(TAG, "Made icon clickable for single toggle: " + deviceName);
            } else if (buttonType == WidgetButtonKind.ON_OFF) {
                // On/Off buttons - make icon clickable for toggle
                Intent toggleIntent = new Intent(context, DomoticzWidget.class);
                toggleIntent.setAction(ACTION_TOGGLE);
                toggleIntent.putExtra(EXTRA_WIDGET_ID, widgetId);
                PendingIntent togglePendingIntent = PendingIntent.getBroadcast(context, widgetId,
                    toggleIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                views.setOnClickPendingIntent(R.id.widget_icon, togglePendingIntent);
                Log.d(TAG, "Made icon clickable for on/off toggle: " + deviceName);
            } else if (buttonType == WidgetButtonKind.BLIND_STOP) {
                // Blinds with 3 buttons (up/stop/down)
                // Make icon toggle up/down based on current state
                Intent toggleIntent = new Intent(context, DomoticzWidget.class);
                toggleIntent.setAction(ACTION_TOGGLE);
                toggleIntent.putExtra(EXTRA_WIDGET_ID, widgetId);
                PendingIntent togglePendingIntent = PendingIntent.getBroadcast(context, widgetId,
                    toggleIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                views.setOnClickPendingIntent(R.id.widget_icon, togglePendingIntent);

                // Show stop button for blinds
                views.setViewVisibility(R.id.widget_toggle_button, android.view.View.VISIBLE);
                views.setImageViewResource(R.id.widget_toggle_button, android.R.drawable.ic_media_pause);
                views.setInt(R.id.widget_toggle_button, "setColorFilter", 0xFFFF9800); // Orange for stop

                Intent stopIntent = new Intent(context, DomoticzWidget.class);
                stopIntent.setAction(ACTION_BLIND_STOP);
                stopIntent.putExtra(EXTRA_WIDGET_ID, widgetId);
                PendingIntent stopPendingIntent = PendingIntent.getBroadcast(context, widgetId + 7777,
                    stopIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                views.setOnClickPendingIntent(R.id.widget_toggle_button, stopPendingIntent);
                Log.d(TAG, "Made icon clickable for blind toggle and added stop button: " + deviceName);
            } else {
                // Not toggleable - icon click opens app (no button)
                Intent intent = new Intent(context, nl.hnogames.domoticz.MainActivity.class);
                PendingIntent pendingIntent = PendingIntent.getActivity(context, widgetId, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                views.setOnClickPendingIntent(R.id.widget_icon, pendingIntent);
            }

            // Container always opens app
            Intent intent = new Intent(context, nl.hnogames.domoticz.MainActivity.class);
            PendingIntent pendingIntent = PendingIntent.getActivity(context, widgetId, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            views.setOnClickPendingIntent(R.id.widget_container, pendingIntent);

        } else {
            // No device data - show config name as fallback
            Log.w(TAG, "No device or scene info available! Using fallback data from config.");

            if (data.config != null && data.config.entityName != null) {
                views.setTextViewText(R.id.widget_title, data.config.entityName);
                views.setTextViewText(R.id.widget_status, "Loading...");
                views.setImageViewResource(R.id.widget_icon, R.mipmap.ic_launcher);
                Log.d(TAG, "Showing loading state with entity name: " + data.config.entityName);
            } else {
                views.setTextViewText(R.id.widget_title, "No Data");
                views.setTextViewText(R.id.widget_status, "Tap to configure");
                views.setImageViewResource(R.id.widget_icon, R.mipmap.ic_launcher);
            }

            // Hide toggle button
            views.setViewVisibility(R.id.widget_toggle_button, android.view.View.GONE);

            // Set click to open app
            Intent intent = new Intent(context, nl.hnogames.domoticz.MainActivity.class);
            PendingIntent pendingIntent = PendingIntent.getActivity(context, widgetId, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            views.setOnClickPendingIntent(R.id.widget_container, pendingIntent);
        }
    }

    /**
     * Populate extra information fields for larger widgets
     * Only shows ADDITIONAL data that's not already in the main status
     */
    private static void populateExtraInfo(RemoteViews views, WidgetContent content) {
        // Show extra info if we have any
        try {
            if (content.getExtra() != null) {
                views.setTextViewText(R.id.widget_extra_info, content.getExtra());
                views.setViewVisibility(R.id.widget_extra_info, android.view.View.VISIBLE);
            } else {
                views.setViewVisibility(R.id.widget_extra_info, android.view.View.GONE);
            }
        } catch (Exception e) {
            // widget_extra_info doesn't exist in this layout (compact widget)
            Log.d(TAG, "widget_extra_info not available in this layout");
        }

        // Last update time (only for detailed layout)
        try {
            if (content.getLastUpdate() != null) {
                views.setTextViewText(R.id.widget_last_update, content.getLastUpdate());
                views.setViewVisibility(R.id.widget_last_update, android.view.View.VISIBLE);
            } else {
                views.setViewVisibility(R.id.widget_last_update, android.view.View.GONE);
            }
        } catch (Exception e) {
            // widget_last_update doesn't exist in this layout
            Log.d(TAG, "widget_last_update not available in this layout");
        }
    }

    /**
     * Toggle a device on/off
     */
    private static void toggleDevice(Context context, int widgetId) {
        Log.d(TAG, "Toggling device for widget ID: " + widgetId);
        WidgetRepository repository = getRepository(context);

        repository.getWidgetData(widgetId, data -> {
            if (data == null || data.deviceInfo == null) {
                Log.w(TAG, "Cannot toggle - no device data for widget " + widgetId);
                return;
            }

            nl.hnogames.domoticzapi.Containers.DevicesInfo device = data.deviceInfo;
            int switchType = device.getSwitchTypeVal();

            Log.d(TAG, "Toggle device: " + device.getName() + ", switchType=" + switchType);

            WidgetCommand command = WidgetActions.toggleCommand(device);
            int idx = device.getIdx();
            int jsonUrl = command.getJsonUrl();
            int jsonAction = command.getJsonAction();

            Log.d(TAG, "Executing action: idx=" + idx + ", url=" + jsonUrl + ", action=" + jsonAction);

            // Perform the action
            nl.hnogames.domoticz.helpers.StaticHelper.getDomoticz(context).setAction(
                idx, jsonUrl, jsonAction, 0, null,
                new nl.hnogames.domoticzapi.Interfaces.setCommandReceiver() {
                    @Override
                    public void onReceiveResult(String result) {
                        Log.d(TAG, "Toggle successful for device: " + device.getName() + ", result: " + result);
                        // Update the widget to reflect the new state
                        AppWidgetManager appWidgetManager = AppWidgetManager.getInstance(context);
                        updateAppWidget(context, appWidgetManager, widgetId);
                    }

                    @Override
                    public void onError(Exception error) {
                        Log.e(TAG, "Toggle failed for device: " + device.getName(), error);
                        // Still update the widget in case server state changed
                        AppWidgetManager appWidgetManager = AppWidgetManager.getInstance(context);
                        updateAppWidget(context, appWidgetManager, widgetId);
                    }
                });
        });
    }

    /**
     * Stop a blind device
     */
    private static void blindStopAction(Context context, int widgetId) {
        Log.d(TAG, "Blind stop action for widget ID: " + widgetId);
        WidgetRepository repository = getRepository(context);

        repository.getWidgetData(widgetId, data -> {
            if (data == null || data.deviceInfo == null) {
                Log.w(TAG, "Cannot stop blind - no device data for widget " + widgetId);
                return;
            }

            nl.hnogames.domoticzapi.Containers.DevicesInfo device = data.deviceInfo;
            int idx = device.getIdx();

            Log.d(TAG, "Stopping blind device: " + device.getName() + ", idx=" + idx);

            // Perform the stop action
            nl.hnogames.domoticz.helpers.StaticHelper.getDomoticz(context).setAction(
                idx,
                WidgetActions.stopCommand().getJsonUrl(),
                WidgetActions.stopCommand().getJsonAction(),
                0,
                null,
                new nl.hnogames.domoticzapi.Interfaces.setCommandReceiver() {
                    @Override
                    public void onReceiveResult(String result) {
                        Log.d(TAG, "Blind stop successful for device: " + device.getName() + ", result: " + result);
                        // Update the widget to reflect the new state
                        AppWidgetManager appWidgetManager = AppWidgetManager.getInstance(context);
                        updateAppWidget(context, appWidgetManager, widgetId);
                    }

                    @Override
                    public void onError(Exception error) {
                        Log.e(TAG, "Blind stop failed for device: " + device.getName(), error);
                        // Still update the widget in case server state changed
                        AppWidgetManager appWidgetManager = AppWidgetManager.getInstance(context);
                        updateAppWidget(context, appWidgetManager, widgetId);
                    }
                });
        });
    }

    private static WidgetRepository getRepository(Context context) {
        WidgetDatabase db = WidgetDatabase.getInstance(context);
        return new WidgetRepository(context, db.widgetDao());
    }
}
