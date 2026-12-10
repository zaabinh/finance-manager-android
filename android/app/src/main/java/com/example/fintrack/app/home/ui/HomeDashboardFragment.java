package com.example.fintrack.app.home.ui;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.fintrack.BuildConfig;
import com.example.fintrack.R;
import com.example.fintrack.app.FintrackApplication;
import com.example.fintrack.app.analytics.ui.FinancialReportActivity;
import com.example.fintrack.app.budget.ui.BudgetListActivity;
import com.example.fintrack.app.budget.ui.MonthlyBudgetFormActivity;
import com.example.fintrack.app.category.model.CategoryIcons;
import com.example.fintrack.app.category.ui.CategoryListActivity;
import com.example.fintrack.app.chatbot.ui.ChatbotActivity;
import com.example.fintrack.app.core.network.ErrorMapper;
import com.example.fintrack.app.core.network.Resource;
import com.example.fintrack.app.core.session.SessionSnapshot;
import com.example.fintrack.app.core.session.SessionStore;
import com.example.fintrack.app.core.ui.SessionExpiry;
import com.example.fintrack.app.finance.data.FinanceRepository;
import com.example.fintrack.app.finance.domain.FinanceBook;
import com.example.fintrack.app.finance.domain.TransactionType;
import com.example.fintrack.app.finance.domain.Wallet;
import com.example.fintrack.app.finance.ui.FinanceErrors;
import com.example.fintrack.app.finance.ui.FinanceUi;
import com.example.fintrack.app.finance.ui.FinanceViewModel;
import com.example.fintrack.app.home.domain.HomeSummary;
import com.example.fintrack.app.home.viewmodel.DashboardViewModel;
import com.example.fintrack.app.main.ui.MainActivity;
import com.example.fintrack.app.notification.model.NotificationItem;
import com.example.fintrack.app.notification.provider.NotificationProvider;
import com.example.fintrack.app.notification.system.DailyReminderScheduler;
import com.example.fintrack.app.notification.system.NotificationTraySync;
import com.example.fintrack.app.notification.system.SystemNotificationHelper;
import com.example.fintrack.app.notification.ui.NotificationActivity;
import com.example.fintrack.app.notification.viewmodel.NotificationViewModel;
import com.example.fintrack.app.ocr.ui.OcrCameraActivity;
import com.example.fintrack.app.transaction.ui.TransactionDetailActivity;
import com.example.fintrack.app.transaction.ui.TransactionFormActivity;
import com.example.fintrack.app.transaction.ui.TransactionListActivity;
import com.example.fintrack.app.user.remote.NotificationSettingsResponse;
import com.example.fintrack.app.user.viewmodel.UserViewModel;
import com.example.fintrack.app.wallet.ui.WalletAddActivity;
import com.example.fintrack.app.wallet.ui.WalletDetailActivity;
import com.example.fintrack.app.wallet.ui.WalletListActivity;
import com.example.fintrack.app.wallet.ui.WalletTypes;
import com.example.fintrack.databinding.ActivityHomeDashboardBinding;
import com.example.fintrack.databinding.ItemHomeWalletBinding;
import com.example.fintrack.databinding.ItemTransactionBinding;
import com.google.android.material.snackbar.Snackbar;

public class HomeDashboardFragment extends Fragment {
    private static final String STATE_BALANCE_HIDDEN = "balanceHidden";
    private static final String PREFS_UI = "fintrack_ui_prefs";
    private static final String KEY_BALANCE_HIDDEN = "balance_hidden";

    private ActivityHomeDashboardBinding binding;
    private SessionStore sessionStore;
    private UserViewModel userViewModel;
    private FinanceViewModel financeModel;
    private DashboardViewModel dashboardModel;
    private NotificationViewModel notificationModel;
    private SessionSnapshot origin;

    private boolean isBalanceHidden = false;
    private String userTimeZone;
    private HomeSummary summary;
    private FinanceBook walletBook;

    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (!isAdded()) return;
                if (Boolean.TRUE.equals(granted)) {
                    SystemNotificationHelper.onPermissionGranted(requireContext());
                    if (notificationModel != null) {
                        notificationModel.fetchUnreadCount();
                    }
                }
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = ActivityHomeDashboardBinding.inflate(inflater, container, false);
        if (getActivity() instanceof MainActivity) {
            MainActivity.stripEmbeddedBottomNav(binding.getRoot());
        }
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (savedInstanceState != null) {
            isBalanceHidden = savedInstanceState.getBoolean(STATE_BALANCE_HIDDEN);
        } else {
            isBalanceHidden = requireContext().getSharedPreferences(PREFS_UI, Context.MODE_PRIVATE)
                    .getBoolean(KEY_BALANCE_HIDDEN, false);
        }

        sessionStore = FintrackApplication.container(requireContext()).sessionStore();
        origin = sessionStore.current();

        userViewModel = new ViewModelProvider(this, FintrackApplication.container(requireContext()).viewModelFactory())
                .get(UserViewModel.class);
        financeModel = new ViewModelProvider(this, FintrackApplication.container(requireContext()).viewModelFactory()
                .forFinance(BuildConfig.USE_MOCK ? FinanceRepository.Scope.ALL : FinanceRepository.Scope.WALLETS, null))
                .get(FinanceViewModel.class);
        dashboardModel = new ViewModelProvider(this, FintrackApplication.container(requireContext()).viewModelFactory())
                .get(DashboardViewModel.class);

        if (!BuildConfig.USE_MOCK) {
            notificationModel = new ViewModelProvider(this, FintrackApplication.container(requireContext()).viewModelFactory())
                    .get(NotificationViewModel.class);
            notificationModel.unreadCount().observe(getViewLifecycleOwner(), res -> {
                if (binding != null && res != null && res.getStatus() == Resource.Status.SUCCESS && res.getData() != null) {
                    boolean hasUnread = res.getData().unreadCount > 0;
                    binding.viewNotificationDot.setVisibility(hasUnread ? View.VISIBLE : View.GONE);
                    if (hasUnread) notificationModel.refresh();
                }
            });
            notificationModel.inbox().observe(getViewLifecycleOwner(), state -> {
                if (state != null && !state.loading && state.items != null && !state.items.isEmpty()) {
                    String tz = userTimeZone != null ? userTimeZone
                            : DailyReminderScheduler.timeZoneFor(requireContext(), origin.userId);
                    NotificationTraySync.syncUnread(requireContext(), origin.userId, state.items, tz);
                }
            });
            FintrackApplication.container(requireContext()).pushNotifications().changes()
                    .observe(getViewLifecycleOwner(), pushedSession -> {
                        if (pushedSession != null && pushedSession.generation == origin.generation
                                && sessionStore.isCurrent(origin)) {
                            notificationModel.fetchUnreadCount();
                        }
                    });
        }

        setupObservers();
        setupListeners();
        updateBalanceDisplay();
        if (origin.loggedIn) {
            DailyReminderScheduler.rescheduleIfEnabled(requireContext());
            userViewModel.fetchNotificationSettings();
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_BALANCE_HIDDEN, isBalanceHidden);
    }

    private void setupObservers() {
        String name = origin.name;
        if (name != null && !name.isEmpty()) {
            binding.tvUserName.setText(getString(R.string.greeting_format, name));
        }

        userViewModel.getProfileResult().observe(getViewLifecycleOwner(), resource -> {
            if (binding == null) return;
            if (resource != null && resource.getStatus() == Resource.Status.SUCCESS && resource.getData() != null) {
                String fetchedName = resource.getData().getDisplayName();
                if (fetchedName != null && !fetchedName.isEmpty()) {
                    binding.tvUserName.setText(getString(R.string.greeting_format, fetchedName));
                }
                String tz = resource.getData().getTimeZone();
                if (tz != null && !tz.trim().isEmpty()) {
                    userTimeZone = tz.trim();
                    DailyReminderScheduler.updateTimeZone(requireContext(), origin.userId, userTimeZone);
                }
            }
        });

        userViewModel.getNotificationSettingsResult().observe(getViewLifecycleOwner(), resource -> {
            if (resource != null && resource.getStatus() == Resource.Status.SUCCESS && resource.getData() != null) {
                NotificationSettingsResponse s = resource.getData();
                DailyReminderScheduler.applySettings(
                        requireContext(),
                        origin.userId,
                        s.isNotificationsEnabled() && s.isDailyReminderEnabled(),
                        s.getDailyReminderTime(),
                        userTimeZone);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                        && s.isNotificationsEnabled()
                        && origin != null
                        && origin.loggedIn
                        && SystemNotificationHelper.shouldPromptOnDevice(requireContext(), origin.userId)) {
                    SystemNotificationHelper.markPromptedOnDevice(requireContext(), origin.userId);
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
                }
            }
        });

        dashboardModel.summary().observe(getViewLifecycleOwner(), resource -> {
            if (binding == null) return;
            if (resource.getStatus() == Resource.Status.ERROR && SessionExpiry.redirectIfEnded(requireActivity(), origin)) return;
            if (resource.getStatus() == Resource.Status.ERROR) showLoadError(ErrorMapper.text(requireContext(), resource.getError()));
            if (resource.getStatus() != Resource.Status.SUCCESS) return;
            showSummary(HomeSummary.fromDashboard(resource.getData()));
        });

        financeModel.state().observe(getViewLifecycleOwner(), resource -> {
            if (binding == null) return;
            if (resource.getStatus() == Resource.Status.ERROR && SessionExpiry.redirectIfEnded(requireActivity(), origin)) return;
            if (resource.getStatus() == Resource.Status.ERROR) {
                if (BuildConfig.USE_MOCK) {
                    showLoadError(getString(FinanceUi.error(FinanceErrors.problem(resource.getError()))));
                } else {
                    binding.layoutWalletsError.setVisibility(View.VISIBLE);
                }
            }
            if (resource.getData() == null) return;
            FinanceBook book = resource.getData();
            walletBook = book;
            binding.layoutWalletsError.setVisibility(View.GONE);
            renderWalletsStrip();
            if (BuildConfig.USE_MOCK) {
                showSummary(HomeSummary.fromBook(book, System.currentTimeMillis()));
            }
        });
    }

    private void showLoadError(String message) {
        if (binding == null) return;
        binding.tvDashboardErrorMessage.setText(message);
        binding.feedbackDashboardError.setVisibility(View.VISIBLE);
        Snackbar.make(binding.getRoot(), message, Snackbar.LENGTH_LONG)
                .setAction(R.string.action_retry, view -> refreshSummary()).show();
    }

    private void refreshSummary() {
        if (binding == null) return;
        binding.feedbackDashboardError.setVisibility(View.GONE);
        binding.layoutWalletsError.setVisibility(View.GONE);
        financeModel.refresh();
        if (!BuildConfig.USE_MOCK) {
            dashboardModel.refresh();
        }
    }

    private void showSummary(HomeSummary next) {
        if (binding == null) return;
        binding.feedbackDashboardError.setVisibility(View.GONE);
        summary = next;
        updateBalanceDisplay();
        renderRecentTransactions();
        binding.homeBudgetLink.setEnabled(true);
        binding.homeBudgetLink.setAlpha(1.0f);
        binding.homeBudgetLink.setText(summary.hasBudget() ? R.string.see_details : R.string.home_create_budget);
        binding.tvBudgetStatusBadge.setVisibility(View.VISIBLE);
        if (summary.hasBudget()) {
            boolean exceeded = summary.budgetExceeded;
            int clampedProgress = Math.max(0, Math.min(100, summary.budgetPercent));
            binding.pbBudgetProgress.setProgress(clampedProgress);
            int progressColor = ContextCompat.getColor(requireContext(), exceeded ? R.color.status_error
                    : summary.budgetWarningCount > 0 ? R.color.status_warning : R.color.color_primary);
            binding.pbBudgetProgress.setProgressTintList(ColorStateList.valueOf(progressColor));
            binding.tvBudgetUsage.setText(getString(R.string.budget_usage_format,
                    FinanceUi.money(summary.budgetSpent), FinanceUi.money(summary.budgetLimit)));
            binding.tvBudgetStatusBadge.setText(exceeded ? R.string.budget_status_exceeded : R.string.budget_status_within);
            binding.tvBudgetStatusBadge.setBackgroundResource(exceeded ? R.drawable.bg_badge_over_budget : R.drawable.bg_badge_in_budget);
            binding.tvBudgetStatusBadge.setTextColor(ContextCompat.getColor(requireContext(),
                    exceeded ? R.color.status_error : R.color.status_success));
            long remaining = summary.budgetRemaining();
            binding.tvBudgetRemaining.setText(remaining <= 0
                    ? getString(R.string.budget_exceeded_detail, FinanceUi.money(-remaining), summary.budgetPercent)
                    : getString(R.string.budget_remaining_detail, FinanceUi.money(remaining), summary.budgetPercent));
            if (summary.budgetExceededCount > 0) {
                binding.tvBudgetSubAlert.setText(getString(R.string.home_budget_exceeded_count, summary.budgetExceededCount));
                binding.tvBudgetSubAlert.setTextColor(ContextCompat.getColor(requireContext(), R.color.status_error));
                binding.tvBudgetSubAlert.setVisibility(View.VISIBLE);
            } else if (summary.budgetWarningCount > 0) {
                binding.tvBudgetSubAlert.setText(getString(R.string.home_budget_warning_count, summary.budgetWarningCount));
                binding.tvBudgetSubAlert.setTextColor(ContextCompat.getColor(requireContext(), R.color.status_warning));
                binding.tvBudgetSubAlert.setVisibility(View.VISIBLE);
            } else {
                binding.tvBudgetSubAlert.setVisibility(View.GONE);
            }
        } else {
            binding.tvBudgetStatusBadge.setText(R.string.budget_status_unset);
            binding.tvBudgetStatusBadge.setBackgroundResource(R.drawable.bg_badge_neutral);
            binding.tvBudgetStatusBadge.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary));
            binding.tvBudgetUsage.setText(getString(R.string.budget_spent_only, FinanceUi.money(summary.budgetSpent)));
            binding.tvBudgetRemaining.setText(R.string.budget_unset_note);
            binding.pbBudgetProgress.setProgress(0);
            binding.tvBudgetSubAlert.setVisibility(View.GONE);
        }
    }

    private void updateBalanceDisplay() {
        if (binding == null) return;
        if (isBalanceHidden) {
            String hiddenDesc = getString(R.string.home_balance_hidden_desc);
            binding.tvTotalBalance.setText(R.string.hidden_balance);
            binding.tvAvailableBalance.setText(R.string.hidden_amount);
            binding.tvSavingsBalance.setText(R.string.hidden_amount);
            binding.tvTotalBalance.setContentDescription(hiddenDesc);
            binding.tvAvailableBalance.setContentDescription(hiddenDesc);
            binding.tvSavingsBalance.setContentDescription(hiddenDesc);
            binding.btnToggleBalanceVisibility.setImageResource(R.drawable.ic_eye_close);
            binding.btnToggleBalanceVisibility.setContentDescription(getString(R.string.home_show_balance_desc));
            if (summary != null && summary.hasMonthlyFlow) {
                binding.tvMonthlyFlow.setText(getString(R.string.home_monthly_flow_hidden, getString(R.string.hidden_amount)));
                binding.tvMonthlyFlow.setContentDescription(hiddenDesc);
                binding.tvMonthlyFlow.setVisibility(View.VISIBLE);
            } else {
                binding.tvMonthlyFlow.setVisibility(View.GONE);
            }
        } else {
            boolean loaded = summary != null;
            String none = getString(R.string.home_amount_placeholder);
            binding.tvTotalBalance.setText(loaded ? FinanceUi.money(summary.totalAssets) : none);
            binding.tvAvailableBalance.setText(loaded ? FinanceUi.money(summary.available) : none);
            binding.tvSavingsBalance.setText(loaded ? FinanceUi.money(summary.savings) : none);
            binding.tvTotalBalance.setContentDescription(null);
            binding.tvAvailableBalance.setContentDescription(null);
            binding.tvSavingsBalance.setContentDescription(null);
            binding.btnToggleBalanceVisibility.setImageResource(R.drawable.ic_eye);
            binding.btnToggleBalanceVisibility.setContentDescription(getString(R.string.home_hide_balance_desc));
            if (loaded && summary.hasMonthlyFlow) {
                binding.tvMonthlyFlow.setText(getString(R.string.home_monthly_flow_format,
                        FinanceUi.money(summary.monthlyIncome), FinanceUi.money(summary.monthlyExpense)));
                binding.tvMonthlyFlow.setContentDescription(null);
                binding.tvMonthlyFlow.setVisibility(View.VISIBLE);
            } else {
                binding.tvMonthlyFlow.setVisibility(View.GONE);
            }
        }
        renderWalletsStrip();
        renderRecentTransactions();
    }

    private void renderWalletsStrip() {
        if (binding == null) return;
        binding.llHomeWallets.removeAllViews();
        if (walletBook == null) return;
        java.util.List<Wallet> activeWallets = new java.util.ArrayList<>();
        for (Wallet w : walletBook.wallets()) {
            if (w.archivedAt == null) activeWallets.add(w);
        }
        binding.tvHomeWalletsEmpty.setVisibility(activeWallets.isEmpty() ? View.VISIBLE : View.GONE);
        String hiddenDesc = getString(R.string.home_balance_hidden_desc);
        for (Wallet w : activeWallets) {
            ItemHomeWalletBinding card = ItemHomeWalletBinding.inflate(getLayoutInflater(), binding.llHomeWallets, false);
            card.ivHomeWalletIcon.setImageResource(WalletTypes.icon(w.walletType));
            card.tvHomeWalletType.setText(WalletTypes.label(w.walletType));
            card.tvHomeWalletName.setText(w.name);
            if (isBalanceHidden) {
                card.tvHomeWalletBalance.setText(R.string.hidden_amount);
                card.tvHomeWalletBalance.setContentDescription(hiddenDesc);
            } else {
                card.tvHomeWalletBalance.setText(FinanceUi.money(walletBook.balance(w.id)));
                card.tvHomeWalletBalance.setContentDescription(null);
            }
            card.getRoot().setOnClickListener(v -> startActivity(
                    new Intent(requireContext(), WalletDetailActivity.class)
                            .putExtra(WalletDetailActivity.EXTRA_WALLET_ID, w.id)));
            binding.llHomeWallets.addView(card.getRoot());
        }
        ItemHomeWalletBinding addCard = ItemHomeWalletBinding.inflate(getLayoutInflater(), binding.llHomeWallets, false);
        addCard.ivHomeWalletIcon.setImageResource(R.drawable.ic_plus);
        addCard.tvHomeWalletType.setText(R.string.quick_action_add_wallet);
        addCard.tvHomeWalletName.setText(R.string.wallet_add_title);
        addCard.tvHomeWalletBalance.setText(R.string.wallet_add_action);
        addCard.getRoot().setOnClickListener(v -> startActivity(new Intent(requireContext(), WalletAddActivity.class)));
        binding.llHomeWallets.addView(addCard.getRoot());
    }

    private void renderRecentTransactions() {
        if (binding == null) return;
        binding.llHomeRecentTransactions.removeAllViews();
        if (summary == null) {
            binding.layoutHomeRecentEmpty.setVisibility(View.GONE);
            return;
        }
        if (summary.recentTransactions.isEmpty()) {
            binding.layoutHomeRecentEmpty.setVisibility(View.VISIBLE);
            return;
        }
        binding.layoutHomeRecentEmpty.setVisibility(View.GONE);
        String hiddenDesc = getString(R.string.home_balance_hidden_desc);
        for (HomeSummary.RecentItem item : summary.recentTransactions) {
            ItemTransactionBinding row = ItemTransactionBinding.inflate(getLayoutInflater(), binding.llHomeRecentTransactions, false);
            boolean income = item.type == TransactionType.INCOME;
            boolean transfer = item.type == TransactionType.TRANSFER;
            row.tvTransactionTitle.setText(!item.categoryName.isEmpty() ? item.categoryName
                    : getString(FinanceUi.typeName(item.type)));
            String meta = item.walletName.isEmpty()
                    ? FinanceUi.date(item.occurredAt, summary.timeZone)
                    : item.walletName + " · " + FinanceUi.date(item.occurredAt, summary.timeZone);
            row.tvTransactionMeta.setText(meta);
            int amountColor = ContextCompat.getColor(requireContext(), income ? R.color.amount_income
                    : transfer ? R.color.amount_transfer : R.color.amount_expense);
            row.tvTransactionSign.setTextColor(amountColor);
            row.tvTransactionAmount.setTextColor(amountColor);
            if (isBalanceHidden) {
                row.tvTransactionSign.setText("");
                row.tvTransactionAmount.setText(R.string.hidden_amount);
                row.tvTransactionAmount.setContentDescription(hiddenDesc);
            } else {
                row.tvTransactionSign.setText(income ? "+" : transfer ? "" : "−");
                row.tvTransactionAmount.setText(FinanceUi.money(item.amountMinor));
                row.tvTransactionAmount.setContentDescription(null);
            }
            if (transfer) {
                row.ivTransactionIcon.setImageResource(R.drawable.ic_arrow_left_right);
                row.ivTransactionIcon.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(requireContext(), R.color.text_secondary)));
            } else {
                row.ivTransactionIcon.setImageResource(CategoryIcons.resource(item.iconKey));
                row.ivTransactionIcon.setImageTintList(ColorStateList.valueOf(
                        Color.parseColor(CategoryIcons.color(item.colorHex, item.type))));
            }
            row.getRoot().setOnClickListener(v -> startActivity(
                    new Intent(requireContext(), TransactionDetailActivity.class)
                            .putExtra(TransactionFormActivity.EXTRA_ID, item.id)));
            binding.llHomeRecentTransactions.addView(row.getRoot());
        }
    }

    private void setupListeners() {
        binding.btnDashboardRetry.setOnClickListener(v -> refreshSummary());
        binding.btnRetryWallets.setOnClickListener(v -> {
            binding.layoutWalletsError.setVisibility(View.GONE);
            financeModel.refresh();
        });
        binding.btnToggleBalanceVisibility.setOnClickListener(v -> {
            isBalanceHidden = !isBalanceHidden;
            requireContext().getSharedPreferences(PREFS_UI, Context.MODE_PRIVATE)
                    .edit().putBoolean(KEY_BALANCE_HIDDEN, isBalanceHidden).apply();
            updateBalanceDisplay();
        });
        binding.flNotification.setOnClickListener(v -> startActivity(new Intent(requireContext(), NotificationActivity.class)));
        binding.flChatbot.setOnClickListener(v -> startActivity(new Intent(requireContext(), ChatbotActivity.class)));
        binding.btnActionRecord.setOnClickListener(v -> startActivity(new Intent(requireContext(), TransactionFormActivity.class)));
        binding.btnActionTransfer.setOnClickListener(v -> startActivity(new Intent(requireContext(), TransactionFormActivity.class)
                .putExtra(TransactionFormActivity.EXTRA_PREFILL_TYPE, TransactionType.TRANSFER.name())));
        binding.btnActionScan.setOnClickListener(v -> startActivity(new Intent(requireContext(), OcrCameraActivity.class)));
        binding.btnActionReport.setOnClickListener(v -> startActivity(new Intent(requireContext(), FinancialReportActivity.class)));
        binding.btnQuickManageWallets.setOnClickListener(v -> startActivity(new Intent(requireContext(), WalletListActivity.class)));
        binding.btnQuickManageCategories.setOnClickListener(v -> startActivity(new Intent(requireContext(), CategoryListActivity.class)));
        binding.btnManageWallets.setOnClickListener(v -> startActivity(new Intent(requireContext(), WalletListActivity.class)));
        binding.btnSeeAllTransactions.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).selectTab(MainActivity.TAB_TRANSACTIONS);
            } else {
                startActivity(new Intent(requireContext(), TransactionListActivity.class));
            }
        });
        binding.btnRecordFirstTransaction.setOnClickListener(v -> startActivity(new Intent(requireContext(), TransactionFormActivity.class)));
        binding.homeBudgetLink.setEnabled(summary != null);
        binding.homeBudgetLink.setAlpha(summary != null ? 1.0f : 0.6f);
        binding.homeBudgetLink.setOnClickListener(v -> {
            if (summary == null) return;
            if (summary.hasBudget()) {
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).selectTab(MainActivity.TAB_BUDGET);
                } else {
                    startActivity(new Intent(requireContext(), BudgetListActivity.class));
                }
            } else {
                startActivity(new Intent(requireContext(), MonthlyBudgetFormActivity.class));
            }
        });

        if (!(getActivity() instanceof MainActivity)) {
            FinanceUi.navigation(requireActivity(), R.id.navHome);
        }
    }

    private void updateNotificationDot() {
        if (binding == null) return;
        if (BuildConfig.USE_MOCK) {
            NotificationProvider provider = FintrackApplication.container(requireContext()).notificationProvider();
            boolean unread = false;
            if (provider != null) {
                java.util.List<NotificationItem> items = provider.notifications();
                for (NotificationItem item : items) unread |= !item.isRead();
                NotificationTraySync.syncDemoUnread(requireContext(), origin.userId, items);
            }
            binding.viewNotificationDot.setVisibility(unread ? View.VISIBLE : View.GONE);
        } else if (notificationModel != null) {
            notificationModel.fetchUnreadCount();
        }
    }

    private void refreshOnVisible() {
        if (sessionStore != null && SessionExpiry.redirectIfEnded(requireActivity(), origin)) return;
        updateNotificationDot();
        if (userViewModel != null) {
            userViewModel.fetchProfile();
        }
        refreshSummary();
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

    @Override
    public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }
}
