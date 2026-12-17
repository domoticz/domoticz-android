package nl.hnogames.domoticz.widgets;

import androidx.activity.EdgeToEdge;
import nl.hnogames.domoticz.utils.InsetsUtil;
import static android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID;
import static android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID;

import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import nl.hnogames.domoticz.theme.ThemeManager;

import java.util.ArrayList;
import java.util.List;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticz.utils.UsefulBits;
import nl.hnogames.domoticz.widgets.data.WidgetEntity;
import nl.hnogames.domoticz.widgets.data.WidgetStore;
import nl.hnogames.domoticzapi.Containers.ServerInfo;
import nl.hnogames.domoticzapi.Containers.DevicesInfo;
import nl.hnogames.domoticzapi.DomoticzValues;
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver;

/**
 * Widget configuration activity
 * Material Design interface for selecting devices/scenes
 */
public class WidgetConfigActivity extends AppCompatActivity {
    private static final String TAG = "WidgetConfigActivity";

    private int widgetId = INVALID_APPWIDGET_ID;

    private ListView itemListView;
    private ProgressBar progressBar;
    private Button btnSave;
    private EditText itemSearchEdit;

    private List<DevicesInfo> allItems = new ArrayList<>();
    private List<DevicesInfo> filteredItems = new ArrayList<>();
    private int selectedIdx = -1;
    private String selectedName = "";
    private boolean selectedIsScene = false;
    private String selectedJson = null;

    private CheckmarkAdapter itemAdapter;
    private View upsellGroup;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Apply the selected theme before the window is created
        ThemeManager.apply(this);
        EdgeToEdge.enable(this);
        ThemeManager.updateStatusBarContrast(this);
        super.onCreate(savedInstanceState);

        setResult(RESULT_CANCELED);
        setContentView(R.layout.widget_config);
        InsetsUtil.padFullScreenForm(((android.view.ViewGroup) findViewById(android.R.id.content)).getChildAt(0));

        // Get widget ID
        Intent intent = getIntent();
        Bundle extras = intent.getExtras();
        if (extras != null) {
            widgetId = extras.getInt(EXTRA_APPWIDGET_ID, INVALID_APPWIDGET_ID);
        }

        if (widgetId == INVALID_APPWIDGET_ID) {
            finish();
            return;
        }

        // Initialize views
        itemListView = findViewById(R.id.item_list);
        progressBar = findViewById(R.id.progress_bar);
        btnSave = findViewById(R.id.btn_save);
        itemSearchEdit = findViewById(R.id.item_search);

        btnSave.setEnabled(false);
        btnSave.setOnClickListener(v -> saveConfiguration());

        upsellGroup = findViewById(R.id.upsell_group);
        findViewById(R.id.btn_upgrade).setOnClickListener(v ->
            UsefulBits.openPremiumAppStore(this, premium -> {
                if (premium) {
                    upsellGroup.setVisibility(View.GONE);
                    WidgetUpdateHelper.requestImmediateReload(getApplicationContext());
                    loadDevicesAndScenes();
                }
            }));

        // Widgets are premium only. The user is in the app, so wait for the entitlement lookup (5 s at most).
        // FREE: upsell, RESULT_CANCELED stays so no widget is placed, and no saved config is touched.
        // UNKNOWN (offline, lookup failed or timed out): configuring is allowed, so a paying user is never
        // locked out; the provider still shows the cache read-only until the status is known.
        progressBar.setVisibility(View.VISIBLE);
        WidgetEntitlement.resolve(status -> runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (WidgetGate.configBlocked(status)) {
                progressBar.setVisibility(View.GONE);
                upsellGroup.setVisibility(View.VISIBLE);
            } else {
                loadDevicesAndScenes();
            }
        }));
    }

    private void loadDevicesAndScenes() {
        progressBar.setVisibility(View.VISIBLE);

        // Load all devices (including scenes and groups)
        StaticHelper.getDomoticz(this).getDevices(new DevicesReceiver() {
            @Override
            public void onReceiveDevices(ArrayList<DevicesInfo> mDevicesInfo) {
                allItems = mDevicesInfo != null ? mDevicesInfo : new ArrayList<>();
                Log.d(TAG, "Loaded " + allItems.size() + " items (devices, scenes, and groups)");
                displayData();
            }

            @Override
            public void onReceiveDevice(DevicesInfo device) {
                // Not used
            }

            @Override
            public void onError(Exception error) {
                Log.e(TAG, "Error loading items", error);
                Toast.makeText(WidgetConfigActivity.this,
                    "Error loading items: " + error.getMessage(), Toast.LENGTH_SHORT).show();
                displayData();
            }
        }, 0, null);
    }

    private void displayData() {
        progressBar.setVisibility(View.GONE);

        // Initialize filtered list
        filteredItems = new ArrayList<>(allItems);

        if (!allItems.isEmpty()) {
            itemSearchEdit.setVisibility(View.VISIBLE);

            updateItemList();

            // Set up search functionality
            itemSearchEdit.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    filterItems(s.toString());
                }

                @Override
                public void afterTextChanged(Editable s) {}
            });

            itemListView.setOnItemClickListener((parent, view, position, id) -> {
                DevicesInfo item = filteredItems.get(position);
                selectedIdx = item.getIdx();
                selectedName = item.getName();
                selectedJson = item.getJsonObject();

                // Check if it's a scene or group
                String type = item.getType();
                selectedIsScene = (type != null &&
                    (type.equals(DomoticzValues.Scene.Type.SCENE) ||
                     type.equals(DomoticzValues.Scene.Type.GROUP)));

                btnSave.setEnabled(true);

                // Update checkmark display
                itemAdapter.setSelectedPosition(position);

                Log.d(TAG, "Selected item: " + selectedName + " (idx: " + selectedIdx +
                    ", isScene: " + selectedIsScene + ")");
            });
        } else {
            itemSearchEdit.setVisibility(View.GONE);
            itemListView.setVisibility(View.GONE);
        }
    }

    private void filterItems(String query) {
        filteredItems.clear();
        if (query.isEmpty()) {
            filteredItems.addAll(allItems);
        } else {
            String lowerCaseQuery = query.toLowerCase();
            for (DevicesInfo item : allItems) {
                if (item.getName().toLowerCase().contains(lowerCaseQuery)) {
                    filteredItems.add(item);
                }
            }
        }
        updateItemList();
    }

    private void updateItemList() {
        List<String> itemNames = new ArrayList<>();
        for (DevicesInfo item : filteredItems) {
            itemNames.add(item.getName());
        }
        itemAdapter = new CheckmarkAdapter(this, itemNames);
        itemListView.setAdapter(itemAdapter);
    }

    private void saveConfiguration() {
        if (selectedIdx == -1) {
            Toast.makeText(this, "Please select a device or scene", Toast.LENGTH_SHORT).show();
            return;
        }

        Log.d(TAG, "Saving widget config - ID: " + widgetId + ", Device/Scene: " + selectedName +
            " (idx: " + selectedIdx + "), isScene: " + selectedIsScene);

        // Pin the widget to the server it was picked on, and start it with the picked device's data
        ServerInfo server = StaticHelper.getServerUtil(this).getActiveServer();
        long now = System.currentTimeMillis();
        WidgetEntity entity = new WidgetEntity(widgetId, selectedIdx, selectedName, "",
            selectedIsScene, "auto", "auto", now, null, null);
        entity.serverId = server.getServerUniqueId();
        entity.serverName = server.getServerName();
        if (selectedJson != null && !selectedJson.isEmpty()) {
            entity.cacheJson = selectedJson;
            entity.cachedAt = now;
        }

        WidgetStore.save(
            this,
            entity,
            () -> {
                // Trigger widget update; wrap in try-catch so setResult/finish always run
                // even if something goes wrong with the async update kick-off
                try {
                    AppWidgetManager appWidgetManager = AppWidgetManager.getInstance(this);
                    if (appWidgetManager != null) {
                        DomoticzWidget.updateAppWidget(this, appWidgetManager, widgetId);
                    }
                } catch (Exception e) {
                    Log.e(TAG, "Error triggering widget update after save (widget will refresh on next cycle)", e);
                }

                // Return success to the launcher so the widget is placed on the home screen
                Intent resultValue = new Intent();
                resultValue.putExtra(EXTRA_APPWIDGET_ID, widgetId);
                setResult(RESULT_OK, resultValue);
                finish();
            }
        );
    }

    /**
     * Custom adapter for list items with checkmark indicator
     */
    private static class CheckmarkAdapter extends ArrayAdapter<String> {
        private int selectedPosition = -1;

        public CheckmarkAdapter(@NonNull Context context, @NonNull List<String> items) {
            super(context, R.layout.widget_device_list_item, R.id.device_name, items);
        }

        public void setSelectedPosition(int position) {
            selectedPosition = position;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
            View view = super.getView(position, convertView, parent);

            ImageView checkIndicator = view.findViewById(R.id.check_indicator);
            if (checkIndicator != null) {
                checkIndicator.setVisibility(position == selectedPosition ? View.VISIBLE : View.GONE);
            }

            return view;
        }
    }
}
