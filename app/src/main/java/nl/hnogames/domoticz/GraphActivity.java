
package nl.hnogames.domoticz;

import android.os.Bundle;
import android.view.MenuItem;

import androidx.appcompat.widget.Toolbar;
import androidx.fragment.app.Fragment;

import nl.hnogames.domoticz.app.AppCompatAssistActivity;
import nl.hnogames.domoticz.ui.graph.CompareArgs;
import nl.hnogames.domoticz.ui.graph.GraphCompareFragment;
import nl.hnogames.domoticz.ui.graph.GraphScreenFragment;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.utils.UsefulBits;

public class GraphActivity extends AppCompatAssistActivity {

    private Toolbar toolbar;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SharedPrefUtil mSharedPrefs = new SharedPrefUtil(this);

        if (!UsefulBits.isEmpty(mSharedPrefs.getDisplayLanguage()))
            UsefulBits.setDisplayLanguage(this, mSharedPrefs.getDisplayLanguage());

        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_graph);
        enableImmersiveInPhoneLandscape();

        try {
            Bundle bundle = getIntent().getExtras();
            if (bundle == null)
                this.finish();//get graph info via bundle

            boolean compare = CompareArgs.isCompare(bundle);
            this.setTitle(getString(compare ? R.string.compare_title : R.string.wizard_graph));
            if (bundle != null) {
                String title = bundle.getString("TITLE");
                if (!UsefulBits.isEmpty(title)) {
                    setTitle(title);
                }
            }

            toolbar = findViewById(R.id.toolbar);
            setSupportActionBar(toolbar);

            if (getSupportActionBar() != null)
                getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            // the fragment manager restores the fragment itself after a rotation; replacing it again would drop its state
            if (savedInstanceState == null) {
                Fragment screen = compare ? new GraphCompareFragment() : new GraphScreenFragment();
                getSupportFragmentManager().beginTransaction().replace(R.id.main, screen).commit();
            }
        } catch (Exception ex) {
            this.finish();
        }
    }

    public void setTitle(String title) {
        if (getSupportActionBar() != null)
            getSupportActionBar().setTitle(title);
    }

    public void noGraphFound() {
        this.finish();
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
}