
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

import java.lang.ref.WeakReference;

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
    private static final String STATE_UPDATE_START = "update_start_millis";
    private static final String STATE_UPDATE_ATTEMPT = "update_attempt_id";
    private static final String STATE_UPDATE_SERVER = "update_server_id";

    /**
     * Update state that outlives the Activity instance, so callbacks that fire after a
     * rotation are seen by the recreated activity. All access is on the main thread.
     * Limitation: after process death only the start time (saved instance state) is
     * restored; an earlier failure is unknown then and a success dialog may follow.
     * The state is cleared when the user really leaves the screen and discarded when the
     * active server differs from the one the update was started on.
     */
    private static final class UpdateState {
        static long lastAttemptId = 0; // never reset, so attempt ids stay unique
        static long attemptId = 0; // 0 = no attempt whose callbacks are still relevant
        static String serverId = null; // server the attempt was started on
        static long startMillis = 0; // 0 = no update in progress
        static boolean failed = false;
        static WeakReference<UpdateActivity> current = null;

        static void clear() {
            attemptId = 0;
            serverId = null;
            startMillis = 0;
            failed = false;
        }
    }

    private String activeServerId() {
        if (StaticHelper.getServerUtil(getApplicationContext()) == null
                || StaticHelper.getServerUtil(getApplicationContext()).getActiveServer() == null)
            return "";
        String id = StaticHelper.getServerUtil(getApplicationContext()).getActiveServer().getServerUniqueId();
        return id != null ? id : "";
    }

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

        UpdateState.current = new WeakReference<>(this);
        String serverId = activeServerId();
        // Discard state that belongs to another server.
        if (UpdateState.serverId != null && !UpdateState.serverId.equals(serverId))
            UpdateState.clear();
        // A failure known in this process takes priority over a restored start time.
        if (!UpdateState.failed && UpdateState.startMillis == 0 && savedInstanceState != null) {
            long start = savedInstanceState.getLong(STATE_UPDATE_START, 0);
            String savedServer = savedInstanceState.getString(STATE_UPDATE_SERVER);
            if (start > 0 && serverId.equals(savedServer)) {
                UpdateState.startMillis = start;
                UpdateState.serverId = savedServer;
                UpdateState.attemptId = savedInstanceState.getLong(STATE_UPDATE_ATTEMPT, 0);
                UpdateState.lastAttemptId = Math.max(UpdateState.lastAttemptId, UpdateState.attemptId);
            }
        }

        initViews();
        if (UpdateState.failed)
            handleUpdateFailed(null);
        else if (UpdateState.startMillis > 0)
            resumeUpdateProgress();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putLong(STATE_UPDATE_START, UpdateState.startMillis);
        outState.putLong(STATE_UPDATE_ATTEMPT, UpdateState.attemptId);
        outState.putString(STATE_UPDATE_SERVER, UpdateState.serverId);
    }

    private void resumeUpdateProgress() {
        long total = SERVER_UPDATE_TIME * 60 * 1000L;
        long elapsed = System.currentTimeMillis() - UpdateState.startMillis;
        if (elapsed < 0) elapsed = 0;
        if (elapsed >= total) {
            UpdateState.startMillis = 0;
            UpdateState.attemptId = 0;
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
                    applyButtonState();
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
        if (!mSharedPrefs.isDebugEnabled() && !isUpdateAvailable())
            return; // no request is sent, so no progress either

        // inline progress instead of a blocking dialog
        final long attempt = ++UpdateState.lastAttemptId;
        UpdateState.attemptId = attempt;
        UpdateState.serverId = activeServerId();
        UpdateState.failed = false;
        UpdateState.startMillis = System.currentTimeMillis();
        startUpdateTimer(SERVER_UPDATE_TIME * 60 * 1000L, 0);

        StaticHelper.getDomoticz(UpdateActivity.this).getDownloadUpdate(new DownloadUpdateServerReceiver() {
            @Override
            public void onDownloadStarted(boolean updateSuccess) {
                if (!isCurrentAttempt(attempt)) return;
                if (updateSuccess) {
                    showSnackbar(getString(R.string.update_downloading));
                    StaticHelper.getDomoticz(UpdateActivity.this).getUpdateDownloadReady(new UpdateDownloadReadyReceiver() {
                        @Override
                        public void onUpdateDownloadReady(boolean downloadOk) {
                            if (!isCurrentAttempt(attempt)) return;
                            showSnackbar(getString(R.string.update_downloaded));
                            StaticHelper.getDomoticz(UpdateActivity.this).updateDomoticzServer(new UpdateDomoticzServerReceiver() {
                                @Override
                                public void onUpdateFinish(boolean updateSuccess) {
                                    if (!isCurrentAttempt(attempt)) return;
                                    if (updateSuccess)
                                        showSnackbar(getString(R.string.update_system_updating));
                                    else
                                        onUpdateFailed(attempt, getString(R.string.update_not_started_unknown_error));
                                }

                                @Override
                                public void onError(Exception error) {
                                    if (!isCurrentAttempt(attempt)) return;
                                    String msg = error != null ? error.getMessage() : null;
                                    if (msg != null && msg.contains("Time"))
                                        showSnackbar(getString(R.string.update_system_updating));
                                    else
                                        onUpdateFailed(attempt, getString(R.string.update_script_failed) + "\n"
                                                + StaticHelper.getDomoticz(UpdateActivity.this).getErrorMessage(error));
                                }
                            });
                        }

                        @Override
                        public void onError(Exception error) {
                            onUpdateFailed(attempt, getString(R.string.update_server_downloadNotReady1));
                        }
                    });
                } else {
                    onUpdateFailed(attempt, getString(R.string.update_not_started_unknown_error));
                }
            }

            @Override
            public void onError(Exception error) {
                onUpdateFailed(attempt, getString(R.string.update_download_failed) + "\n"
                        + StaticHelper.getDomoticz(UpdateActivity.this).getErrorMessage(error));
            }
        });
    }

    private static boolean isCurrentAttempt(long attempt) {
        return attempt != 0 && attempt == UpdateState.attemptId;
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
        applyButtonState();

        updateTimer = new CountDownTimer(remainingMillis, 1000) {

            @Override
            public void onTick(long millisUntilFinished) {
                updateProgress.setProgress((int) ((System.currentTimeMillis() - UpdateState.startMillis) / 1000));
            }

            @Override
            public void onFinish() {
                if (UpdateState.failed) return; // failure takes priority
                hideUpdateProgress();
                showMessageUpdateSuccess();
                refreshData();
            }
        };
        updateTimer.start();
    }

    /**
     * Called from the update callbacks, which may belong to a destroyed activity instance.
     * Records the failure in the shared state and notifies the live activity, if any.
     */
    private void onUpdateFailed(long attempt, String errorMessage) {
        if (!isCurrentAttempt(attempt)) return; // callback of an earlier or abandoned attempt
        UpdateState.attemptId = 0; // later callbacks of this attempt are ignored
        UpdateState.failed = true;
        UpdateState.startMillis = 0;
        UpdateActivity live = UpdateState.current != null ? UpdateState.current.get() : null;
        // If no live activity exists, the next onCreate picks up the pending failure.
        if (live != null && !live.isFinishing() && !live.isDestroyed())
            live.handleUpdateFailed(errorMessage);
    }

    private void handleUpdateFailed(String errorMessage) {
        UpdateState.failed = false; // consumed
        UpdateState.serverId = null;
        if (errorMessage != null) showSnackbar(errorMessage);
        hideUpdateProgress();
        showMessageUpdateFailed();
        refreshData();
    }

    private boolean isUpdateAvailable() {
        if (StaticHelper.getServerUtil(getApplicationContext()) == null
                || StaticHelper.getServerUtil(getApplicationContext()).getActiveServer() == null)
            return false;
        ServerUpdateInfo info = StaticHelper.getServerUtil(getApplicationContext()).getActiveServer().getServerUpdateInfo(this);
        return info != null && info.isUpdateAvailable();
    }

    private void applyButtonState() {
        if (buttonUpdateServer == null) return;
        boolean available = isUpdateAvailable();
        buttonUpdateServer.setEnabled(UpdateState.startMillis == 0 && (available || mSharedPrefs.isDebugEnabled()));
    }

    private void hideUpdateProgress() {
        UpdateState.startMillis = 0;
        UpdateState.attemptId = 0;
        if (updateTimer != null) {
            updateTimer.cancel();
            updateTimer = null;
        }
        updateProgressPanel.setVisibility(View.GONE);
        applyButtonState();
    }

    @Override
    protected void onDestroy() {
        if (updateTimer != null)
            updateTimer.cancel();
        boolean wasLive = UpdateState.current != null && UpdateState.current.get() == this;
        if (wasLive)
            UpdateState.current = null;
        // Really leaving: forget the attempt, but only if this is still the live instance.
        // A configuration change keeps it (and any pending failure).
        if (wasLive && isFinishing() && !isChangingConfigurations())
            UpdateState.clear();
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
                applyButtonState();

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
        if (isFinishing() || isDestroyed()) return;
        CoordinatorLayout fragmentCoordinatorLayout = findViewById(R.id.coordinatorLayout);
        if (fragmentCoordinatorLayout != null) {
            UsefulBits.showSnackbar(this, fragmentCoordinatorLayout, message, Snackbar.LENGTH_LONG);
        }
    }

    private void showSimpleDialog(String title, String message) {
        DialogFactory.message(this, title, message, getString(R.string.ok));
    }
}