
package nl.hnogames.domoticz.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.MenuItem;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import nl.hnogames.domoticz.theme.AppTheme;
import nl.hnogames.domoticz.theme.ThemeManager;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.adapters.FlavorRecyclerAdapter;

public class ScoopSettingsActivity extends AppCompatActivity implements FlavorRecyclerAdapter.OnItemClickListener {

    private static final String EXTRA_TITLE = "nl.hnogames.domoticz.intent.EXTRA_TITLE";
    private Toolbar mAppBar;
    private RecyclerView mRecyclerView;
    private FlavorRecyclerAdapter mAdapter;
    private String mTitle;
    private AppTheme mInitialFlavor;

    public static Intent createIntent(Context ctx) {
        return createIntent(ctx, null);
    }

    public static Intent createIntent(Context ctx, @StringRes int titleResId) {
        return createIntent(ctx, ctx.getString(titleResId));
    }

    public static Intent createIntent(Context ctx, @Nullable String title) {
        Intent intent = new Intent(ctx, ScoopSettingsActivity.class);
        if (!TextUtils.isEmpty(title)) intent.putExtra(EXTRA_TITLE, title);
        return intent;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Enable edge-to-edge display
        EdgeToEdge.enable(this);
        // Apply the current theme before the window is created
        ThemeManager.apply(this);
        super.onCreate(savedInstanceState);

        // Store the initial theme to detect changes
        mInitialFlavor = ThemeManager.getCurrentTheme(this);

        // Set the activity content
        setContentView(R.layout.activity_theme_settings);

        // Apply window insets
        applyWindowInsets();

        // Setup UI
        parseExtras(savedInstanceState);
        setupActionBar();
        setupRecyclerView();
    }

    private void applyWindowInsets() {
        View appBar = findViewById(R.id.appBar);
        if (appBar != null) {
            ViewCompat.setOnApplyWindowInsetsListener(appBar, (v, windowInsets) -> {
                Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
                v.setPadding(insets.left, insets.top, insets.right, 0);
                return windowInsets;
            });
        }

        View recycler = findViewById(R.id.recycler);
        if (recycler != null) {
            ViewCompat.setOnApplyWindowInsetsListener(recycler, (v, windowInsets) -> {
                Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
                v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), insets.bottom);
                return WindowInsetsCompat.CONSUMED;
            });
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(EXTRA_TITLE, mTitle);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void parseExtras(Bundle savedInstanceState) {
        if (getIntent() != null) {
            mTitle = getIntent().getStringExtra(EXTRA_TITLE);
        }
        if (savedInstanceState != null) {
            mTitle = savedInstanceState.getString(EXTRA_TITLE);
        }
    }

    private void setupActionBar() {
        if (getSupportActionBar() == null) {
            mAppBar = findViewById(R.id.toolbar);
            setSupportActionBar(mAppBar);
            mAppBar.setVisibility(View.VISIBLE);
            mAppBar.setNavigationOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    finish();
                }
            });
        }

        if (TextUtils.isEmpty(mTitle)) {
            getSupportActionBar().setTitle(R.string.activity_settings);
        } else {
            getSupportActionBar().setTitle(mTitle);
        }

        getSupportActionBar().setDisplayHomeAsUpEnabled(true);
    }

    private void setupRecyclerView() {
        mRecyclerView = findViewById(R.id.recycler);

        mAdapter = new FlavorRecyclerAdapter(this);
        mAdapter.setItemClickListener(this);
        mAdapter.addAll(java.util.Arrays.asList(AppTheme.values()));
        mAdapter.setCurrentFlavor(ThemeManager.getCurrentTheme(this));

        mRecyclerView.setAdapter(mAdapter);
        mRecyclerView.setLayoutManager(new LinearLayoutManager(this));
    }

    @Override
    public void onItemClicked(View view, AppTheme item, int position) {
        if (item.equals(mInitialFlavor)) {
            // Nothing changed: stay in the picker.
            setResult(RESULT_CANCELED);
            return;
        }

        // Store the chosen theme only. The night mode is applied by ThemeManager.apply in the next
        // activity, so there is no AppCompat recreate on top of the restart below.
        ThemeManager.setTheme(this, item, false);
        mAdapter.setCurrentFlavor(item);

        // SettingsActivity restarts the app from MainActivity on RESULT_OK (single clean restart).
        setResult(RESULT_OK);
        finish();
        overridePendingTransition(0, 0);
    }
}
