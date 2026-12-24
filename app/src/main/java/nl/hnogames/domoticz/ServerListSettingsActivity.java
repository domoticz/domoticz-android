
package nl.hnogames.domoticz;

import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.ListView;
import android.widget.TextView;

import androidx.appcompat.widget.Toolbar;
import androidx.coordinatorlayout.widget.CoordinatorLayout;

import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;

import nl.hnogames.domoticz.adapters.ServerAdapter;
import nl.hnogames.domoticz.app.AppCompatAssistActivity;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticz.interfaces.ServerClickListener;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.utils.UsefulBits;
import nl.hnogames.domoticzapi.Containers.ServerInfo;
import nl.hnogames.domoticzapi.Utils.ServerUtil;


public class ServerListSettingsActivity extends AppCompatAssistActivity {

    @SuppressWarnings("FieldCanBeLocal")
    private final int REQUEST_ADD_SERVER = 54;
    private final int REQUEST_EDIT_SERVER = 55;

    @SuppressWarnings("unused")
    private final String TAG = ServerListSettingsActivity.class.getSimpleName();
    private CoordinatorLayout coordinatorLayout;
    private ServerAdapter adapter;
    private ArrayList<ServerInfo> mServerList;
    private Toolbar toolbar;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SharedPrefUtil mSharedPrefs = new SharedPrefUtil(this);

        if (!UsefulBits.isEmpty(mSharedPrefs.getDisplayLanguage()))
            UsefulBits.setDisplayLanguage(this, mSharedPrefs.getDisplayLanguage());

        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_server_settings);
        toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        if (getSupportActionBar() != null)
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        this.setTitle(R.string.server_settings);

        coordinatorLayout = findViewById(R.id.coordinatorLayout);
        createListView();
    }

    private void createListView() {
        mServerList = StaticHelper.getServerUtil(getApplicationContext()).getServerList();
        adapter = new ServerAdapter(this, mServerList, new ServerClickListener() {
            @Override
            public boolean onEnableClick(ServerInfo server, boolean checked) {
                ServerUtil.Result result = StaticHelper.getServerUtil(getApplicationContext())
                        .setServerEnabled(server.getServerUniqueId(), server.getServerName(), checked);
                if (result != ServerUtil.Result.OK)
                    UsefulBits.showSnackbar(ServerListSettingsActivity.this, coordinatorLayout,
                            getString(ServerSettingsActivity.errorMessage(result)), Snackbar.LENGTH_SHORT);
                // the stored list was read again, so show that one
                coordinatorLayout.post(ServerListSettingsActivity.this::createListView);
                return false;
            }

            @Override
            public void onRemoveClick(ServerInfo server) {
                showRemoveSnackbar(server);
            }
        });

        ListView listView = findViewById(R.id.listView);
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((adapterView, view, item, id) -> {
            String servername = String.valueOf(((TextView) view.findViewById(R.id.server_name)).getText());
            boolean active = false;
            for (ServerInfo s : mServerList) {
                if (s.getServerName().equals(servername)) {
                    if (StaticHelper.getServerUtil(getApplicationContext()).getActiveServer().getServerName().equals(servername)) {
                        active = true;
                        break;
                    }
                }
            }

            showEditServerActivity(servername, active);
        });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode == RESULT_OK) {
            createListView(); //reload total list
        }
    }

    private void showRemoveSnackbar(final ServerInfo serverInfo) {
        ServerUtil.Result result = StaticHelper.getServerUtil(getApplicationContext())
                .deleteServer(serverInfo.getServerUniqueId(), serverInfo.getServerName());
        String message = result == ServerUtil.Result.OK
                ? String.format(getString(R.string.something_deleted), getString(R.string.server))
                : getString(ServerSettingsActivity.errorMessage(result));
        createListView();
        UsefulBits.showSnackbar(this, coordinatorLayout, message, Snackbar.LENGTH_SHORT);
    }

    public void showAddServerActivity() {
        Intent i = new Intent(ServerListSettingsActivity.this, ServerSettingsActivity.class);
        //noinspection SpellCheckingInspection
        i.putExtra("ADDSERVER", true);
        startActivityForResult(i, REQUEST_ADD_SERVER);
    }

    public void showEditServerActivity(String name, boolean active) {
        Intent i = new Intent(ServerListSettingsActivity.this, ServerSettingsActivity.class);
        i.putExtra("ADDSERVER", false);
        i.putExtra("SERVERNAME", name);
        i.putExtra("SERVERACTIVE", active);
        startActivityForResult(i, REQUEST_EDIT_SERVER);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        try {
            getMenuInflater().inflate(R.menu.menu_server, menu);
        } catch (Exception ex) {
            ex.printStackTrace();
        }
        return super.onCreateOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int itemId = item.getItemId();
        if (itemId == android.R.id.home) {
            finish();
            return true;
        } else if (itemId == R.id.action_add) {
            showAddServerActivity();
            return true;
        }

        return super.onOptionsItemSelected(item);
    }
}