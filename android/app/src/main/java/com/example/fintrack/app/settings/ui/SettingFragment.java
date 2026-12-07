package com.example.fintrack.app.settings.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.fintrack.R;
import com.example.fintrack.app.FintrackApplication;
import com.example.fintrack.app.category.ui.CategoryListActivity;
import com.example.fintrack.app.core.network.Resource;
import com.example.fintrack.app.core.session.SessionSnapshot;
import com.example.fintrack.app.core.session.SessionStore;
import com.example.fintrack.app.core.ui.PickerSheet;
import com.example.fintrack.app.core.ui.ThemePreference;
import com.example.fintrack.app.finance.ui.FinanceUi;
import com.example.fintrack.app.main.ui.MainActivity;
import com.example.fintrack.app.user.viewmodel.UserViewModel;
import com.example.fintrack.app.wallet.ui.WalletListActivity;
import com.example.fintrack.databinding.ActivitySettingBinding;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.Arrays;
import java.util.List;

public class SettingFragment extends Fragment {
    private ActivitySettingBinding binding;
    private SessionStore sessionStore;
    private UserViewModel userViewModel;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = ActivitySettingBinding.inflate(inflater, container, false);
        if (getActivity() instanceof MainActivity) {
            MainActivity.stripEmbeddedBottomNav(binding.getRoot());
        }
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        sessionStore = FintrackApplication.container(requireContext()).sessionStore();
        userViewModel = new ViewModelProvider(this, FintrackApplication.container(requireContext()).viewModelFactory())
                .get(UserViewModel.class);

        loadUserData();
        setupObservers();
        setupListeners();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!isHidden()) refreshOnVisible();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isResumed()) refreshOnVisible();
    }

    private void refreshOnVisible() {
        if (binding == null) return;
        loadUserData();
        updateThemeLabel();
        if (userViewModel != null) {
            userViewModel.fetchSettings();
        }
    }

    private void loadUserData() {
        if (binding == null) return;
        SessionSnapshot session = sessionStore.current();
        String name = session.name;
        String email = session.email;

        if (name != null && !name.isEmpty()) {
            binding.tvProfileName.setText(name);
            binding.tvAvatarInitials.setText(getInitials(name));
        } else {
            binding.tvProfileName.setText(R.string.greeting_default);
            binding.tvAvatarInitials.setText("Đ");
        }
        if (email != null && !email.isEmpty()) {
            binding.tvProfileEmail.setText(email);
            binding.tvProfileEmail.setVisibility(View.VISIBLE);
        } else {
            binding.tvProfileEmail.setText("");
            binding.tvProfileEmail.setVisibility(View.GONE);
        }
    }

    private String getInitials(String fullName) {
        if (fullName == null || fullName.trim().isEmpty()) return "MA";
        String[] parts = fullName.trim().split("\\s+");
        if (parts.length == 1) return parts[0].substring(0, Math.min(2, parts[0].length())).toUpperCase();
        return (parts[0].substring(0, 1) + parts[parts.length - 1].substring(0, 1)).toUpperCase();
    }

    private void setupObservers() {
        userViewModel.getSettingsResult().observe(getViewLifecycleOwner(), resource -> {
            if (binding == null) return;
            if (resource != null && resource.getStatus() == Resource.Status.SUCCESS
                    && resource.getData() != null && resource.getData().getProfile() != null) {
                String name = resource.getData().getProfile().getDisplayName();
                String email = resource.getData().getProfile().getEmail();
                if (name != null) {
                    binding.tvProfileName.setText(name);
                    binding.tvAvatarInitials.setText(getInitials(name));
                }
                if (email != null && !email.isEmpty()) {
                    binding.tvProfileEmail.setText(email);
                    binding.tvProfileEmail.setVisibility(View.VISIBLE);
                }
            }
        });
    }

    private void setupListeners() {
        View.OnClickListener openProfileListener = v ->
                startActivity(new Intent(requireContext(), SettingUserActivity.class));
        binding.layoutProfile.setOnClickListener(openProfileListener);
        binding.btnEditProfile.setOnClickListener(openProfileListener);

        binding.rowNotification.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), SettingNotificationActivity.class)));
        binding.rowTheme.setOnClickListener(v -> showThemePicker());
        binding.rowWallets.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), WalletListActivity.class)));
        binding.rowCategories.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), CategoryListActivity.class)));
        binding.rowSecurity.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), SettingSecurityActivity.class)));

        if (binding.rowAboutApp != null) {
            binding.rowAboutApp.setOnClickListener(v -> new MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.about_dialog_title)
                    .setMessage(R.string.about_dialog_message)
                    .setPositiveButton(R.string.about_dialog_close, (dialog, which) -> dialog.dismiss())
                    .show());
        }

        if (!(getActivity() instanceof MainActivity)) {
            FinanceUi.navigation(requireActivity(), R.id.navSetting);
        }
    }

    private void updateThemeLabel() {
        if (binding != null && binding.tvThemeValue != null) {
            binding.tvThemeValue.setText(ThemePreference.labelRes(ThemePreference.getMode(requireContext())));
        }
    }

    private void showThemePicker() {
        String current = ThemePreference.getMode(requireContext());
        List<PickerSheet.Option> options = Arrays.asList(
                new PickerSheet.Option(ThemePreference.MODE_SYSTEM, getString(R.string.theme_mode_system), R.drawable.ic_sparkles),
                new PickerSheet.Option(ThemePreference.MODE_LIGHT, getString(R.string.theme_mode_light), R.drawable.ic_sparkles),
                new PickerSheet.Option(ThemePreference.MODE_DARK, getString(R.string.theme_mode_dark), R.drawable.ic_sparkles)
        );
        PickerSheet.show((androidx.appcompat.app.AppCompatActivity) requireActivity(), R.string.theme_picker_title, options, current, 0, null, selected -> {
            if (!selected.equals(current)) {
                ThemePreference.setMode(requireContext(), selected);
                updateThemeLabel();
            }
        });
    }

    @Override
    public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }
}
