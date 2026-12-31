
package nl.hnogames.domoticz;

import nl.hnogames.domoticz.billing.PremiumChange;
import android.os.Bundle;
import android.view.MenuItem;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.widget.Toolbar;
import androidx.fragment.app.FragmentTransaction;


import java.util.Timer;
import java.util.TimerTask;

import kotlin.Unit;
import nl.hnogames.domoticz.app.AppCompatAssistActivity;
import nl.hnogames.domoticz.fragments.Plan;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticz.ui.connection.ConnectionMonitor;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.utils.UsefulBits;
import nl.hnogames.domoticzapi.Containers.ConfigInfo;

public class PlanActivity extends AppCompatAssistActivity {
    private Timer autoRefreshTimer = null;
    private Plan dash;
    private SharedPrefUtil mSharedPrefs;
    private Toolbar toolbar;

    public ConfigInfo getConfig() {
        return StaticHelper.getServerUtil(this) != null && StaticHelper.getServerUtil(this).getActiveServer() != null ?
                StaticHelper.getServerUtil(this).getActiveServer().getConfigInfo(this) :
                null;
    }

    private final Runnable premiumChanged = () -> {
        stopAutoRefreshTimer();
        setupAutoRefresh();
    };

    private void setupAutoRefresh() {
        if (mSharedPrefs.getAutoRefresh() && autoRefreshTimer == null) {
            long refreshPeriodMs = mSharedPrefs.getAutoRefreshTimer() * 1000L;
            if (refreshPeriodMs <= 0L) {
                refreshPeriodMs = 5000L;
            }
            autoRefreshTimer = new Timer("autorefresh", true);
            autoRefreshTimer.scheduleAtFixedRate(new TimerTask() {
                @Override

                public void run() {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            dash.refreshFragment();
                        }
                    });
                }
            }, 0, refreshPeriodMs);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        mSharedPrefs = new SharedPrefUtil(this);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                stopAutoRefreshTimer();
                finish();
            }
        });

        if (!UsefulBits.isEmpty(mSharedPrefs.getDisplayLanguage()))
            UsefulBits.setDisplayLanguage(this, mSharedPrefs.getDisplayLanguage());

        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_graph);
        enableImmersiveInPhoneLandscape();
        toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        Bundle bundle = getIntent().getExtras();
        if (bundle != null) {
            //noinspection SpellCheckingInspection
            String selectedPlan = bundle.getString("PLANNAME");
            //noinspection SpellCheckingInspection
            int selectedPlanID = bundle.getInt("PLANID");
            this.setTitle(selectedPlan);

            dash = new Plan();
            dash.selectedPlan(selectedPlanID, selectedPlan);
            if (getSupportActionBar() != null)
                getSupportActionBar().setDisplayHomeAsUpEnabled(true);

            FragmentTransaction tx = getSupportFragmentManager().beginTransaction();
            tx.replace(R.id.main, dash);
            tx.commit();
            setupAutoRefresh();
        } else this.finish();
    }

    private void stopAutoRefreshTimer() {
        if (autoRefreshTimer != null) {
            autoRefreshTimer.cancel();
            autoRefreshTimer.purge();
            autoRefreshTimer = null;
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case android.R.id.home:
                this.finish();
                return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onStart() {
        super.onStart();
        // no bar here: the page is only loaded again once Domoticz answers
        ConnectionMonitor.INSTANCE.watch(this, () -> Unit.INSTANCE, () -> {
            if (dash != null)
                dash.refreshFragment();
            return Unit.INSTANCE;
        });
    }

    @Override
    protected void onStop() {
        super.onStop();
        ConnectionMonitor.INSTANCE.unwatch(this);
    }

    @Override

    public void onDestroy() {
        stopAutoRefreshTimer();
        super.onDestroy();
    }

    @Override

    public void onPause() {
        PremiumChange.unwatch(premiumChanged);
        stopAutoRefreshTimer();
        super.onPause();
    }

    @Override

    public void onResume() {
        super.onResume();
        setupAutoRefresh();
        PremiumChange.watch(premiumChanged);
    }
}
