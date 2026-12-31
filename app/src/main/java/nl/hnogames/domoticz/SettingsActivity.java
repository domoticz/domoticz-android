
package nl.hnogames.domoticz;

import androidx.annotation.NonNull;
import nl.hnogames.domoticz.security.AppLock;
import nl.hnogames.domoticz.security.HeldResult;
import nl.hnogames.domoticz.ui.message.MessageKind;
import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.MenuItem;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.widget.Toolbar;


import nl.hnogames.domoticz.app.AppCompatAssistActivity;
import nl.hnogames.domoticz.preference.PreferenceFragment;
import nl.hnogames.domoticz.ui.ScoopSettingsActivity;
import nl.hnogames.domoticz.ui.dialog.DialogFactory;
import kotlin.Unit;
import nl.hnogames.domoticz.routines.engine.ImportWayOut;
import nl.hnogames.domoticz.ui.routines.RoutineConfirmDialog;
import nl.hnogames.domoticz.ui.routines.editor.RoutineReviewActivity;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.utils.UsefulBits;

public class SettingsActivity extends AppCompatAssistActivity {
    private static final String ACTION_REVIEW = "review_imported";
    private static final String ACTION_WAY_OUT = "import_way_out";
    private final int THEME_CHANGED = 555;
    private final int EXPORT_SETTINGS = 666;
    private final int IMPORT_SETTINGS = 777;
    private Toolbar toolbar;
    private PreferenceFragment fragment;
    private static final String STATE_HELD_CODE = "heldCode";
    private static final String STATE_HELD_URI = "heldUri";
    /** A picked file which waits for the app lock. */
    private HeldResult held = new HeldResult();

    @Override
    protected void onResume() {
        super.onResume();
        nl.hnogames.domoticz.permissions.PermissionReconciler.onResume(this);
        releaseHeld();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_HELD_CODE, held.getCode());
        outState.putString(STATE_HELD_URI, held.getUri());
    }

    private void releaseHeld() {
        held.release(AppLock.isLocked(this), (code, uri) -> {
            onFilePicked(code, Uri.parse(uri));
            return Unit.INSTANCE;
        });
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SharedPrefUtil mSharedPrefs = new SharedPrefUtil(this);

        super.onCreate(savedInstanceState);
        if (savedInstanceState != null)
            held = new HeldResult(savedInstanceState.getInt(STATE_HELD_CODE), savedInstanceState.getString(STATE_HELD_URI));

        // Report RESULT_OK on every exit path (Up, back, gesture back); MainActivity decides
        // whether to recreate by comparing a SettingsSnapshot.
        setResult(RESULT_OK, resultIntent());
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finishWithResult();
            }
        });

        setContentView(R.layout.activity_graph);
        toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        if (!UsefulBits.isEmpty(mSharedPrefs.getDisplayLanguage()))
            UsefulBits.setDisplayLanguage(this, mSharedPrefs.getDisplayLanguage());

        if (getSupportActionBar() != null)
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        androidx.fragment.app.Fragment restored = savedInstanceState != null
                ? getSupportFragmentManager().findFragmentById(R.id.main) : null;
        if (restored instanceof PreferenceFragment) {
            fragment = (PreferenceFragment) restored;
        } else {
            fragment = new PreferenceFragment();
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.main, fragment)
                    .commit();
        }
        RoutineConfirmDialog.listen(getSupportFragmentManager(), this, (action, payload) -> {
            if (ACTION_REVIEW.equals(action))
                startActivity(RoutineReviewActivity.intent(this));
            else if (ACTION_WAY_OUT.equals(action))
                startActivity(ImportWayOut.valueOf(payload).intent(this));
            return Unit.INSTANCE;
        });
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case android.R.id.home:
                finishWithResult();
                return true;
        }
        return super.onOptionsItemSelected(item);
    }

    public void reloadSettings() {
        recreate();
    }

    public void openThemePicker() {
        startActivityForResult(ScoopSettingsActivity.createIntent(this, getString(R.string.config_theme)), THEME_CHANGED);
    }

    public void exportSettings() {
        DialogFactory.confirm(this, R.string.export_settings, R.string.settings_export_warning,
                R.string.export, R.string.cancel, this::chooseExportFile);
    }

    private void chooseExportFile() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/octet-stream");
        intent.putExtra(Intent.EXTRA_TITLE, "settings.txt");
        startActivityForResult(intent, EXPORT_SETTINGS);
    }

    public void importSettings() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_TITLE, "settings.txt");
        startActivityForResult(intent, IMPORT_SETTINGS);
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode == RESULT_OK && requestCode == THEME_CHANGED) {
            // Restart the app from MainActivity when theme changes
            Intent intent = new Intent(this, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
            return;
        }
        if (resultCode == Activity.RESULT_OK && data != null && data.getData() != null
                && (requestCode == EXPORT_SETTINGS || requestCode == IMPORT_SETTINGS)) {
            held.hold(requestCode, data.getData().toString());
            releaseHeld();
        }
    }

    /** What happens with the file of the export or the import. */
    private void onFilePicked(int requestCode, Uri uri) {
        if (requestCode == EXPORT_SETTINGS) {
            SharedPrefUtil exported = new SharedPrefUtil(this);
            if (exported.saveSharedPreferencesToFile(uri)) {
                if (exported.isExportWithoutServers())
                    RoutineConfirmDialog.notice(getSupportFragmentManager(), getString(R.string.settings_exported),
                            getString(R.string.settings_exported_no_servers));
                else
                    fragment.showSnackbar(getString(R.string.settings_exported), MessageKind.SUCCESS);
            } else
                fragment.showSnackbar(getString(R.string.settings_export_failed), MessageKind.ERROR);
        }
        if (requestCode == IMPORT_SETTINGS) {
            SharedPrefUtil imported = new SharedPrefUtil(this);
            if (!imported.loadSharedPreferencesFromFile(uri)) {
                if (imported.getImportRefusal() == null)
                    fragment.showSnackbar(getString(R.string.settings_import_failed), MessageKind.ERROR);
                else if (imported.getImportWayOut() != ImportWayOut.NONE)
                    RoutineConfirmDialog.show(getSupportFragmentManager(), ACTION_WAY_OUT,
                            imported.getImportWayOut().name(), getString(R.string.settings_import_failed),
                            imported.getImportRefusal(), getString(imported.getImportWayOut().getLabel()));
                else
                    RoutineConfirmDialog.notice(getSupportFragmentManager(),
                            getString(R.string.settings_import_failed), imported.getImportRefusal());
            } else if (imported.getImportWaiting() > 0)
                RoutineConfirmDialog.show(getSupportFragmentManager(), ACTION_REVIEW, "",
                        getString(R.string.settings_imported), imported.getImportNotice(),
                        getString(R.string.routine_repair_review));
            else if (imported.getImportNotice() == null)
                fragment.showSnackbar(getString(R.string.settings_imported), MessageKind.SUCCESS);
            else
                RoutineConfirmDialog.notice(getSupportFragmentManager(),
                        getString(R.string.settings_imported), imported.getImportNotice());
        }
    }

    private Intent resultIntent() {
        Bundle conData = new Bundle();
        conData.putBoolean("RESULT", true);
        Intent intent = new Intent();
        intent.putExtras(conData);
        return intent;
    }

    private void finishWithResult() {
        setResult(RESULT_OK, resultIntent());
        super.finish();
    }
}