
package nl.hnogames.domoticz;

import android.os.Bundle;
import android.os.CountDownTimer;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.Toolbar;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.snackbar.Snackbar;

import nl.hnogames.domoticz.app.AppCompatAssistActivity;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.utils.UsefulBits;
import nl.hnogames.domoticzapi.Containers.ServerUpdateInfo;
import nl.hnogames.domoticzapi.Containers.VersionInfo;
import nl.hnogames.domoticzapi.Interfaces.DownloadUpdateServerReceiver;
import nl.hnogames.domoticzapi.Interfaces.UpdateDomoticzServerReceiver;
import nl.hnogames.domoticzapi.Interfaces.UpdateDownloadReadyReceiver;
import nl.hnogames.domoticzapi.Interfaces.UpdateVersionReceiver;
import nl.hnogames.domoticzapi.Interfaces.VersionReceiver;
import nl.hnogames.domoticz.ui.dialog.DialogFactory;

public class UpdateActivity extends AppCompatAssistActivity {

    @SuppressWarnings("FieldCanBeLocal")
    private final int SERVER_UPDATE_TIME = 3; // Time in minutes
    @SuppressWarnings("unused")
    private final String TAG = UpdateActivity.class.getSimpleName();
    private SwipeRefreshLayout mSwipeRefreshLayout;
    private View updateProgressPanel;
    private LinearProgressIndicator updateProgress;
    private CountDownTimer updateTimer;
    private Button buttonUpdateServer;
    private TextView currentServerVersionValue;
    private TextView updateServerVersionValue;
    private TextView updateSummary;
    private SharedPrefUtil mSharedPrefs;
    private Toolbar toolbar;
    private long updateStartMillis = 0; // 0 = no update in progress
    private static final String STATE_UPDATE_START = "update_start_millis";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        mSharedPrefs = new SharedPrefUtil(this);

        if (!UsefulBits.isEmpty(mSharedPrefs.getDisplayLanguage()))
            UsefulBits.setDisplayLanguage(this, mSharedPrefs.getDisplayLanguage());

        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_update);

        toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setHomeButtonEnabled(true);
        }

        if (savedInstanceState != null)
            updateStartMillis = savedInstanceState.getLong(STATE_UPDATE_START, 0);

        initViews();
        if (updateStartMillis > 0)
            resumeUpdateProgress();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putLong(STATE_UPDATE_START, updateStartMillis);
    }

    private void resumeUpdateProgress() {
        long total = SERVER_UPDATE_TIME * 60 * 1000L;
        long elapsed = System.currentTimeMillis() - updateStartMillis;
        if (elapsed < 0) elapsed = 0;
        if (elapsed >= total) {
            updateStartMillis = 0;
            showMessageUpdateSuccess();
            refreshData();
            return;
        }
        startUpdateTimer(total - elapsed, elapsed);
    }

    private void initViews() {
        currentServerVersionValue = findViewById(R.id.currentServerVersion_value);
        updateServerVersionValue = findViewById(R.id.updateServerVersion_value);
        updateSummary = findViewById(R.id.updateSummary);
        updateProgressPanel = findViewById(R.id.updateProgressPanel);
        updateProgress = findViewById(R.id.updateProgress);

        mSwipeRefreshLayout = findViewById(R.id.swipe_refresh_layout);
        mSwipeRefreshLayout.setOnRefreshListener(new SwipeRefreshLayout.OnRefreshListener() {
            @Override
            public void onRefresh() {
                refreshData();
            }
        });

        // Get latest Domoticz server version
        StaticHelper.getDomoticz(UpdateActivity.this).getServerVersion(new VersionReceiver() {
            @Override
            public void onReceiveVersion(VersionInfo serverVersion) {
                if (serverVersion == null)
                    return;
                if (StaticHelper.getServerUtil(getApplicationContext()).getActiveServer() != null &&
                        StaticHelper.getServerUtil(getApplicationContext()).getActiveServer().getServerUpdateInfo(UpdateActivity.this) != null) {
                    currentServerVersionValue.setText(serverVersion.getVersion());

                    if (StaticHelper.getServerUtil(getApplicationContext()).getActiveServer().getServerUpdateInfo(UpdateActivity.this).isUpdateAvailable()) {
                        updateSummary.setText(R.string.server_update_available);
                        updateServerVersionValue.setText(StaticHelper.getServerUtil(getApplicationContext()).getActiveServer()
                                .getServerUpdateInfo(UpdateActivity.this)
                                .getUpdateRevisionNumber());
                    } else if (mSharedPrefs.isDebugEnabled()) {
                        String message = "Debugging: " + getString(R.string.server_update_available);
                        updateSummary.setText(message);
                    } else
                        updateSummary.setText(R.string.server_update_not_available);

                    buttonUpdateServer = findViewById(R.id.buttonUpdateServer);
                    buttonUpdateServer.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            showServerUpdateWarningDialog();
                        }
                    });
                    if (!StaticHelper.getServerUtil(getApplicationContext()).getActiveServer().getServerUpdateInfo(UpdateActivity.this).isUpdateAvailable()
                            && !mSharedPrefs.isDebugEnabled())
                        buttonUpdateServer.setEnabled(false);
                    if (updateStartMillis > 0)
                        buttonUpdateServer.setEnabled(false);
                }
            }

            @Override
            public void onError(Exception error) {
                mSwipeRefreshLayout.setRefreshing(false);
                String message = String.format(
                        getString(R.string.error_couldNotCheckForUpdates),
                        StaticHelper.getDomoticz(UpdateActivity.this).getErrorMessage(error));
                showSnackbar(message);
                if (StaticHelper.getServerUtil(getApplicationContext()) != null &&
                        StaticHelper.getServerUtil(getApplicationContext()).getActiveServer() != null &&
                        StaticHelper.getServerUtil(getApplicationContext()).getActiveServer().getServerUpdateInfo(UpdateActivity.this) != null)
                    StaticHelper.getServerUtil(getApplicationContext()).getActiveServer().getServerUpdateInfo(UpdateActivity.this).setCurrentServerVersion("");
                currentServerVersionValue.setText(R.string.not_available);
            }
        });
    }

    private void refreshData() {
        checkServerUpdateVersion();
        getCurrentServerVersion();
    }

    private void showServerUpdateWarningDialog() {
        DialogFactory.confirm(this, R.string.server_update,
                getString(R.string.update_server_warning)
                        + UsefulBits.newLine()
                        + UsefulBits.newLine()
                        + getString(R.string.continue_question),
                R.string.yes, R.string.no, this::updateServer);
    }

    private void updateServer() {
        // inline progress instead of a blocking dialog
        updateStartMillis = System.currentTimeMillis();
        if (buttonUpdateServer != null) buttonUpdateServer.setEnabled(false);
        startUpdateTimer(SERVER_UPDATE_TIME * 60 * 1000L, 0);

        if (mSharedPrefs.isDebugEnabled() || StaticHelper.getServerUtil(getApplicationContext()).getActiveServer().getServerUpdateInfo(this).isUpdateAvailable()) {
            StaticHelper.getDomoticz(UpdateActivity.this).getDownloadUpdate(new DownloadUpdateServerReceiver() {
                @Override
                public void onDownloadStarted(boolean updateSuccess) {
                    if (updateSuccess) {
                        showSnackbar("Downloading the new update for the server");
                        StaticHelper.getDomoticz(UpdateActivity.this).getUpdateDownloadReady(new UpdateDownloadReadyReceiver() {
                            @Override
                            public void onUpdateDownloadReady(boolean downloadOk) {
                                showSnackbar("Download finished, starting to update Domoticz");
                                StaticHelper.getDomoticz(UpdateActivity.this).updateDomoticzServer(new UpdateDomoticzServerReceiver() {
                                    @Override
                                    public void onUpdateFinish(boolean updateSuccess) {
                                        if (updateSuccess)
                                            showSnackbar("Your system is updating at this moment");
                                        else {
                                            showSnackbar(getString(R.string.update_not_started_unknown_error));
                                            hideUpdateProgress();
                                            showMessageUpdateFailed();
                                            refreshData();
                                        }
                                    }

                                    @Override
                                    public void onError(Exception error) {
                                        if (error.getMessage().contains("Time"))
                                            showSnackbar("Your system is updating at this moment");
                                        else {
                                            showSnackbar("Could not update the domoticz server via the script " + error.getMessage());
                                            hideUpdateProgress();
                                            showMessageUpdateFailed();
                                            refreshData();
                                        }
                                    }
                                });
                            }

                            @Override
                            public void onError(Exception error) {
                                showSnackbar(getString(R.string.update_server_downloadNotReady1));
                                hideUpdateProgress();
                                showMessageUpdateFailed();
                                refreshData();
                            }
                        });
                    } else {
                        showSnackbar(getString(R.string.update_not_started_unknown_error));
                        hideUpdateProgress();
                        showMessageUpdateFailed();
                        refreshData();
                    }
                }

                @Override
                public void onError(Exception error) {
                    showSnackbar("Could not download the update " + error.getMessage());
                    hideUpdateProgress();
                    showMessageUpdateFailed();
                    refreshData();
                }
            });
        }
    }

    private void startUpdateTimer(long remainingMillis, long elapsedMillis) {
        if (updateTimer != null) updateTimer.cancel();
        updateProgress.setIndeterminate(false);
        updateProgress.setMax(SERVER_UPDATE_TIME * 60);
        updateProgress.setProgress((int) (elapsedMillis / 1000));
        updateProgressPanel.setVisibility(View.VISIBLE);
        ((TextView) findViewById(R.id.updateProgressText)).setText(getString(R.string.msg_please_wait)
                + UsefulBits.newLine()
                + getString(R.string.please_wait_while_server_updated)
                + UsefulBits.newLine()
                + getString(R.string.this_take_minutes));
        if (buttonUpdateServer != null) buttonUpdateServer.setEnabled(false);

        updateTimer = new CountDownTimer(remainingMillis, 1000) {

            @Override
            public void onTick(long millisUntilFinished) {
                updateProgress.setProgress((int) ((System.currentTimeMillis() - updateStartMillis) / 1000));
            }

            @Override
            public void onFinish() {
                hideUpdateProgress();
                showMessageUpdateSuccess();
                refreshData();
            }
        };
        updateTimer.start();
    }

    private void hideUpdateProgress() {
        updateStartMillis = 0;
        if (updateTimer != null) {
            updateTimer.cancel();
            updateTimer = null;
        }
        updateProgressPanel.setVisibility(View.GONE);
    }

    @Override
    protected void onDestroy() {
        if (updateTimer != null)
            updateTimer.cancel();
        super.onDestroy();
    }

    private void showMessageUpdateSuccess() {
        String message = "Update was successful";
        String title = "Update successful";
        showSimpleDialog(title, message);
    }

    @SuppressWarnings("unused")
    private void showMessageUpdateFailed() {
        String message = "Update failed. Please login to your server and/or review the logs there";
        String title = "Update failed";
        showSimpleDialog(title, message);
    }

    @SuppressWarnings("unused")
    private void showMessageUpdateNotStarted() {
        String message = getString(R.string.update_not_started_unknown_error);
        String title = getString(R.string.update_not_started);
        showSimpleDialog(title, message);
    }

    private void checkServerUpdateVersion() {
        mSwipeRefreshLayout.setRefreshing(true);

        // Get latest Domoticz version update
        StaticHelper.getDomoticz(UpdateActivity.this).getUpdate(new UpdateVersionReceiver() {
            @Override
            public void onReceiveUpdate(ServerUpdateInfo serverUpdateInfo) {
                // Write update version to shared preferences
                boolean haveUpdate = serverUpdateInfo.isUpdateAvailable();

                StaticHelper.getServerUtil(getApplicationContext()).getActiveServer().setServerUpdateInfo(UpdateActivity.this, serverUpdateInfo);
                StaticHelper.getServerUtil(getApplicationContext()).saveDomoticzServers(false);
                if (updateStartMillis > 0) buttonUpdateServer.setEnabled(false);
                else if (!mSharedPrefs.isDebugEnabled()) buttonUpdateServer.setEnabled(haveUpdate);

                if (haveUpdate) {
                    updateServerVersionValue.setText(serverUpdateInfo.getUpdateRevisionNumber());
                    updateSummary.setText(R.string.server_update_available);
                } else updateSummary.setText(R.string.server_update_not_available);

                mSwipeRefreshLayout.setRefreshing(false);
            }

            @Override
            public void onError(Exception error) {
                String message = String.format(
                        getString(R.string.error_couldNotCheckForUpdates),
                        StaticHelper.getDomoticz(UpdateActivity.this).getErrorMessage(error));
                showSnackbar(message);
                StaticHelper.getServerUtil(getApplicationContext()).getActiveServer().getServerUpdateInfo(UpdateActivity.this).setUpdateRevisionNumber("");
                updateServerVersionValue.setText(R.string.not_available);

                mSwipeRefreshLayout.setRefreshing(false);
            }
        });
    }

    private void getCurrentServerVersion() {
        mSwipeRefreshLayout.setRefreshing(true);

        // Get latest Domoticz server version
        StaticHelper.getDomoticz(UpdateActivity.this).getServerVersion(new VersionReceiver() {
            @Override
            public void onReceiveVersion(VersionInfo serverVersion) {
                mSwipeRefreshLayout.setRefreshing(false);
                if (serverVersion != null && !UsefulBits.isEmpty(serverVersion.getVersion())) {
                    if (StaticHelper.getServerUtil(getApplicationContext()) != null &&
                            StaticHelper.getServerUtil(getApplicationContext()).getActiveServer() != null &&
                            StaticHelper.getServerUtil(getApplicationContext()).getActiveServer().getServerUpdateInfo(UpdateActivity.this) != null)
                        StaticHelper.getServerUtil(getApplicationContext()).getActiveServer().getServerUpdateInfo(UpdateActivity.this).setCurrentServerVersion(serverVersion.getVersion());
                    currentServerVersionValue.setText(serverVersion.getVersion());
                } else currentServerVersionValue.setText(R.string.not_available);
            }

            @Override
            public void onError(Exception error) {
                mSwipeRefreshLayout.setRefreshing(false);
                String message = String.format(
                        getString(R.string.error_couldNotCheckForUpdates),
                        StaticHelper.getDomoticz(UpdateActivity.this).getErrorMessage(error));
                showSnackbar(message);
                if (StaticHelper.getServerUtil(getApplicationContext()) != null &&
                        StaticHelper.getServerUtil(getApplicationContext()).getActiveServer() != null &&
                        StaticHelper.getServerUtil(getApplicationContext()).getActiveServer().getServerUpdateInfo(UpdateActivity.this) != null)
                    StaticHelper.getServerUtil(getApplicationContext()).getActiveServer().getServerUpdateInfo(UpdateActivity.this).setCurrentServerVersion("");
                currentServerVersionValue.setText(R.string.not_available);
            }
        });
    }

    private void showSnackbar(String message) {
        CoordinatorLayout fragmentCoordinatorLayout = findViewById(R.id.coordinatorLayout);
        if (fragmentCoordinatorLayout != null) {
            UsefulBits.showSnackbar(this, fragmentCoordinatorLayout, message, Snackbar.LENGTH_LONG);
        }
    }

    private void showSimpleDialog(String title, String message) {
        DialogFactory.message(this, title, message, getString(R.string.ok));
    }
}