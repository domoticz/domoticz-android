
package nl.hnogames.domoticz;

import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ListView;

import androidx.appcompat.widget.Toolbar;
import androidx.coordinatorlayout.widget.CoordinatorLayout;

import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.Locale;

import nl.hnogames.domoticz.adapters.SpeechAdapter;
import nl.hnogames.domoticz.app.AppCompatAssistActivity;
import nl.hnogames.domoticz.permissions.Feature;
import nl.hnogames.domoticz.permissions.PermissionGate;
import nl.hnogames.domoticz.permissions.PermissionManager;
import nl.hnogames.domoticz.containers.SpeechInfo;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticz.speech.SpeechCapture;
import nl.hnogames.domoticz.speech.SpeechMatcher;
import nl.hnogames.domoticz.speech.SpeechSheet;
import nl.hnogames.domoticz.interfaces.SpeechClickListener;
import nl.hnogames.domoticz.ui.dialog.DevicePickerDialog;
import nl.hnogames.domoticz.utils.DeviceUtils;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.utils.UsefulBits;
import nl.hnogames.domoticzapi.Containers.DevicesInfo;
import nl.hnogames.domoticzapi.DomoticzValues;
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver;
import nl.hnogames.domoticz.ui.dialog.DialogFactory;


public class SpeechSettingsActivity extends AppCompatAssistActivity implements SpeechClickListener {

    boolean result = false;
    private SharedPrefUtil mSharedPrefs;
    private CoordinatorLayout coordinatorLayout;
    private ArrayList<SpeechInfo> SpeechList;
    private SpeechAdapter adapter;

    private Toolbar toolbar;

    private PermissionManager permissionManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        mSharedPrefs = new SharedPrefUtil(this);

        if (!UsefulBits.isEmpty(mSharedPrefs.getDisplayLanguage()))
            UsefulBits.setDisplayLanguage(this, mSharedPrefs.getDisplayLanguage());
        super.onCreate(savedInstanceState);
        permissionManager = PermissionManager.forActivity(this, (feature, granted) -> {
            if (granted && feature == Feature.SPEECH)
                SpeechSheet.showCapture(getSupportFragmentManager());
        });
        SpeechSheet.listenCapture(getSupportFragmentManager(), this, this::processResult);
        setContentView(R.layout.activity_speech_settings);
        toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        coordinatorLayout = findViewById(R.id.coordinatorLayout);

        if (getSupportActionBar() != null)
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        this.setTitle(R.string.category_Speech);

        SpeechList = mSharedPrefs.getSpeechList();
        adapter = new SpeechAdapter(this, SpeechList, this);

        createListView();

        UsefulBits.showSnackbar(this, coordinatorLayout, R.string.Speech_register, Snackbar.LENGTH_SHORT);
    }

    private void createListView() {
        ListView listView = findViewById(R.id.listView);
        listView.setAdapter(adapter);
        listView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> adapterView, View view, int item, long id) {
                showEditDialog(SpeechList.get(item));
            }
        });
        listView.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> parent, View view, final int position, long id) {
                SpeechInfo speech = SpeechList.get(position);
                if (speech.getSwitchIdx() > 0) {
                    speech.setSwitchIdx(0);
                    speech.setSwitchName(null);
                    speech.setSwitchPassword(null);
                    speech.setValue(null);
                    updateSpeech(speech);
                    UsefulBits.showSnackbar(SpeechSettingsActivity.this, coordinatorLayout, R.string.switch_connection_removed, Snackbar.LENGTH_LONG);
                    adapter.notifyDataSetChanged();
                } else
                    getSwitchesAndShowSwitchesDialog(speech);
                return true;
            }
        });
    }

    private void showEditDialog(final SpeechInfo mSpeechInfo) {
        DialogFactory.input(this, getString(R.string.Speech_edit), getString(R.string.Speech_name),
                getString(R.string.category_Speech), mSpeechInfo.getName(),
                getString(R.string.ok), getString(R.string.cancel), input -> {
                    if (!UsefulBits.isEmpty(input)) {
                        mSpeechInfo.setName(input);
                        updateSpeech(mSpeechInfo);
                    }
                });
    }

    private void getSwitchesAndShowSwitchesDialog(final SpeechInfo qrInfo) {
        StaticHelper.getDomoticz(SpeechSettingsActivity.this).getDevices(new DevicesReceiver() {
            @Override

            public void onReceiveDevices(ArrayList<DevicesInfo> switches) {
                showSwitchesDialog(qrInfo, switches);
            }

            @Override

            public void onReceiveDevice(DevicesInfo mDevicesInfo) {
            }

            @Override

            public void onError(Exception error) {
                UsefulBits.showSnackbarWithAction(SpeechSettingsActivity.this, coordinatorLayout, SpeechSettingsActivity.this.getString(R.string.unable_to_get_switches), Snackbar.LENGTH_SHORT,
                        null, new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                getSwitchesAndShowSwitchesDialog(qrInfo);
                            }
                        }, SpeechSettingsActivity.this.getString(R.string.retry));
            }
        }, 0, "all");
    }

    private void showSwitchesDialog(
            final SpeechInfo SpeechInfo,
            final ArrayList<DevicesInfo> switches) {

        final ArrayList<DevicesInfo> supportedSwitches = new ArrayList<>();
        for (DevicesInfo d : switches) {
            if (DeviceUtils.isAutomatedToggableDevice(d))
                supportedSwitches.add(d);
        }

        DevicePickerDialog.show(
                SpeechSettingsActivity.this, supportedSwitches,
                StaticHelper.getDomoticz(SpeechSettingsActivity.this),
                new DevicePickerDialog.Listener() {
            @Override
            public void onDismiss(int selectedSwitchIDX, String selectedSwitchPassword, String selectedSwitchName, boolean isSceneOrGroup) {
                SpeechInfo.setSwitchIdx(selectedSwitchIDX);
                SpeechInfo.setSwitchPassword(selectedSwitchPassword);
                SpeechInfo.setSwitchName(selectedSwitchName);
                SpeechInfo.setSceneOrGroup(isSceneOrGroup);

                if (!isSceneOrGroup) {
                    for (DevicesInfo s : supportedSwitches) {
                        if (s.getIdx() == selectedSwitchIDX && s.getSwitchTypeVal() == DomoticzValues.Device.Type.Value.SELECTOR)
                            showSelectorDialog(SpeechInfo, s);
                        else
                            updateSpeech(SpeechInfo);
                    }
                } else {
                    updateSpeech(SpeechInfo);
                }
            }
        });
    }

    private void showSelectorDialog(final SpeechInfo SpeechInfo, DevicesInfo selector) {
        final ArrayList<String> levelNames = selector.getLevelNames();
        DialogFactory.list(this, getString(R.string.selector_value), new ArrayList<CharSequence>(levelNames), which -> {
            SpeechInfo.setValue(String.valueOf(levelNames.get(which)));
            updateSpeech(SpeechInfo);
        });
    }

    public void updateSpeech(SpeechInfo SpeechInfo) {
        if (SpeechList == null)
            SpeechList = new ArrayList<>();

        boolean found = false;
        int i = 0;
        for (SpeechInfo l : SpeechList) {
            if (l.getId().equals(SpeechInfo.getId())) {
                SpeechList.set(i, SpeechInfo);
                found = true;
            }
            i++;
        }
        if (!found)//add new
            SpeechList.add(SpeechInfo);

        mSharedPrefs.saveSpeechList(SpeechList);
        adapter.data = SpeechList;
        adapter.notifyDataSetChanged();
    }

    private boolean showNoDeviceAttachedDialog(final SpeechInfo SpeechInfo) {
        DialogFactory.confirm(this, R.string.noSwitchSelected_title,
                getString(R.string.noSwitchSelected_explanation_Speech)
                        + UsefulBits.newLine()
                        + UsefulBits.newLine()
                        + getString(R.string.noSwitchSelected_connectOneNow),
                R.string.yes, R.string.no, () -> {
            getSwitchesAndShowSwitchesDialog(SpeechInfo);
            result = true;
                });
        return result;
    }

    @Override
    public boolean onEnableClick(SpeechInfo Speech, boolean checked) {
        if (Speech.getSwitchIdx() <= 0 && checked)
            return showNoDeviceAttachedDialog(Speech);
        else {
            Speech.setEnabled(checked);
            updateSpeech(Speech);
            return checked;
        }
    }

    @Override
    public void onRemoveClick(SpeechInfo Speech) {
        showRemoveUndoSnackbar(Speech);
    }

    private void showRemoveUndoSnackbar(final SpeechInfo SpeechInfo) {
        // remove location from list view
        removeSpeechFromListView(SpeechInfo);

        // Show snackbar with undo option
        String text = String.format(getString(R.string.something_deleted),
                getString(R.string.Speech));

        UsefulBits.showSnackbarWithAction(this, coordinatorLayout, text, Snackbar.LENGTH_SHORT, new Snackbar.Callback() {
            @Override
            public void onDismissed(Snackbar snackbar, int event) {
                super.onDismissed(snackbar, event);

                switch (event) {
                    case Snackbar.Callback.DISMISS_EVENT_TIMEOUT:
                    case Snackbar.Callback.DISMISS_EVENT_CONSECUTIVE:
                    case Snackbar.Callback.DISMISS_EVENT_MANUAL:
                    case Snackbar.Callback.DISMISS_EVENT_ACTION:
                    case Snackbar.Callback.DISMISS_EVENT_SWIPE:
                        removeSpeechFromListView(SpeechInfo);
                        break;
                }
            }
        }, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                updateSpeech(SpeechInfo);//undo
            }
        }, this.getString(R.string.undo));
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        try {
            if (mSharedPrefs.isSpeechEnabled())
                getMenuInflater().inflate(R.menu.menu_speech, menu);
        } catch (Exception ex) {
            ex.printStackTrace();
        }
        return super.onCreateOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int itemId = item.getItemId();
        if (itemId == android.R.id.home) {
            finish();
            return true;
        } else if (itemId == R.id.action_speech) {
            if (PermissionGate.isUsable(this, Feature.SPEECH))
                SpeechSheet.showCapture(getSupportFragmentManager());
            else
                permissionManager.request(Feature.SPEECH);
            return true;
        }

        return super.onOptionsItemSelected(item);
    }

    private void removeSpeechFromListView(SpeechInfo SpeechInfo) {
        SpeechList.remove(SpeechInfo);
        mSharedPrefs.saveSpeechList(SpeechList);

        adapter.data = SpeechList;
        adapter.notifyDataSetChanged();
    }

    /* Called with the phrase the user chose in the speech sheet */
    protected void processResult(final String speechText) {
        final Locale locale = UsefulBits.getDisplayLocale(this);
        final SpeechMatcher matcher = new SpeechMatcher("", "", locale);
        if (!SpeechCapture.exists(speechText, SpeechList, matcher::normalize)) {
            final String phrase = matcher.normalize(speechText);
            UsefulBits.showSnackbar(SpeechSettingsActivity.this, coordinatorLayout, getString(R.string.Speech_saved) + ": " + phrase, Snackbar.LENGTH_SHORT);
            SpeechInfo SpeechInfo = new SpeechInfo();
            SpeechInfo.setId(phrase);
            SpeechInfo.setName(phrase);
            updateSpeech(SpeechInfo);
        } else {
            UsefulBits.showSnackbar(this, coordinatorLayout, R.string.Speech_exists, Snackbar.LENGTH_SHORT);
        }
    }
}
