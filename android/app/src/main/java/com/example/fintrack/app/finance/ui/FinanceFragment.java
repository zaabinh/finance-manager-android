package com.example.fintrack.app.finance.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.fintrack.R;
import com.example.fintrack.app.FintrackApplication;
import com.example.fintrack.app.core.network.Resource;
import com.example.fintrack.app.core.session.SessionSnapshot;
import com.example.fintrack.app.core.ui.SessionExpiry;
import com.example.fintrack.app.finance.data.FinanceRepository;
import com.example.fintrack.app.finance.domain.FinanceBook;
import com.example.fintrack.app.finance.domain.FinanceProblem;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

/**
 * Base Fragment mirroring {@link FinanceActivity} for main-tab screens hosted inside {@code MainActivity}
 * or a standalone wrapper Activity.
 */
public abstract class FinanceFragment extends Fragment {
    protected FinanceViewModel model;
    protected FinanceBook book;
    private SessionSnapshot origin;
    private androidx.appcompat.app.AlertDialog loadErrorDialog;

    protected abstract View contentView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container);
    protected abstract void bind(@Nullable Bundle saved);
    protected abstract void render();
    protected void loading(boolean loading) { }
    protected FinanceRepository.Scope readScope() { return FinanceRepository.Scope.REFERENCES; }
    protected String detailId() { return null; }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        return contentView(inflater, container);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        origin = FintrackApplication.container(requireContext()).sessionStore().current();
        if (!authenticated()) return;
        model = new ViewModelProvider(this, FintrackApplication.container(requireContext())
                .viewModelFactory().forFinance(readScope(), detailId())).get(FinanceViewModel.class);
        bind(savedInstanceState);

        model.state().observe(getViewLifecycleOwner(), resource -> {
            loading(model.snapshotLoading() || model.saveLoading());
            if (resource.getData() != null) { book = resource.getData(); render(); }
            if (resource.getStatus() == Resource.Status.ERROR) {
                FinanceProblem problem = FinanceErrors.problem(resource.getError());
                if (problem == FinanceProblem.UNAUTHORIZED) { authenticated(); return; }
                View root = getView();
                if (root == null) return;
                if (resource.getData() == null) {
                    if (loadErrorDialog == null || !loadErrorDialog.isShowing()) {
                        loadErrorDialog = new MaterialAlertDialogBuilder(requireContext())
                                .setMessage(FinanceUi.error(problem))
                                .setPositiveButton(R.string.action_retry, (dialog, which) -> model.refresh())
                                .setNegativeButton(R.string.action_back, (dialog, which) -> requireActivity().finish())
                                .show();
                    }
                } else {
                    Snackbar.make(root, FinanceUi.error(problem), Snackbar.LENGTH_LONG)
                            .setAction(R.string.action_retry, v -> model.refresh()).show();
                }
            }
        });

        model.saveLoadingState().observe(getViewLifecycleOwner(),
                value -> loading(model.snapshotLoading() || Boolean.TRUE.equals(value)));
        model.command().observe(getViewLifecycleOwner(), event -> {
            FinanceViewModel.Command command = event.getContentIfNotHandled();
            if (command == null) return;
            loading(model.snapshotLoading() || model.saveLoading());
            onCommand(command);
            View root = getView();
            if (command.error != null) {
                CharSequence text = failure(command);
                if (text != null && root != null) {
                    Snackbar.make(root, text, Snackbar.LENGTH_LONG).show();
                }
            } else if (command.complete) {
                Toast.makeText(requireContext(), R.string.finance_saved, Toast.LENGTH_SHORT).show();
            }
        });
    }

    protected void onCommand(FinanceViewModel.Command command) { }

    protected CharSequence failure(FinanceViewModel.Command command) {
        return getString(FinanceUi.error(command.error));
    }

    protected final boolean authenticated() {
        if (origin != null && origin.userId != null && !origin.userId.trim().isEmpty()
                && SessionExpiry.isCurrent(requireActivity(), origin)) {
            return true;
        }
        SessionExpiry.redirectToLogin(requireActivity());
        return false;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!isHidden() && authenticated() && model != null) {
            model.refresh();
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && isResumed() && authenticated() && model != null) {
            model.refresh();
        }
    }

    @Override
    public void onDestroyView() {
        if (loadErrorDialog != null && loadErrorDialog.isShowing()) loadErrorDialog.dismiss();
        super.onDestroyView();
    }
}
