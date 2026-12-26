
package nl.hnogames.domoticz.welcome;

import android.annotation.SuppressLint;
import android.content.Context;
import android.net.wifi.ScanResult;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.appcompat.widget.AppCompatEditText;
import androidx.fragment.app.Fragment;

import com.google.android.material.switchmaterial.SwitchMaterial;
import com.isupatches.wisefy.WiseFy;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.ServerSettingsActivity;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticz.permissions.Feature;
import nl.hnogames.domoticz.permissions.LocalNetwork;
import nl.hnogames.domoticz.permissions.PermissionGate;
import nl.hnogames.domoticz.permissions.PermissionManager;
import nl.hnogames.domoticz.sensors.SensorSignIn;
import nl.hnogames.domoticz.ui.MultiSelectionSpinner;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticz.utils.UsefulBits;
import nl.hnogames.domoticzapi.Containers.ServerInfo;
import nl.hnogames.domoticzapi.DomoticzValues;
import nl.hnogames.domoticzapi.Utils.ServerUtil;
import nl.hnogames.domoticz.ui.dialog.DialogFactory;

public class SetupServerSettings extends Fragment {

    private static final String INSTANCE = "INSTANCE";
    private SharedPrefUtil mSharedPrefs;
    private String updateServerName;
    private AppCompatEditText remote_server_input, remote_port_input,
            remote_username_input, remote_password_input,
            remote_directory_input, local_server_input, local_password_input,
            local_username_input, local_port_input, local_directory_input, server_name_input;

    private Spinner remote_protocol_spinner, local_protocol_spinner;
    private SwitchMaterial localServer_switch;
    private int remoteProtocolSelectedPosition, localProtocolSelectedPosition;
    private View v;
    private boolean hasBeenVisibleToUser = false;
    private MultiSelectionSpinner local_wifi_spinner;
    private ServerInfo newServer = new ServerInfo();
    private String originalId;
    private boolean isUpdateRequest = false;

    private PermissionManager permissionManager;
    private boolean ssidBackgroundAsked = false;
    private boolean localNetworkAsked = false;

    public static SetupServerSettings newInstance(int instance) {
        SetupServerSettings f = new SetupServerSettings();

        Bundle bdl = new Bundle(1);
        bdl.putInt(INSTANCE, instance);
        f.setArguments(bdl);

        return f;
    }

    @Override
    public void onAttach(Context context) {
        super.onAttach(context);
        mSharedPrefs = new SharedPrefUtil(context);

        Bundle extras = getArguments();
        if (extras != null) {
            updateServerName = extras.getString("SERVERNAME");
            ServerInfo stored = StaticHelper.getServerUtil(context).getServerInfo(updateServerName);
            if (stored != null) {
                // edit a copy: nothing changes until it is saved
                isUpdateRequest = true;
                originalId = stored.getServerUniqueId();
                newServer = ServerUtil.copyOf(stored);
            }
        }
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        permissionManager = PermissionManager.forFragment(this, this::onPermissionResult);
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        v = inflater.inflate(R.layout.fragment_add_server, container, false);
        getLayoutReferences();
        setPreferenceValues();
        return v;
    }

    @Override
    public void setUserVisibleHint(boolean isVisibleToUser) {
        super.setUserVisibleHint(isVisibleToUser);

        if (!isVisibleToUser) {
            if (hasBeenVisibleToUser) writePreferenceValues();
        } else hasBeenVisibleToUser = true;
    }

    private void getLayoutReferences() {
        Button saveButton = v.findViewById(R.id.save_server);
        server_name_input = v.findViewById(R.id.server_name_input);
        remote_server_input = v.findViewById(R.id.remote_server_input);
        remote_port_input = v.findViewById(R.id.remote_port_input);
        remote_username_input = v.findViewById(R.id.remote_username_input);
        remote_password_input = v.findViewById(R.id.remote_password_input);
        remote_directory_input = v.findViewById(R.id.remote_directory_input);
        remote_protocol_spinner = v.findViewById(R.id.remote_protocol_spinner);
        local_server_input = v.findViewById(R.id.local_server_input);
        local_port_input = v.findViewById(R.id.local_port_input);
        local_username_input = v.findViewById(R.id.local_username_input);
        local_password_input = v.findViewById(R.id.local_password_input);
        local_directory_input = v.findViewById(R.id.local_directory_input);
        local_protocol_spinner = v.findViewById(R.id.local_protocol_spinner);
        local_wifi_spinner = v.findViewById(R.id.local_wifi);
        CheckBox cbShowPassword = v.findViewById(R.id.showpassword);
        CheckBox cbShowPasswordLocal = v.findViewById(R.id.showpasswordlocal);
        Button btnManualSSID = v.findViewById(R.id.set_ssid);

        btnManualSSID.setOnClickListener(v -> DialogFactory.input(requireContext(),
                getString(R.string.welcome_ssid_button_prompt), getString(R.string.welcome_msg_no_ssid_found),
                null, null, getString(R.string.ok), null, input -> {
                    if (input == null || input.trim().isEmpty())
                        return;
                    Set<String> ssidFromPrefs = newServer.getLocalServerSsid();
                    final ArrayList<String> ssidListFromPrefs = new ArrayList<>();
                    if (ssidFromPrefs != null) {
                        if (ssidFromPrefs.size() > 0) {
                            for (String wifi : ssidFromPrefs) {
                                ssidListFromPrefs.add(wifi);
                            }
                        }
                    }

                    ssidListFromPrefs.add(input);
                    newServer.setLocalServerSsid(ssidListFromPrefs);
                    setSsid_spinner();
                }));

        v.findViewById(R.id.server_settings_title).setVisibility(View.GONE);

        final LinearLayout localServerSettingsLayout = v.findViewById(R.id.local_server_settings);
        localServer_switch = v.findViewById(R.id.localServer_switch);
        localServer_switch.setChecked(false);//default setting
        localServer_switch.setOnCheckedChangeListener((compoundButton, checked) -> {
            if (checked) localServerSettingsLayout.setVisibility(View.VISIBLE);
            else localServerSettingsLayout.setVisibility(View.GONE);
            if (checked && compoundButton.isPressed() && !PermissionGate.hasForeground(requireContext(), Feature.LOCAL_SSID))
                permissionManager.request(Feature.LOCAL_SSID, false);
        });
        cbShowPassword.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (!isChecked) {
                remote_password_input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
                remote_password_input.setSelection(remote_password_input.getText().length());
            } else {
                remote_password_input.setInputType(InputType.TYPE_CLASS_TEXT);
                remote_password_input.setSelection(remote_password_input.getText().length());
            }
        });
        cbShowPasswordLocal.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (!isChecked) {
                local_password_input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
                local_password_input.setSelection(local_password_input.getText().length());
            } else {
                local_password_input.setInputType(InputType.TYPE_CLASS_TEXT);
                local_password_input.setSelection(local_password_input.getText().length());
            }
        });
        saveButton.setOnClickListener(v -> checkConnectionData());
    }

    private void checkConnectionData() {
        buildServerInfo();

        String status = StaticHelper.getDomoticz(getContext()).isConnectionDataComplete(newServer, false);
        if (UsefulBits.isEmpty(newServer.getServerName())) {
            showErrorPopup(getString(R.string.welcome_msg_connectionDataIncompleteName) + "\n\n"
                    + getString(R.string.welcome_msg_correctOnPreviousPage));
        } else if (!UsefulBits.isEmpty(status)) {
            showErrorPopup(getString(R.string.welcome_msg_connectionDataIncomplete) + "\n\n" + status + "\n\n"
                    + getString(R.string.welcome_msg_correctOnPreviousPage));
        } else if (!StaticHelper.getDomoticz(getContext()).isUrlValid(newServer)) {
            showErrorPopup(getString(R.string.welcome_msg_connectionDataInvalid) + "\n\n"
                    + getString(R.string.welcome_msg_correctOnPreviousPage));
        } else {
            writePreferenceValues();
        }
    }

    private void showErrorPopup(String error) {
        DialogFactory.message(requireActivity(), "Failed", error, getString(R.string.ok), null, false, R.drawable.info_24px);
    }

    private void setPreferenceValues() {
        if (newServer != null) {
            server_name_input.setText(newServer.getServerName());
            remote_username_input.setText(newServer.getRemoteServerUsername());
            remote_password_input.setText(newServer.getRemoteServerPassword());
            remote_server_input.setText(newServer.getRemoteServerUrl());
            remote_server_input.requestFocus();
            remote_port_input.setText(newServer.getRemoteServerPort());
            remote_directory_input.setText(newServer.getRemoteServerDirectory());

            local_username_input.setText(newServer.getLocalServerUsername());
            local_password_input.setText(newServer.getLocalServerPassword());
            local_server_input.setText(newServer.getLocalServerUrl());
            local_port_input.setText(newServer.getLocalServerPort());
            local_directory_input.setText(newServer.getLocalServerDirectory());
            localServer_switch.setChecked(newServer.getIsLocalServerAddressDifferent());
        } else {
            remote_username_input.setText("");
        }

        setProtocol_spinner();
        // Location is asked when the user turns the local server on, not when this screen opens
        if (PermissionGate.hasForeground(requireContext(), Feature.LOCAL_SSID))
            setSsid_spinner();
    }

    // guarded by PermissionGate
    @SuppressLint("MissingPermission")
    private void setSsid_spinner() {
        try {
            final ArrayList<String> ssidListFromPrefs = new ArrayList<>();
            final ArrayList<String> ssids = new ArrayList<>();
            if (newServer != null) {
                Set<String> ssidFromPrefs = newServer.getLocalServerSsid();
                //noinspection SpellCheckingInspection
                if (ssidFromPrefs != null) {
                    if (ssidFromPrefs.size() > 0) {
                        for (String wifi : ssidFromPrefs) {
                            ssids.add(wifi);
                            ssidListFromPrefs.add(wifi);
                        }

                        //quickly set the values
                        local_wifi_spinner.setTitle(R.string.welcome_ssid_spinner_prompt);
                        local_wifi_spinner.setEnabled(true);
                        local_wifi_spinner.setItems(ssids);
                        local_wifi_spinner.setSelection(ssidListFromPrefs);
                    }
                }
            }

            if (PermissionGate.hasForeground(requireContext(), Feature.LOCAL_SSID)) {
                WiseFy wisefy = new WiseFy.Brains(getActivity()).getSmarts();
                List<ScanResult> nearbyAccessPoints = wisefy.getNearbyAccessPoints(true);
                if (nearbyAccessPoints == null || nearbyAccessPoints.size() < 1) {
                    if (nearbyAccessPoints.size() <= 0) {
                        // No wifi ssid nearby found! Stored ones stay as they are; the message is
                        // shown unselected, so it can't be saved as a network
                        if (ssids.isEmpty()) {
                            local_wifi_spinner.setEnabled(false);
                            ssids.add(getString(R.string.welcome_msg_no_ssid_found));
                            local_wifi_spinner.setItems(ssids);
                        }
                    }
                } else {
                    for (ScanResult ssid : nearbyAccessPoints) {
                        if (!UsefulBits.isEmpty(ssid.SSID) && !ssids.contains(ssid.SSID))
                            ssids.add(ssid.SSID);
                    }
                    local_wifi_spinner.setTitle(R.string.welcome_ssid_spinner_prompt);
                    local_wifi_spinner.setItems(ssids);
                    local_wifi_spinner.setSelection(ssidListFromPrefs);
                }
            }
        } catch (Exception ex) {
        }
    }

    private void setProtocol_spinner() {
        String[] protocols = getResources().getStringArray(R.array.remote_server_protocols);
        ArrayAdapter<String> protocolAdapter
                = new ArrayAdapter<>(getActivity(), R.layout.spinner_list_item, protocols);
        remote_protocol_spinner.setAdapter(protocolAdapter);
        remote_protocol_spinner.setSelection(getPrefsDomoticzRemoteSecureIndex());
        remote_protocol_spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> adapterView,
                                       View view, int position, long id) {
                remoteProtocolSelectedPosition = position;
            }

            @Override
            public void onNothingSelected(AdapterView<?> adapterView) {
            }
        });

        local_protocol_spinner.setAdapter(protocolAdapter);
        local_protocol_spinner.setSelection(getPrefsDomoticzLocalSecureIndex());
        local_protocol_spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> adapterView,
                                       View view, int position, long id) {
                localProtocolSelectedPosition = position;
            }

            @Override
            public void onNothingSelected(AdapterView<?> adapterView) {
            }
        });
    }

    private void buildServerInfo() {
        ServerInfo server = ServerUtil.copyOf(newServer);
        server.setRemoteServerUsername(
                typed(remote_username_input, server.getRemoteServerUsername()));
        server.setRemoteServerPassword(
                typed(remote_password_input, server.getRemoteServerPassword()));
        server.setRemoteServerUrl(
                typed(remote_server_input, server.getRemoteServerUrl()));
        server.setRemoteServerPort(
                typed(remote_port_input, server.getRemoteServerPort()));
        server.setRemoteServerDirectory(
                typed(remote_directory_input, server.getRemoteServerDirectory()));
        server.setRemoteServerSecure(
                getSpinnerDomoticzRemoteSecureBoolean());

        if (!localServer_switch.isChecked()) {
            server.setLocalSameAddressAsRemote();
            server.setIsLocalServerAddressDifferent(false);
        } else {
            server.setLocalServerUsername(
                    typed(local_username_input, server.getLocalServerUsername()));
            server.setLocalServerPassword(
                    typed(local_password_input, server.getLocalServerPassword()));
            server.setLocalServerUrl(
                    typed(local_server_input, server.getLocalServerUrl()));
            server.setLocalServerPort(
                    typed(local_port_input, server.getLocalServerPort()));
            server.setLocalServerDirectory(
                    typed(local_directory_input, server.getLocalServerDirectory()));
            server.setLocalServerSecure(
                    getSpinnerDomoticzLocalSecureBoolean());
            server.setIsLocalServerAddressDifferent(true);
        }

        server.setServerName(typed(server_name_input, server.getServerName()));
        // no items in the spinner (no permission) gives null, which keeps the stored networks
        server.setLocalServerSsid(local_wifi_spinner.getSelectedStrings());
        newServer = server;
    }

    private static String typed(TextView field, String stored) {
        return ServerUtil.typedValue(field.getText().toString(), stored);
    }

    private void writePreferenceValues() {
        buildServerInfo();
        ServerUtil serverUtil = StaticHelper.getServerUtil(getContext());
        ServerInfo before = isUpdateRequest ? serverUtil.getServerInfo(updateServerName) : null;
        ServerUtil.Result result = isUpdateRequest
                ? serverUtil.updateServer(originalId, updateServerName, newServer)
                : serverUtil.addServer(newServer);
        if (result != ServerUtil.Result.OK) {
            showErrorPopup(getString(ServerSettingsActivity.errorMessage(result)));
            return;
        }
        SensorSignIn.saved(requireContext(), before, newServer);
        isUpdateRequest = true;
        originalId = newServer.getServerUniqueId();
        updateServerName = newServer.getServerName();
        finishSave();
    }

    /**
     * The server is stored. Before closing the screen: optionally allow detecting the local server in the
     * background (only when SSIDs were chosen) and, on Android 17+, allow access to the local network.
     */
    private void finishSave() {
        Context context = getContext();
        if (context == null || getActivity() == null)
            return;
        if (!ssidBackgroundAsked && newServer.getLocalServerSsid() != null && !newServer.getLocalServerSsid().isEmpty()
                && PermissionGate.hasForeground(context, Feature.LOCAL_SSID)
                && PermissionGate.isBackgroundMissing(context, Feature.LOCAL_SSID)) {
            ssidBackgroundAsked = true;
            permissionManager.request(Feature.LOCAL_SSID);
            return;
        }
        if (!localNetworkAsked && LocalNetwork.usesLocalNetwork(newServer)
                && !PermissionGate.isUsable(context, Feature.LOCAL_NETWORK)) {
            localNetworkAsked = true;
            permissionManager.request(Feature.LOCAL_NETWORK);
            return;
        }
        ((ServerSettingsActivity) getActivity()).ServerAdded(true);
    }

    private void onPermissionResult(Feature feature, boolean granted) {
        if (feature == Feature.LOCAL_SSID && granted && getView() != null && !ssidBackgroundAsked)
            setSsid_spinner();
        else if (feature == Feature.LOCAL_SSID && ssidBackgroundAsked)
            finishSave();
        else if (feature == Feature.LOCAL_NETWORK)
            finishSave();
    }

    private boolean getSpinnerDomoticzRemoteSecureBoolean() {
        String[] protocols = getResources().getStringArray(R.array.remote_server_protocols);
        return protocols[remoteProtocolSelectedPosition].equalsIgnoreCase(DomoticzValues.Protocol.SECURE);
    }

    private boolean getSpinnerDomoticzLocalSecureBoolean() {
        String[] protocols = getResources().getStringArray(R.array.remote_server_protocols);
        return protocols[localProtocolSelectedPosition].equalsIgnoreCase(DomoticzValues.Protocol.SECURE);
    }

    private int getPrefsDomoticzRemoteSecureIndex() {
        boolean isSecure = false;
        if (newServer != null)
            isSecure = newServer.getRemoteServerSecure();

        String[] protocols = getResources().getStringArray(R.array.remote_server_protocols);
        int i = 0;
        String protocolString;

        if (isSecure) protocolString = DomoticzValues.Protocol.SECURE;
        else protocolString = DomoticzValues.Protocol.INSECURE;

        for (String protocol : protocols) {
            if (protocol.equalsIgnoreCase(protocolString)) return i;
            i++;
        }
        return i;
    }

    private int getPrefsDomoticzLocalSecureIndex() {
        boolean isSecure = false;
        if (newServer != null)
            isSecure = newServer.getLocalServerSecure();

        String[] protocols = getResources().getStringArray(R.array.remote_server_protocols);
        int i = 0;
        String protocolString;

        if (isSecure) protocolString = DomoticzValues.Protocol.SECURE;
        else protocolString = DomoticzValues.Protocol.INSECURE;

        for (String protocol : protocols) {
            if (protocol.equalsIgnoreCase(protocolString)) return i;
            i++;
        }
        return i;
    }

    @Override
    public void onPause() {
        super.onPause();
    }
}
