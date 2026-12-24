
package nl.hnogames.domoticz.onboarding.fragments;

import nl.hnogames.domoticz.utils.InsetsUtil;
import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;

import nl.hnogames.domoticz.R;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import kotlin.Unit;
import nl.hnogames.domoticz.onboarding.OnboardingActivity;
import nl.hnogames.domoticz.triggers.routine.ImportWayOut;
import nl.hnogames.domoticz.ui.triggers.RoutineConfirmDialog;
import nl.hnogames.domoticz.utils.SharedPrefUtil;

public class ImportSettingsFragment extends Fragment {

    private final ActivityResultLauncher<Intent> importLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    if (result.getData().getData() != null) {
                        SharedPrefUtil sharedPrefs = new SharedPrefUtil(requireContext());
                        if (sharedPrefs.loadSharedPreferencesFromFile(result.getData().getData())) {
                            if (sharedPrefs.getImportNotice() == null) {
                                Toast.makeText(requireActivity(), R.string.settings_imported,
                                        Toast.LENGTH_LONG).show();
                                ((OnboardingActivity) requireActivity()).finishOnboarding(true);
                            } else {
                                // onboarding goes on when it has been read
                                RoutineConfirmDialog.notice(getChildFragmentManager(),
                                        getString(R.string.settings_imported), sharedPrefs.getImportNotice());
                            }
                        } else if (sharedPrefs.getImportRefusal() != null) {
                            // not a RoutineConfirmDialog notice: its button ends onboarding
                            MaterialAlertDialogBuilder refused = new MaterialAlertDialogBuilder(requireContext())
                                    .setTitle(R.string.settings_import_failed)
                                    .setMessage(sharedPrefs.getImportRefusal());
                            ImportWayOut wayOut = sharedPrefs.getImportWayOut();
                            if (wayOut == ImportWayOut.NONE) {
                                refused.setPositiveButton(android.R.string.ok, null);
                            } else {
                                refused.setNegativeButton(android.R.string.cancel, null)
                                        .setPositiveButton(wayOut.getLabel(), (dialog, which) ->
                                                startActivity(wayOut.intent(requireContext())));
                            }
                            refused.show();
                        } else {
                            Toast.makeText(requireActivity(), R.string.settings_import_failed,
                                    Toast.LENGTH_SHORT).show();
                        }
                    }
                }
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_onboarding_import, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        InsetsUtil.padFullScreenForm(view);
        RoutineConfirmDialog.listen(getChildFragmentManager(), getViewLifecycleOwner(), (action, payload) -> {
            ((OnboardingActivity) requireActivity()).finishOnboarding(true);
            return Unit.INSTANCE;
        });

        MaterialButton btnSelectFile = view.findViewById(R.id.btn_select_file);

        btnSelectFile.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            intent.putExtra(Intent.EXTRA_TITLE, "settings.txt");
            importLauncher.launch(intent);
        });
    }
}

