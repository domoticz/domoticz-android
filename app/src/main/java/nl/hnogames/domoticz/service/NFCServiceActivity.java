
package nl.hnogames.domoticz.service;

import android.content.Intent;
import android.nfc.NfcAdapter;
import android.nfc.Tag;
import android.os.Bundle;
import android.util.Log;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.IntentCompat;

import java.util.ArrayList;

import nl.hnogames.domoticz.containers.NFCInfo;
import nl.hnogames.domoticz.theme.ThemeManager;
import nl.hnogames.domoticz.triggers.NfcTagIntent;
import nl.hnogames.domoticz.triggers.TriggerEvent;
import nl.hnogames.domoticz.triggers.TriggerFire;
import nl.hnogames.domoticz.triggers.TriggerKind;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.widgets.WidgetDeadline;

public class NFCServiceActivity extends AppCompatActivity {
    private final String TAG = NFCServiceActivity.class.getSimpleName();

    @Override
    public void onCreate(Bundle savedInstanceState) {
        ThemeManager.apply(this);
        EdgeToEdge.enable(this);
        ThemeManager.updateStatusBarContrast(this);

        super.onCreate(savedInstanceState);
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
        Log.i(TAG, "NFC ID Found: " + tagID);

        NFCInfo foundNFC = null;
        ArrayList<NFCInfo> nfcList = mSharedPrefs.getNFCList();
        if (nfcList != null) {
            for (NFCInfo n : nfcList) {
                if (tagID.equals(n.getId()))
                    foundNFC = n;
            }
        }
        if (foundNFC == null || !foundNFC.isEnabled()) {
            finish();
            return;
        }
        TriggerFire.run(this, TriggerKind.NFC, TriggerEvent.FIRE, foundNFC.getSwitchIdx(), foundNFC.getSwitchPassword(),
                foundNFC.getValue(), foundNFC.isSceneOrGroup(), foundNFC.getServerId(), foundNFC.getServerName(),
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
        byte[] extraId = null;
        try {
            extraId = intent.getByteArrayExtra(NfcAdapter.EXTRA_ID);
        } catch (RuntimeException ignored) {
        }
        return NfcTagIntent.tagId(intent.getAction(), tag != null, tag != null ? tag.getId() : null, extraId);
    }
}