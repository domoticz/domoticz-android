
package nl.hnogames.domoticz.service;

import android.content.Intent;
import android.nfc.NfcAdapter;
import android.nfc.Tag;
import android.os.Bundle;
import android.util.Log;
import android.view.WindowManager;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.IntentCompat;


import nl.hnogames.domoticz.triggers.routine.FiringPath;
import nl.hnogames.domoticz.triggers.routine.RoutineStarts;
import nl.hnogames.domoticz.MainActivity;
import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.triggers.routine.NewTagOffer;
import nl.hnogames.domoticz.ui.triggers.routine.RoutineEditorActivity;
import nl.hnogames.domoticz.ui.triggers.routine.RoutineStarters;
import nl.hnogames.domoticz.triggers.routine.StartIndex;
import nl.hnogames.domoticz.triggers.routine.TodaysStarts;
import nl.hnogames.domoticz.triggers.routine.RoutineDispatcher;
import nl.hnogames.domoticz.containers.NFCInfo;
import nl.hnogames.domoticz.triggers.NfcTagIntent;
import nl.hnogames.domoticz.triggers.TriggerEvent;
import nl.hnogames.domoticz.triggers.TriggerFire;
import nl.hnogames.domoticz.triggers.TriggerKind;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.widgets.WidgetDeadline;
import nl.hnogames.domoticz.widgets.WidgetEntitlement;
import nl.hnogames.domoticz.widgets.WidgetPremium;

public class NFCServiceActivity extends AppCompatActivity {
    private final String TAG = NFCServiceActivity.class.getSimpleName();

    @Override
    public void onCreate(Bundle savedInstanceState) {
        // no window of its own: the theme is translucent and the activity shows nothing, so a scan does not flash a screen
        super.onCreate(savedInstanceState);
        // the activity can stay up to the widget deadline while the request runs: it must not swallow touches or take focus from the app behind
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    private void handleIntent(Intent intent) {
        SharedPrefUtil mSharedPrefs = new SharedPrefUtil(this);
        if (!mSharedPrefs.isNFCEnabled()) {
            Log.i(TAG, "NFC is not enabled.");
            finish();
            return;
        }

        final String tagID = tagIdOf(intent);
        if (tagID == null) {
            Log.i(TAG, "Not a tag from the system, ignored.");
            finish();
            return;
        }
        Log.i(TAG, "NFC tag found.");

        FiringPath.run(RoutineStarters.OWN_STARTERS,
                () -> {
                    RoutineDispatcher.Dispatched started = RoutineStarts.tag(this, tagID);
                    // no routine knows the tag: offer to make one
                    if (RoutineStarts.isNewTag(this, started, tagID))
                        offerNewTag(mSharedPrefs, tagID);
                    else
                        started.whenQueued(this::finish);
                },
                () -> fireEntry(mSharedPrefs, tagID));
    }

    /** A cold start does not know the entitlement yet, so it is asked for first. Without it nothing is said. */
    private void offerNewTag(SharedPrefUtil mSharedPrefs, String tagID) {
        WidgetEntitlement.INSTANCE.resolveRepository(status -> runOnUiThread(() -> {
            if (isDestroyed() || isFinishing())
                return;
            switch (NewTagOffer.of(status == WidgetPremium.PREMIUM, mSharedPrefs.isStartupSecurityEnabled())) {
                case EDITOR:
                    startActivity(RoutineEditorActivity.Companion.intentAddTag(this, tagID));
                    break;
                case APP:
                    Toast.makeText(getApplicationContext(), R.string.routine_tag_unlock, Toast.LENGTH_LONG).show();
                    startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    break;
                default:
                    break;
            }
            finish();
        }));
    }

    private void fireEntry(SharedPrefUtil mSharedPrefs, String tagID) {
        final NFCInfo foundNFC = TodaysStarts.index(this, mSharedPrefs).nfc(tagID);
        if (foundNFC == null) {
            finish();
            return;
        }
        final RoutineDispatcher.Dispatched routines = RoutineDispatcher.dispatch(this, TriggerKind.NFC, foundNFC.getId(), TriggerEvent.FIRE);
        // a routine took the tag over, or it has no device of its own: stay only until the routines are queued
        if (!StartIndex.ownRuns(routines.ownMayFire(), foundNFC.getSwitchIdx())) {
            routines.whenQueued(this::finish);
            return;
        }
        TriggerFire.run(this, TriggerKind.NFC, TriggerEvent.FIRE, foundNFC.getSwitchIdx(), foundNFC.getSwitchPassword(),
                foundNFC.getValue(), foundNFC.isSceneOrGroup(), foundNFC.getServerId(), foundNFC.getServerName(), foundNFC.getId(),
                WidgetDeadline.TOTAL_MS, outcome -> {
                    Log.d(TAG, "NFC trigger: " + outcome);
                    finish();
                });
    }

    private static String tagIdOf(Intent intent) {
        if (intent == null)
            return null;
        Tag tag = null;
        try {
            tag = IntentCompat.getParcelableExtra(intent, NfcAdapter.EXTRA_TAG, Tag.class);
        } catch (RuntimeException ignored) {
            // a foreign parcelable under that key: not a tag
        }
        return NfcTagIntent.tagId(intent.getAction(), tag != null, tag != null ? tag.getId() : null);
    }
}