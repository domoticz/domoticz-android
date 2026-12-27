
package nl.hnogames.domoticz.service;

import nl.hnogames.domoticz.ui.message.AppMessages;
import nl.hnogames.domoticz.ui.message.MessageKind;
import nl.hnogames.domoticz.billing.EntitlementRepository;
import android.content.Intent;
import android.nfc.NfcAdapter;
import android.nfc.Tag;
import android.os.Bundle;
import android.util.Log;
import android.view.WindowManager;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.IntentCompat;


import nl.hnogames.domoticz.routines.engine.RoutineStarts;
import nl.hnogames.domoticz.MainActivity;
import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.routines.engine.NewTagOffer;
import nl.hnogames.domoticz.ui.routines.editor.RoutineEditorActivity;
import nl.hnogames.domoticz.routines.engine.RoutineDispatcher;
import nl.hnogames.domoticz.routines.NfcTagIntent;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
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

        final RoutineDispatcher.Dispatched started = RoutineStarts.tag(this, tagID);
        if (EntitlementRepository.isPaused()) {
            AppMessages.show(this, R.string.routines_paused, MessageKind.INFO, true);
            finish();
            return;
        }
        // no routine knows the tag: offer to make one
        if (RoutineStarts.isNewTag(this, started, tagID))
            offerNewTag(mSharedPrefs, tagID);
        else
            started.whenQueued(this::finish);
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
                    AppMessages.show(this, R.string.routine_tag_unlock, MessageKind.INFO, true);
                    startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    break;
                default:
                    break;
            }
            finish();
        }));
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