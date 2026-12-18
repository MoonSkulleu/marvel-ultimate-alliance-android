package com.izzy2lost.psx2;

import android.app.Dialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.DialogFragment;

import com.google.android.material.button.MaterialButton;

/**
 * First-run screen of the Marvel Ultimate Alliance build: a single custom
 * layout with an "Import" button for the PS2 BIOS and one for the game ROM.
 * "Play" unlocks once both are in place and boots the game straight away
 * (replaces the upstream three-step setup wizard).
 */
public class FirstRunDialogFragment extends DialogFragment {
    public static FirstRunDialogFragment newInstance() { return new FirstRunDialogFragment(); }

    private TextView statusBios;
    private TextView statusRom;
    private MaterialButton btnPlay;

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        try {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).onDialogOpened();
            }
        } catch (Throwable ignored) {}

        Dialog d = new Dialog(requireContext(), R.style.PSX2_FullScreenDialog);
        View content = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_first_run, null);
        d.setContentView(content);
        UiUtils.applySafeAreaPadding(content);

        statusBios = content.findViewById(R.id.status_bios);
        statusRom = content.findViewById(R.id.status_rom);
        btnPlay = content.findViewById(R.id.btn_play);

        content.findViewById(R.id.btn_import_bios).setOnClickListener(v -> {
            MainActivity activity = UiUtils.getMainActivity(this);
            if (activity != null) activity.launchBiosImport();
        });
        content.findViewById(R.id.btn_import_rom).setOnClickListener(v -> {
            MainActivity activity = UiUtils.getMainActivity(this);
            if (activity != null) activity.launchRomImport();
        });
        btnPlay.setOnClickListener(v -> {
            MainActivity activity = UiUtils.getMainActivity(this);
            if (activity != null) activity.finishFirstRun();
            dismissAllowingStateLoss();
        });

        d.setOnDismissListener(dialog -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).onDialogClosed();
            }
        });

        return d;
    }

    @Override
    public void onResume() {
        super.onResume();
        MainActivity activity = UiUtils.getMainActivity(this);
        if (activity != null) activity.setSetupWizardActive(true);
        hideSystemUI();
        refreshStatus();
    }

    @Override
    public void onPause() {
        super.onPause();
        showSystemUI();
    }

    @Override
    public void onDismiss(@NonNull android.content.DialogInterface dialog) {
        super.onDismiss(dialog);
        MainActivity activity = UiUtils.getMainActivity(this);
        if (activity != null) activity.setSetupWizardActive(false);
    }

    /** Re-reads the BIOS/ROM state; MainActivity calls this after each import. */
    public void refreshStatus() {
        try {
            if (statusBios == null || statusRom == null || btnPlay == null) return;
            MainActivity activity = UiUtils.getMainActivity(this);
            if (activity == null) return;

            boolean biosOk = BiosVerifier.hasAnyVerifiedBios(requireContext());
            boolean romOk = activity.hasVerifiedRom();

            statusBios.setText(biosOk ? "Imported ✓" : "Not imported yet");
            statusBios.setTextColor(ContextCompat.getColor(requireContext(),
                    biosOk ? R.color.md_theme_tertiary : R.color.md_theme_error));

            statusRom.setText(romOk ? "Verified ✓" : "Not imported yet");
            statusRom.setTextColor(ContextCompat.getColor(requireContext(),
                    romOk ? R.color.md_theme_tertiary : R.color.md_theme_error));

            btnPlay.setEnabled(biosOk && romOk);
        } catch (Throwable ignored) {}
    }

    private void hideSystemUI() {
        try {
            if (getDialog() != null && getDialog().getWindow() != null) {
                View decorView = getDialog().getWindow().getDecorView();
                decorView.setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                                | View.SYSTEM_UI_FLAG_FULLSCREEN);
            }
        } catch (Throwable ignored) {}
    }

    private void showSystemUI() {
        try {
            if (getDialog() != null && getDialog().getWindow() != null) {
                View decorView = getDialog().getWindow().getDecorView();
                decorView.setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
            }
        } catch (Throwable ignored) {}
    }
}
