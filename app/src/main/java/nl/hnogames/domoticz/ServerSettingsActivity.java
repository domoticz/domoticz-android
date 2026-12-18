
package nl.hnogames.domoticz;

import android.content.DialogInterface;
import android.os.Bundle;
import android.view.MenuItem;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.widget.Toolbar;
import androidx.core.app.NavUtils;
import androidx.fragment.app.Fragment;


import nl.hnogames.domoticz.app.AppCompatAssistActivity;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.utils.UsefulBits;
import nl.hnogames.domoticz.welcome.SetupServerSettings;
import nl.hnogames.domoticz.welcome.WelcomePage3;
import nl.hnogames.domoticz.ui.dialog.DialogFactory;

public class ServerSettingsActivity extends AppCompatAssistActivity {

    @SuppressWarnings("unused")
    private static final int WELCOME_WIZARD = 1;
    @SuppressWarnings("unused")
    private static final int SETTINGS = 2;

    private String updateName = "";
    private boolean addNew = false;
    private boolean activeServer = false;
    private Toolbar toolbar;


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SharedPrefUtil mSharedPrefs = new SharedPrefUtil(this);

        if (!UsefulBits.isEmpty(mSharedPrefs.getDisplayLanguage()))
            UsefulBits.setDisplayLanguage(this, mSharedPrefs.getDisplayLanguage());

        super.onCreate(savedInstanceState);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (addNew) {
                    DialogFactory.confirm(ServerSettingsActivity.this, R.string.dont_save_new_server, R.string.are_you_sure,
                            R.string.yes, R.string.cancel, ServerSettingsActivity.this::ServerCancel, null, true, R.drawable.error_outline_24px);
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });

        setContentView(R.layout.activity_graph);
        toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        Bundle extras = getIntent().getExtras();
        if (extras != null) //noinspection SpellCheckingInspection
        {
            addNew = extras.getBoolean("ADDSERVER");
            updateName = extras.getString("SERVERNAME");
            activeServer = extras.getBoolean("SERVERACTIVE");
        }

        if (getSupportActionBar() != null)
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        if (savedInstanceState == null) {
            if (!addNew && UsefulBits.isEmpty(updateName)) {
                Fragment serverSettings = WelcomePage3.newInstance(SETTINGS);
                getSupportFragmentManager().beginTransaction()
                        .replace(R.id.main, serverSettings)
                        .commit();
            } else {
                SetupServerSettings serverSettings = SetupServerSettings.newInstance(SETTINGS);

                if (!UsefulBits.isEmpty(updateName)) {
                    Bundle data = new Bundle();
                    data.putString("SERVERNAME", updateName);
                    data.putBoolean("SERVERACTIVE", activeServer);
                    serverSettings.setArguments(data);
                }

                getSupportFragmentManager().beginTransaction()
                        .replace(R.id.main, serverSettings)
                        .commit();
            }
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case android.R.id.home:
                if (!addNew)
                    NavUtils.navigateUpFromSameTask(this);
                else {
                    setResult(RESULT_CANCELED);
                    super.finish();
                }
                return true;
        }
        return super.onOptionsItemSelected(item);
    }

    public void ServerCancel() {
        setResult(RESULT_CANCELED);
        super.finish();
    }

    public void ServerAdded(Boolean added) {
        if (!added) {
            Toast.makeText(this, R.string.server_must_be_unique, Toast.LENGTH_SHORT).show();
        } else {
            setResult(RESULT_OK);
            super.finish();
        }
    }
}