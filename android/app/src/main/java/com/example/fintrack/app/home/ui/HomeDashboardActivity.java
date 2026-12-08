package com.example.fintrack.app.home.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.example.fintrack.BuildConfig;
import com.example.fintrack.R;
import com.example.fintrack.app.FintrackApplication;
import com.example.fintrack.app.analytics.ui.FinancialReportActivity;
import com.example.fintrack.app.budget.ui.BudgetListActivity;
import com.example.fintrack.app.budget.ui.MonthlyBudgetFormActivity;
import com.example.fintrack.app.category.model.CategoryIcons;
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
import com.example.fintrack.app.notification.model.NotificationItem;
import com.example.fintrack.app.notification.provider.NotificationProvider;
import com.example.fintrack.app.notification.system.DailyReminderScheduler;
import com.example.fintrack.app.notification.system.NotificationTraySync;
import com.example.fintrack.app.notification.ui.NotificationActivity;
import com.example.fintrack.app.notification.viewmodel.NotificationViewModel;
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

import android.content.res.ColorStateList;
import android.graphics.Color;

// Màn hình chính của ứng dụng (HomeDashboardActivity) - Hiển thị tổng quan số dư, ngân sách và các thao tác nhanh
public class HomeDashboardActivity extends AppCompatActivity {
    private static final String STATE_BALANCE_HIDDEN = "balanceHidden";
    private static final String PREFS_UI = "fintrack_ui_prefs";
    private static final String KEY_BALANCE_HIDDEN = "balance_hidden";

    private ActivityHomeDashboardBinding binding;

    private SessionStore sessionStore;
    private UserViewModel userViewModel;
    private FinanceViewModel financeModel;
    private DashboardViewModel dashboardModel;
    private NotificationViewModel notificationModel;
    private SessionSnapshot origin; // phiên đăng nhập lúc mở màn hình

    private boolean isBalanceHidden = false;
    private String userTimeZone;
    // Last summary and wallet book rendered; null until answered so no figure shows prematurely.
    private HomeSummary summary;
    private FinanceBook walletBook;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityHomeDashboardBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        FinanceUi.insets(findViewById(android.R.id.content));
        if (savedInstanceState != null) {
            isBalanceHidden = savedInstanceState.getBoolean(STATE_BALANCE_HIDDEN);
        } else {
            isBalanceHidden = getSharedPreferences(PREFS_UI, MODE_PRIVATE).getBoolean(KEY_BALANCE_HIDDEN, false);
        }

        sessionStore = FintrackApplication.container(this).sessionStore();
        origin = sessionStore.current();

        userViewModel = new ViewModelProvider(this, FintrackApplication.container(this).viewModelFactory()).get(UserViewModel.class);
        financeModel = new ViewModelProvider(this, FintrackApplication.container(this).viewModelFactory().forFinance(
                BuildConfig.USE_MOCK ? FinanceRepository.Scope.ALL : FinanceRepository.Scope.WALLETS, null)).get(FinanceViewModel.class);
        dashboardModel = new ViewModelProvider(this, FintrackApplication.container(this).viewModelFactory()).get(DashboardViewModel.class);
        if (!BuildConfig.USE_MOCK) {
            notificationModel = new ViewModelProvider(this, FintrackApplication.container(this).viewModelFactory())
                    .get(NotificationViewModel.class);
            notificationModel.unreadCount().observe(this, res -> {
                if (res != null && res.getStatus() == Resource.Status.SUCCESS && res.getData() != null) {
                    boolean hasUnread = res.getData().unreadCount > 0;
                    binding.viewNotificationDot.setVisibility(hasUnread ? View.VISIBLE : View.GONE);
                    if (hasUnread) notificationModel.refresh();
                }
            });
            notificationModel.inbox().observe(this, state -> {
                if (state != null && !state.loading && state.items != null && !state.items.isEmpty()) {
                    String tz = userTimeZone != null ? userTimeZone
                            : DailyReminderScheduler.timeZoneFor(this, origin.userId);
                    NotificationTraySync.syncUnread(this, origin.userId, state.items, tz);
                }
            });
            FintrackApplication.container(this).pushNotifications().changes().observe(this, pushedSession -> {
                if (pushedSession != null && pushedSession.generation == origin.generation && sessionStore.isCurrent(origin)) {
                    notificationModel.fetchUnreadCount();
                }
            });
        }

        setupObservers();
        setupListeners();
        updateBalanceDisplay();
        if (origin.loggedIn) {
            DailyReminderScheduler.rescheduleIfEnabled(this);
            userViewModel.fetchNotificationSettings();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_BALANCE_HIDDEN, isBalanceHidden);
    }

    // Lắng nghe dữ liệu thay đổi từ ViewModel (LiveData)
    private void setupObservers() {
        // Hiển thị tên người dùng từ Local Session trước (nếu có)
        String name = origin.name;
        if (name != null && !name.isEmpty()) {
            binding.tvUserName.setText(getString(R.string.greeting_format, name));
        }

        userViewModel.getProfileResult().observe(this, resource -> {
            if (resource != null && resource.getStatus() == Resource.Status.SUCCESS && resource.getData() != null) {
                String fetchedName = resource.getData().getDisplayName();
                if (fetchedName != null && !fetchedName.isEmpty()) {
                    binding.tvUserName.setText(getString(R.string.greeting_format, fetchedName));
                }
                String tz = resource.getData().getTimeZone();
                if (tz != null && !tz.trim().isEmpty()) {
                    userTimeZone = tz.trim();
                    DailyReminderScheduler.updateTimeZone(this, origin.userId, userTimeZone);
                }
            }
        });

        userViewModel.getNotificationSettingsResult().observe(this, resource -> {
            if (resource != null && resource.getStatus() == Resource.Status.SUCCESS && resource.getData() != null) {
                NotificationSettingsResponse s = resource.getData();
                DailyReminderScheduler.applySettings(
                        this,
                        origin.userId,
                        s.isNotificationsEnabled() && s.isDailyReminderEnabled(),
                        s.getDailyReminderTime(),
                        userTimeZone);
            }
        });

        // Real backend: one GET /api/v1/dashboard request for the whole Home summary; its aggregates are shown as sent.
        dashboardModel.summary().observe(this, resource -> {
            // The session that asked has ended (e.g. the server rejected the refresh token): leave for Login.
            if (resource.getStatus() == Resource.Status.ERROR && SessionExpiry.redirectIfEnded(this, origin)) return;
            if (resource.getStatus() == Resource.Status.ERROR) showLoadError(ErrorMapper.text(this, resource.getError()));
            if (resource.getStatus() != Resource.Status.SUCCESS) return;
            showSummary(HomeSummary.fromDashboard(resource.getData()));
        });

        // Mock flavor derives summary + wallets from the local ledger; real flavors get wallet balances via Scope.WALLETS.
        financeModel.state().observe(this, resource -> {
            if (resource.getStatus() == Resource.Status.ERROR && SessionExpiry.redirectIfEnded(this, origin)) return;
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
        binding.tvDashboardErrorMessage.setText(message);
        binding.feedbackDashboardError.setVisibility(View.VISIBLE);
        com.google.android.material.snackbar.Snackbar.make(binding.getRoot(), message,
                        com.google.android.material.snackbar.Snackbar.LENGTH_LONG)
                .setAction(R.string.action_retry, view -> refreshSummary()).show();
    }

    private void refreshSummary() {
        binding.feedbackDashboardError.setVisibility(View.GONE);
        binding.layoutWalletsError.setVisibility(View.GONE);
        financeModel.refresh();
        if (!BuildConfig.USE_MOCK) {
            dashboardModel.refresh();
        }
    }

    private void showSummary(HomeSummary next) {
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
            int progressColor = getColor(exceeded ? R.color.status_error
                    : summary.budgetWarningCount > 0 ? R.color.status_warning : R.color.color_primary);
            binding.pbBudgetProgress.setProgressTintList(ColorStateList.valueOf(progressColor));
            binding.tvBudgetUsage.setText(getString(R.string.budget_usage_format,
                    FinanceUi.money(summary.budgetSpent), FinanceUi.money(summary.budgetLimit)));
            // Badge: any category over its limit counts (dashboard worstStatus), not only the total.
            binding.tvBudgetStatusBadge.setText(exceeded ? R.string.budget_status_exceeded : R.string.budget_status_within);
            binding.tvBudgetStatusBadge.setBackgroundResource(exceeded ? R.drawable.bg_badge_over_budget : R.drawable.bg_badge_in_budget);
            binding.tvBudgetStatusBadge.setTextColor(getColor(exceeded ? R.color.status_error : R.color.status_success));
            long remaining = summary.budgetRemaining();
            binding.tvBudgetRemaining.setText(remaining <= 0
                    ? getString(R.string.budget_exceeded_detail, FinanceUi.money(-remaining), summary.budgetPercent)
                    : getString(R.string.budget_remaining_detail, FinanceUi.money(remaining), summary.budgetPercent));
            if (summary.budgetExceededCount > 0) {
                binding.tvBudgetSubAlert.setText(getString(R.string.home_budget_exceeded_count, summary.budgetExceededCount));
                binding.tvBudgetSubAlert.setTextColor(getColor(R.color.status_error));
                binding.tvBudgetSubAlert.setVisibility(View.VISIBLE);
            } else if (summary.budgetWarningCount > 0) {
                binding.tvBudgetSubAlert.setText(getString(R.string.home_budget_warning_count, summary.budgetWarningCount));
                binding.tvBudgetSubAlert.setTextColor(getColor(R.color.status_warning));
                binding.tvBudgetSubAlert.setVisibility(View.VISIBLE);
            } else {
                binding.tvBudgetSubAlert.setVisibility(View.GONE);
            }
        } else {
            // Chưa có ngân sách tháng này: báo cho người dùng và mời tạo (link bên dưới mở form tạo ngân sách)
            binding.tvBudgetStatusBadge.setText(R.string.budget_status_unset);
            binding.tvBudgetStatusBadge.setBackgroundResource(R.drawable.bg_badge_neutral);
            binding.tvBudgetStatusBadge.setTextColor(getColor(R.color.text_secondary));
            binding.tvBudgetUsage.setText(getString(R.string.budget_spent_only, FinanceUi.money(summary.budgetSpent)));
            binding.tvBudgetRemaining.setText(R.string.budget_unset_note);
            binding.pbBudgetProgress.setProgress(0);
            binding.tvBudgetSubAlert.setVisibility(View.GONE);
        }
    }

    // Cập nhật trạng thái ẩn/hiện số tiền trên giao diện
    private void updateBalanceDisplay() {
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
            // No data yet: a dash, never a sample figure.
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
                    new Intent(this, WalletDetailActivity.class)
                            .putExtra(WalletDetailActivity.EXTRA_WALLET_ID, w.id)));
            binding.llHomeWallets.addView(card.getRoot());
        }
        ItemHomeWalletBinding addCard = ItemHomeWalletBinding.inflate(getLayoutInflater(), binding.llHomeWallets, false);
        addCard.ivHomeWalletIcon.setImageResource(R.drawable.ic_plus);
        addCard.tvHomeWalletType.setText(R.string.quick_action_add_wallet);
        addCard.tvHomeWalletName.setText(R.string.wallet_add_title);
        addCard.tvHomeWalletBalance.setText(R.string.wallet_add_action);
        addCard.getRoot().setOnClickListener(v -> startActivity(new Intent(this, WalletAddActivity.class)));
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
            int amountColor = getColor(income ? R.color.amount_income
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
                row.ivTransactionIcon.setImageTintList(ColorStateList.valueOf(getColor(R.color.text_secondary)));
            } else {
                row.ivTransactionIcon.setImageResource(CategoryIcons.resource(item.iconKey));
                row.ivTransactionIcon.setImageTintList(ColorStateList.valueOf(
                        Color.parseColor(CategoryIcons.color(item.colorHex, item.type))));
            }
            row.getRoot().setOnClickListener(v -> startActivity(
                    new Intent(this, TransactionDetailActivity.class)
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
            getSharedPreferences(PREFS_UI, MODE_PRIVATE).edit().putBoolean(KEY_BALANCE_HIDDEN, isBalanceHidden).apply();
            updateBalanceDisplay();
        });
        binding.flNotification.setOnClickListener(v -> startActivity(new Intent(this, NotificationActivity.class)));
        binding.flChatbot.setOnClickListener(v -> startActivity(new Intent(this, com.example.fintrack.app.chatbot.ui.ChatbotActivity.class)));
        binding.btnActionRecord.setOnClickListener(v -> startActivity(new Intent(this, TransactionFormActivity.class)));
        binding.btnActionTransfer.setOnClickListener(v -> startActivity(new Intent(this, TransactionFormActivity.class)
                .putExtra(TransactionFormActivity.EXTRA_PREFILL_TYPE, TransactionType.TRANSFER.name())));
        binding.btnActionScan.setOnClickListener(v -> startActivity(new Intent(this, com.example.fintrack.app.ocr.ui.OcrCameraActivity.class)));
        binding.btnActionReport.setOnClickListener(v -> startActivity(new Intent(this, FinancialReportActivity.class)));
        binding.btnManageWallets.setOnClickListener(v -> startActivity(new Intent(this, WalletListActivity.class)));
        binding.btnSeeAllTransactions.setOnClickListener(v -> startActivity(new Intent(this, TransactionListActivity.class)));
        binding.btnRecordFirstTransaction.setOnClickListener(v -> startActivity(new Intent(this, TransactionFormActivity.class)));
        // No budget this month: the link invites the user to create one instead of opening an empty list.
        binding.homeBudgetLink.setEnabled(summary != null);
        binding.homeBudgetLink.setAlpha(summary != null ? 1.0f : 0.6f);
        binding.homeBudgetLink.setOnClickListener(v -> {
            if (summary == null) return;
            startActivity(new Intent(this,
                    summary.hasBudget() ? BudgetListActivity.class : MonthlyBudgetFormActivity.class));
        });

        FinanceUi.navigation(this, R.id.navHome);
    }

    // The bell dot reflects a real source only: unread demo notifications in mock, or server unread count in real flavors.
    private void updateNotificationDot() {
        if (BuildConfig.USE_MOCK) {
            NotificationProvider provider = FintrackApplication.container(this).notificationProvider();
            boolean unread = false;
            if (provider != null) {
                java.util.List<NotificationItem> items = provider.notifications();
                for (NotificationItem item : items) unread |= !item.isRead();
                NotificationTraySync.syncDemoUnread(this, origin.userId, items);
            }
            binding.viewNotificationDot.setVisibility(unread ? View.VISIBLE : View.GONE);
        } else if (notificationModel != null) {
            notificationModel.fetchUnreadCount();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Phiên lúc mở màn hình không còn là phiên hiện tại: đá về màn hình Login
        if (sessionStore != null && SessionExpiry.redirectIfEnded(this, origin)) return;
        updateNotificationDot();
        if (userViewModel != null) {
            userViewModel.fetchProfile();
        }
        refreshSummary();
    }
}
