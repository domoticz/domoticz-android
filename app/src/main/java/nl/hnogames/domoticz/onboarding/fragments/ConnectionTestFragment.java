
package nl.hnogames.domoticz.onboarding.fragments;

import nl.hnogames.domoticz.utils.InsetsUtil;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.Set;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.ServerSettingsActivity;
import nl.hnogames.domoticz.helpers.StaticHelper;
import nl.hnogames.domoticz.onboarding.OnboardingActivity;
import nl.hnogames.domoticz.permissions.Feature;
import nl.hnogames.domoticz.permissions.LocalNetwork;
import nl.hnogames.domoticz.permissions.PermissionGate;
import nl.hnogames.domoticz.permissions.PermissionManager;
import nl.hnogames.domoticz.sensors.SensorSignIn;
import nl.hnogames.domoticz.onboarding.OnboardingViewModel;
import nl.hnogames.domoticz.utils.SharedPrefUtil;
import nl.hnogames.domoticzapi.Containers.DevicesInfo;
import nl.hnogames.domoticzapi.Containers.ServerInfo;
import nl.hnogames.domoticzapi.Containers.VersionInfo;
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver;
import nl.hnogames.domoticzapi.Interfaces.VersionReceiver;
import nl.hnogames.domoticzapi.Utils.ServerUtil;

public class ConnectionTestFragment extends Fragment {

    private PermissionManager permissionManager;
    private OnboardingViewModel viewModel;
    private View progressLayout;
    private View successLayout;
    private View errorLayout;
    private TextView successMessage;
    private TextView errorMessage;
    private MaterialButton btnFinish;
    private MaterialButton btnRetry;
    private MaterialButton btnEditSettings;
    private SharedPrefUtil sharedPrefs;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        permissionManager = PermissionManager.forFragment(this, this::onPermissionResult);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_onboarding_connection_test, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        InsetsUtil.padFullScreenForm(view);

        viewModel = ((OnboardingActivity) requireActivity()).getViewModel();
        sharedPrefs = new SharedPrefUtil(requireContext());

        progressLayout = view.findViewById(R.id.progress_layout);
        successLayout = view.findViewById(R.id.success_layout);
        errorLayout = view.findViewById(R.id.error_layout);
        successMessage = view.findViewById(R.id.success_message);
        errorMessage = view.findViewById(R.id.error_message);
        btnFinish = view.findViewById(R.id.btn_finish);
        btnRetry = view.findViewById(R.id.btn_retry);
        btnEditSettings = view.findViewById(R.id.btn_edit_settings);

        btnFinish.setOnClickListener(v -> finishOnboarding(true));
        btnRetry.setOnClickListener(v -> startConnectionTest());
        btnEditSettings.setOnClickListener(v -> requireActivity().getOnBackPressedDispatcher().onBackPressed());

        observeViewModel();

        // Auto-start test
        startConnectionTest();
    }

    private void observeViewModel() {
        viewModel.getValidationState().observe(getViewLifecycleOwner(), state -> {
            switch (state) {
                case IDLE:
                    showProgress();
                    break;
                case VALIDATING:
                    showProgress();
                    break;
                case SUCCESS:
                    String msg = viewModel.getValidationMessage().getValue();
                    showSuccess(msg != null ? msg : getString(R.string.connection_successful));
                    break;
                case ERROR:
                    String errMsg = viewModel.getValidationMessage().getValue();
                    showError(errMsg != null ? errMsg : getString(R.string.connection_failed));
                    break;
            }
        });
    }

    private void startConnectionTest() {
        // Android 17+: a server on the local network needs the local network permission
        if (LocalNetwork.usesLocalNetwork(StaticHelper.getServerUtil(requireContext()).getActiveServer())
                && !PermissionGate.isUsable(requireContext(), Feature.LOCAL_NETWORK)) {
            permissionManager.request(Feature.LOCAL_NETWORK);
            return;
        }

        testConnection();
    }

    private void testConnection() {
        viewModel.setValidationState(OnboardingViewModel.ValidationState.VALIDATING);

        // Save configuration to server
        ServerUtil.Result saved = saveConfiguration();
        if (saved != ServerUtil.Result.OK) {
            viewModel.setValidationMessage(getString(ServerSettingsActivity.errorMessage(saved)));
            viewModel.setValidationState(OnboardingViewModel.ValidationState.ERROR);
            sharedPrefs.setWelcomeWizardSuccess(false);
            return;
        }

        // Test connection
        StaticHelper.getDomoticz(requireContext()).getServerVersion(new VersionReceiver() {
            @Override
            public void onReceiveVersion(VersionInfo version) {
                if (isAdded()) {
                    String tempMessage = getString(R.string.welcome_msg_serverVersion) + ": " + version.getVersion();

                    StaticHelper.getDomoticz(requireContext()).getDevices(new DevicesReceiver() {
                        @Override
                        public void onReceiveDevices(ArrayList<DevicesInfo> mDevicesInfo) {
                            if (isAdded()) {
                                String fullMessage = tempMessage + "\n" +
                                        String.format(getString(R.string.welcome_msg_numberOfDevices), mDevicesInfo.size());
                                viewModel.setValidationMessage(fullMessage);
                                viewModel.setValidationState(OnboardingViewModel.ValidationState.SUCCESS);
                                sharedPrefs.setWelcomeWizardSuccess(true);
                            }
                        }

                        @Override
                        public void onReceiveDevice(DevicesInfo mDevicesInfo) {}

                        @Override
                        public void onError(Exception error) {
                            if (isAdded()) {
                                viewModel.setValidationMessage(tempMessage);
                                viewModel.setValidationState(OnboardingViewModel.ValidationState.SUCCESS);
                                sharedPrefs.setWelcomeWizardSuccess(true);
                            }
                        }
                    }, 0, null);
                }
            }

            @Override
            public void onError(Exception error) {
                if (isAdded()) {
                    String errorMsg = StaticHelper.getDomoticz(requireContext()).getErrorMessage(error);
                    viewModel.setValidationMessage(errorMsg);
                    viewModel.setValidationState(OnboardingViewModel.ValidationState.ERROR);
                    sharedPrefs.setWelcomeWizardSuccess(false);
                }
            }
        });
    }

    private ServerUtil.Result saveConfiguration() {
        ServerUtil serverUtil = StaticHelper.getServerUtil(requireContext());
        // edit a copy of the active server: it keeps its id, place and other settings
        ServerInfo original = serverUtil.getActiveServer();
        ServerInfo server = ServerUtil.copyOf(original);
        // Save to server config
        String serverName = viewModel.getServerName().getValue();
        String serverAddress = viewModel.getServerAddress().getValue();
        String serverPort = viewModel.getServerPort().getValue();
        Boolean useHttps = viewModel.getUseHttps().getValue();
        String serverDirectory = viewModel.getServerDirectory().getValue();
        String username = viewModel.getUsername().getValue();
        String password = viewModel.getPassword().getValue();
        Boolean useDifferentLocal = viewModel.getUseDifferentLocalAddress().getValue();

        server.setServerName(serverName);
        server.setRemoteServerUrl(serverAddress);
        server.setRemoteServerPort(serverPort);
        server.setRemoteServerSecure(useHttps != null && useHttps);
        server.setRemoteServerDirectory(serverDirectory != null ? serverDirectory : "");
        server.setRemoteServerUsername(username != null ? username : "");
        server.setRemoteServerPassword(password != null ? password : "");

        if (useDifferentLocal != null && useDifferentLocal) {
            // Save local server settings
            String localAddress = viewModel.getLocalServerAddress().getValue();
            String localPort = viewModel.getLocalServerPort().getValue();
            Boolean localUseHttps = viewModel.getLocalUseHttps().getValue();
            String localDirectory = viewModel.getLocalServerDirectory().getValue();
            String localUsername = viewModel.getLocalUsername().getValue();
            String localPassword = viewModel.getLocalPassword().getValue();
            Set<String> localSsids = viewModel.getLocalWifiSsids().getValue();

            server.setIsLocalServerAddressDifferent(true);
            server.setLocalServerUrl(localAddress != null ? localAddress : serverAddress);
            server.setLocalServerPort(localPort != null ? localPort : serverPort);
            server.setLocalServerSecure(localUseHttps != null && localUseHttps);
            server.setLocalServerDirectory(localDirectory != null ? localDirectory : "");
            server.setLocalServerUsername(localUsername != null ? localUsername : "");
            server.setLocalServerPassword(localPassword != null ? localPassword : "");

            if (localSsids != null && !localSsids.isEmpty()) {
                server.setLocalServerSsid(new ArrayList<>(localSsids));
            }
        } else {
            server.setLocalSameAddressAsRemote();
            server.setIsLocalServerAddressDifferent(false);
        }

        ServerUtil.Result result =
                serverUtil.updateServer(original.getServerUniqueId(), original.getServerName(), server);
        if (result == ServerUtil.Result.OK)
            SensorSignIn.saved(requireContext(), original, server);
        return result;
    }

    private void showProgress() {
        progressLayout.setVisibility(View.VISIBLE);
        successLayout.setVisibility(View.GONE);
        errorLayout.setVisibility(View.GONE);
    }

    private void showSuccess(String message) {
        progressLayout.setVisibility(View.GONE);
        successLayout.setVisibility(View.VISIBLE);
        errorLayout.setVisibility(View.GONE);
        successMessage.setText(message);
    }

    private void showError(String message) {
        progressLayout.setVisibility(View.GONE);
        successLayout.setVisibility(View.GONE);
        errorLayout.setVisibility(View.VISIBLE);
        errorMessage.setText(message);
    }

    private void finishOnboarding(boolean success) {
        ((OnboardingActivity) requireActivity()).finishOnboarding(success);
    }

    private void onPermissionResult(Feature feature, boolean granted) {
        if (feature != Feature.LOCAL_NETWORK)
            return;
        if (granted) {
            testConnection();
            return;
        }

        viewModel.setValidationMessage(getString(R.string.permission_desc_local_network));
        viewModel.setValidationState(OnboardingViewModel.ValidationState.ERROR);
        sharedPrefs.setWelcomeWizardSuccess(false);
    }
}
