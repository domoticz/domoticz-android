
package nl.hnogames.domoticz.onboarding;

import android.content.Intent;
import android.os.Bundle;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.theme.ThemeManager;
import nl.hnogames.domoticz.ui.onboarding.OnboardingFragment;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.utils.UsefulBits;

public class OnboardingActivity extends AppCompatActivity {

    private SharedPrefUtil sharedPrefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        sharedPrefs = new SharedPrefUtil(this);

        // Apply language preference
        if (!UsefulBits.isEmpty(sharedPrefs.getDisplayLanguage())) {
            UsefulBits.setDisplayLanguage(this, sharedPrefs.getDisplayLanguage());
        }

        // Apply the selected theme before the window is created
        ThemeManager.apply(this);
        EdgeToEdge.enable(this);
        ThemeManager.updateStatusBarContrast(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_onboarding);

        if (getSupportFragmentManager().findFragmentById(R.id.onboarding_container) == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.onboarding_container, new OnboardingFragment())
                    .commit();
        }
    }

    /** Only for the previous screens, which nothing starts any more. */
    public OnboardingViewModel getViewModel() {
        return new ViewModelProvider(this).get(OnboardingViewModel.class);
    }

    public void finishOnboarding(boolean success) {
        Bundle resultData = new Bundle();
        resultData.putBoolean("RESULT", success);
        Intent intent = new Intent();
        intent.putExtras(resultData);
        setResult(RESULT_OK, intent);
        finish();
    }
}

