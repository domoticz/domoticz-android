
package nl.hnogames.domoticz.onboarding.fragments;

import nl.hnogames.domoticz.utils.InsetsUtil;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.Navigation;

import com.google.android.material.card.MaterialCardView;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.onboarding.OnboardingActivity;
import nl.hnogames.domoticz.onboarding.OnboardingViewModel;

public class SetupMethodFragment extends Fragment {

    private OnboardingViewModel viewModel;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_onboarding_setup_method, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        InsetsUtil.padFullScreenForm(view);

        viewModel = ((OnboardingActivity) requireActivity()).getViewModel();

        view.findViewById(R.id.btn_back).setOnClickListener(v ->
            requireActivity().getOnBackPressedDispatcher().onBackPressed()
        );

        MaterialCardView cardDemo = view.findViewById(R.id.card_demo);
        // MaterialCardView cardQrCode = view.findViewById(R.id.card_qr_code); // Disabled until Domoticz supports QR generation
        MaterialCardView cardManual = view.findViewById(R.id.card_manual);

        cardDemo.setOnClickListener(v -> {
            viewModel.setDemoConfiguration();
            Navigation.findNavController(v).navigate(R.id.action_setup_method_to_connection_test);
        });

        // QR Code scanning disabled - Domoticz doesn't generate QR codes yet
        // cardQrCode.setOnClickListener(v ->
        //     Navigation.findNavController(v).navigate(R.id.action_setup_method_to_qr_scanner)
        // );

        cardManual.setOnClickListener(v ->
            Navigation.findNavController(v).navigate(R.id.action_setup_method_to_basic_config)
        );
    }
}

