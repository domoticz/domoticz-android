
package nl.hnogames.domoticz;

import nl.hnogames.domoticz.ui.message.MessageKind;
import nl.hnogames.domoticz.ui.message.AppMessages;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.MenuItem;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.StringRes;
import androidx.appcompat.widget.Toolbar;
import androidx.core.app.NavUtils;
import androidx.fragment.app.Fragment;


import nl.hnogames.domoticz.app.AppCompatAssistActivity;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.utils.UsefulBits;
import nl.hnogames.domoticz.welcome.SetupServerSettings;
import nl.hnogames.domoticz.welcome.WelcomePage3;
import nl.hnogames.domoticz.ui.dialog.DialogFactory;
import nl.hnogames.domoticzapi.Utils.ServerUtil;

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
            AppMessages.show(this, R.string.server_must_be_unique, MessageKind.ERROR);
        } else {
            setResult(RESULT_OK);
            super.finish();
        }
    }

    /**
     * Message for a refused server list operation.
     */
    @StringRes
    public static int errorMessage(ServerUtil.Result result) {
        switch (result) {
            case DUPLICATE_NAME:
                return R.string.server_must_be_unique;
            case LAST_SERVER:
                return R.string.remove_last_server;
            case ACTIVE_SERVER:
                return R.string.server_active_cannot_disable;
            case NOT_FOUND:
                return R.string.server_no_longer_exists;
            default:
                return R.string.server_list_damaged;
        }
    }
}