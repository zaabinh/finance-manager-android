package com.example.fintrack.app.analytics.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.fintrack.R;
import com.example.fintrack.app.FintrackApplication;
import com.example.fintrack.app.analytics.domain.AnalyticsAggregator;
import com.example.fintrack.app.analytics.model.AnalyticsCategoryItem;
import com.example.fintrack.app.analytics.model.AnalyticsData;
import com.example.fintrack.app.analytics.provider.AnalyticsProvider;
import com.example.fintrack.app.budget.ui.BudgetDetailActivity;
import com.example.fintrack.app.budget.ui.BudgetListActivity;
import com.example.fintrack.app.budget.ui.MonthlyBudgetFormActivity;
import com.example.fintrack.app.core.di.AppContainer;
import com.example.fintrack.app.core.network.Resource;
import com.example.fintrack.app.core.session.SessionSnapshot;
import com.example.fintrack.app.core.ui.PickerSheet;
import com.example.fintrack.app.core.ui.SessionExpiry;
import com.example.fintrack.app.finance.data.FinanceRepository;
import com.example.fintrack.app.finance.domain.FinanceBook;
import com.example.fintrack.app.finance.domain.FinanceProblem;
import com.example.fintrack.app.finance.domain.Transaction;
import com.example.fintrack.app.finance.ui.FinanceErrors;
import com.example.fintrack.app.finance.ui.FinanceUi;
import com.example.fintrack.app.transaction.ui.TransactionListActivity;
import com.example.fintrack.databinding.ActivityAnalyticsBinding;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicBoolean;

public class AnalyticsActivity extends AppCompatActivity {

    private ActivityAnalyticsBinding binding;

    // Biến trạng thái
    private int currentStep = 1;
    private AnalyticsData analyticsData;
    private String currentMonth;
    private AnalyticsCategoryItem selectedCategory;
    private AnalyticsProvider provider;
    private SessionSnapshot origin;
    private AppContainer container;
    private AtomicBoolean activeRequestCancel;
    private String liveTimeZone = FinanceBook.ZONE.getID();
    private boolean firstResume = true;

    private static final String STATE_STEP = "step";
    private static final String STATE_MONTH = "month";
    private static final int MAX_ANALYTICS_PAGES = 20;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAnalyticsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        FinanceUi.insets(findViewById(android.R.id.content));

        binding.btnBack.setOnClickListener(v -> finish());
        binding.btnAnalyticsGoHistory.setOnClickListener(v -> {
            startActivity(new Intent(this, TransactionListActivity.class));
            finish();
        });
        binding.btnAnalyticsRetry.setOnClickListener(v -> loadLiveAnalytics(currentMonth));
        binding.btnAnalyticsPickMonth.setOnClickListener(v -> openMonthPicker());

        container = FintrackApplication.container(this);
        provider = container.analyticsProvider();
        setupListeners();

        if (provider != null) {
            currentMonth = getResources().getStringArray(R.array.analytics_demo_months)[0];
            if (savedInstanceState != null) {
                currentStep = savedInstanceState.getInt(STATE_STEP, 1);
                currentMonth = savedInstanceState.getString(STATE_MONTH, currentMonth);
            }
            loadMockAnalyticsData(currentMonth);
            updateStepUI();
        } else {
            origin = container.sessionStore().current();
            if (origin.userId == null || origin.userId.trim().isEmpty() || !SessionExpiry.isCurrent(this, origin)) {
                SessionExpiry.redirectToLogin(this);
                return;
            }
            currentMonth = FinanceBook.month(System.currentTimeMillis());
            if (savedInstanceState != null) {
                currentStep = savedInstanceState.getInt(STATE_STEP, 1);
                String savedMonth = savedInstanceState.getString(STATE_MONTH);
                if (savedMonth != null && savedMonth.matches("\\d{4}-\\d{2}")) {
                    currentMonth = savedMonth;
                }
            }
            loadLiveAnalytics(currentMonth);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (provider == null && origin != null) {
            if (SessionExpiry.redirectIfEnded(this, origin)) return;
            if (firstResume) {
                firstResume = false;
            } else {
                loadLiveAnalytics(currentMonth);
            }
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_STEP, currentStep);
        outState.putString(STATE_MONTH, currentMonth);
    }

    @Override
    protected void onDestroy() {
        cancelPendingRequest();
        super.onDestroy();
    }

    private void cancelPendingRequest() {
        if (activeRequestCancel != null) {
            activeRequestCancel.set(true);
            activeRequestCancel = null;
        }
    }

    private void loadMockAnalyticsData(String month) {
        currentMonth = month;
        binding.scrollAnalytics.setVisibility(View.VISIBLE);
        binding.layoutNotConnected.setVisibility(View.GONE);
        binding.tvSelectedMonth.setText(month);
        binding.tvAnalyticsDisclaimer.setText(R.string.analytics_demo_disclaimer);
        analyticsData = provider.getAnalyticsDataForMonth(month);
        bindAnalyticsData();
    }

    private void loadLiveAnalytics(String yyyyMm) {
        if (origin != null && SessionExpiry.redirectIfEnded(this, origin)) return;
        cancelPendingRequest();
        currentMonth = yyyyMm;
        showLoadingState(yyyyMm);

        final AtomicBoolean canceled = new AtomicBoolean(false);
        activeRequestCancel = canceled;

        container.executors().io().execute(() -> {
            if (canceled.get()) return;
            try {
                FinanceRepository repo = container.financeRepository(origin);
                FinanceBook book = repo.read(FinanceRepository.Scope.BUDGETS, null);
                if (canceled.get()) return;

                FinanceBook.Query query = FinanceBook.Query.month(yyyyMm, null, null, null, null);
                List<Transaction> allTransactions = new ArrayList<>();
                boolean partial = false;
                FinanceBook.Page first = repo.transactions(query, 0);
                allTransactions.addAll(first.items);
                int totalPages = Math.max(1, first.totalPages);
                if (totalPages > MAX_ANALYTICS_PAGES) partial = true;
                int limit = Math.min(totalPages, MAX_ANALYTICS_PAGES);
                for (int p = 1; p < limit; p++) {
                    if (canceled.get()) return;
                    FinanceBook.Page page = repo.transactions(query, p);
                    allTransactions = FinanceBook.merge(allTransactions, page.items);
                }

                AnalyticsData aggregated = AnalyticsAggregator.build(book, allTransactions, yyyyMm, partial, liveLabels());
                final String tz = book.timeZone();
                container.executors().main().execute(() -> {
                    if (canceled.get() || isFinishing() || isDestroyed() || binding == null) return;
                    if (origin != null && SessionExpiry.redirectIfEnded(this, origin)) return;
                    if (tz != null && !tz.trim().isEmpty()) liveTimeZone = tz;
                    analyticsData = aggregated;
                    if (!aggregated.isHasData()) {
                        showEmptyMonthState(yyyyMm);
                    } else {
                        binding.layoutNotConnected.setVisibility(View.GONE);
                        binding.scrollAnalytics.setVisibility(View.VISIBLE);
                        bindAnalyticsData();
                        updateStepUI();
                    }
                });
            } catch (Exception error) {
                FinanceProblem problem = FinanceErrors.problem(FinanceRepository.error(error));
                container.executors().main().execute(() -> {
                    if (canceled.get() || isFinishing() || isDestroyed() || binding == null) return;
                    if (origin != null && SessionExpiry.redirectIfEnded(this, origin)) return;
                    if (problem == FinanceProblem.UNAUTHORIZED && origin != null) {
                        SessionExpiry.redirectIfEnded(this, origin);
                        return;
                    }
                    showErrorState(getString(FinanceUi.error(problem)));
                });
            }
        });
    }

    private void showLoadingState(String yyyyMm) {
        binding.scrollAnalytics.setVisibility(View.GONE);
        binding.layoutNotConnected.setVisibility(View.VISIBLE);
        binding.progressAnalyticsLoading.setVisibility(View.VISIBLE);
        binding.tvNotConnectedTitle.setText(R.string.analytics_loading_text);
        binding.tvNotConnectedBody.setText(FinanceUi.monthLabel(this, yyyyMm));
        binding.btnAnalyticsRetry.setVisibility(View.GONE);
        binding.btnAnalyticsPickMonth.setVisibility(View.GONE);
        binding.btnAnalyticsGoHistory.setVisibility(View.GONE);
    }

    private void showEmptyMonthState(String yyyyMm) {
        binding.scrollAnalytics.setVisibility(View.GONE);
        binding.layoutNotConnected.setVisibility(View.VISIBLE);
        binding.progressAnalyticsLoading.setVisibility(View.GONE);
        binding.tvNotConnectedTitle.setText(getString(R.string.analytics_empty_month_title, FinanceUi.monthLabel(this, yyyyMm)));
        binding.tvNotConnectedBody.setText(R.string.analytics_empty_month_body);
        binding.btnAnalyticsRetry.setVisibility(View.GONE);
        binding.btnAnalyticsPickMonth.setVisibility(View.VISIBLE);
        binding.btnAnalyticsGoHistory.setVisibility(View.VISIBLE);
    }

    private void showErrorState(String message) {
        binding.scrollAnalytics.setVisibility(View.GONE);
        binding.layoutNotConnected.setVisibility(View.VISIBLE);
        binding.progressAnalyticsLoading.setVisibility(View.GONE);
        binding.tvNotConnectedTitle.setText(R.string.analytics_error_title);
        binding.tvNotConnectedBody.setText(message);
        binding.btnAnalyticsRetry.setVisibility(View.VISIBLE);
        binding.btnAnalyticsPickMonth.setVisibility(View.GONE);
        binding.btnAnalyticsGoHistory.setVisibility(View.VISIBLE);
    }

    private void bindAnalyticsData() {
        if (analyticsData == null) return;
        binding.tvSelectedMonth.setText(analyticsData.getMonthName());
        if (provider == null) {
            binding.tvAnalyticsDisclaimer.setText(analyticsData.isPartialData()
                    ? R.string.analytics_live_partial_disclaimer
                    : R.string.analytics_live_disclaimer);
        } else {
            binding.tvAnalyticsDisclaimer.setText(R.string.analytics_demo_disclaimer);
        }

        // Slide 1
        binding.tvSlide1NetDiff.setText(analyticsData.getNetDifference());
        binding.tvSlide1Income.setText(analyticsData.getTotalIncome());
        binding.tvSlide1Expense.setText(analyticsData.getTotalExpense());
        binding.tvSlide1Note.setText(analyticsData.getOverviewNote());

        // Slide 2
        setupSlide2CategoryPills();

        // Slide 3
        List<AnalyticsCategoryItem> cats = analyticsData.getCategoryBreakdown();
        boolean hasExpenses = cats != null && !cats.isEmpty();
        if (hasExpenses) {
            binding.tvSlide3PeakHeader.setText(getString(R.string.analytics_peak_week_header, analyticsData.getPeakWeekNumber()));
            binding.tvSlide3PeakSub.setText(getString(R.string.analytics_peak_week_sub,
                    analyticsData.getPeakWeekAmount(), analyticsData.getPeakWeekSharePercentage()));
        } else {
            binding.tvSlide3PeakHeader.setText(R.string.analytics_no_expense_in_month);
            binding.tvSlide3PeakSub.setText(R.string.analytics_slide2_empty);
        }
        updateSlide3WeeklyChart(hasExpenses);

        // Slide 4
        if (analyticsData.isHasBudgetData()) {
            binding.tvSlide4CategoryName.setText(getString(R.string.analytics_budget_category, analyticsData.getBudgetCategoryName()));
            binding.tvSlide4BudgetPercent.setText(getString(R.string.analytics_budget_percent, analyticsData.getBudgetUsedPercentage()));
            binding.pbSlide4Budget.setProgress(Math.max(0, Math.min(100, analyticsData.getBudgetUsedPercentage())));
            binding.tvSlide4Spent.setText(getString(R.string.analytics_budget_spent, analyticsData.getBudgetSpentFormatted()));
            binding.tvSlide4Remaining.setText(analyticsData.isBudgetExceeded()
                    ? analyticsData.getBudgetRemainingFormatted()
                    : getString(R.string.analytics_budget_remaining, analyticsData.getBudgetRemainingFormatted()));
            binding.tvSlide4AlertTitle.setText(analyticsData.isBudgetExceeded()
                    ? R.string.analytics_slide4_exceeded_title
                    : analyticsData.getBudgetUsedPercentage() >= 80
                    ? R.string.analytics_slide4_alert_title
                    : R.string.analytics_slide4_healthy_title);
        } else {
            binding.tvSlide4CategoryName.setText(R.string.analytics_budget_unset_label);
            binding.tvSlide4BudgetPercent.setText(R.string.analytics_budget_unset_percent);
            binding.pbSlide4Budget.setProgress(0);
            binding.tvSlide4Spent.setText(getString(R.string.analytics_budget_spent, analyticsData.getBudgetSpentFormatted()));
            binding.tvSlide4Remaining.setText("");
            binding.tvSlide4AlertTitle.setText(R.string.analytics_slide4_unset_title);
        }
        binding.tvSlide4AlertNote.setText(analyticsData.getBudgetNote());

        // Slide 5
        binding.tvSlide5TipMessage.setText(analyticsData.getTipMessage());
        binding.tvSlide5SuggestionAction.setText(getString(R.string.analytics_tip_suggestion, analyticsData.getTipSuggestionAction()));
    }

    private void setupSlide2CategoryPills() {
        ChipGroup group = binding.containerSlide2Pills;
        group.setOnCheckedStateChangeListener(null);
        group.removeAllViews();
        List<AnalyticsCategoryItem> categories = analyticsData.getCategoryBreakdown();
        if (categories == null || categories.isEmpty()) {
            binding.layoutSlide2Content.setVisibility(View.GONE);
            binding.tvSlide2Empty.setVisibility(View.VISIBLE);
            return;
        }
        binding.layoutSlide2Content.setVisibility(View.VISIBLE);
        binding.tvSlide2Empty.setVisibility(View.GONE);

        selectedCategory = categories.get(0);
        updateSlide2SelectedCategoryUI(selectedCategory);

        for (AnalyticsCategoryItem item : categories) {
            Chip chip = new Chip(this);
            chip.setId(View.generateViewId());
            chip.setText(item.getName());
            chip.setCheckable(true);
            chip.setCheckedIconVisible(false);
            chip.setEnsureMinTouchTargetSize(true);
            chip.setChipBackgroundColorResource(R.color.chip_story_pill_bg);
            chip.setChipStrokeColorResource(R.color.chip_story_pill_stroke);
            chip.setChipStrokeWidth(getResources().getDimension(R.dimen.divider_height));
            chip.setTextColor(getColorStateList(R.color.chip_story_pill_fg));
            chip.setChecked(item.getId().equals(selectedCategory.getId()));
            chip.setOnClickListener(v -> {
                selectedCategory = item;
                updateSlide2SelectedCategoryUI(item);
            });
            group.addView(chip);
        }
    }

    private void updateSlide3WeeklyChart(boolean hasExpenses) {
        int[] shares = analyticsData.getWeeklyShares();
        if (shares == null || shares.length < 4) return;
        int maxShare = 1;
        for (int s : shares) {
            if (s > maxShare) maxShare = s;
        }
        View[] bars = {binding.barWeek1, binding.barWeek2, binding.barWeek3, binding.barWeek4};
        TextView[] labels = {binding.tvWeek1Label, binding.tvWeek2Label, binding.tvWeek3Label, binding.tvWeek4Label};
        View[] cols = {binding.layoutWeek1, binding.layoutWeek2, binding.layoutWeek3, binding.layoutWeek4};
        int maxHeightPx = dp(105);
        int minHeightPx = dp(16);
        for (int i = 0; i < 4; i++) {
            int share = Math.max(0, shares[i]);
            int heightPx = hasExpenses
                    ? Math.max(minHeightPx, Math.round((share / (float) maxShare) * maxHeightPx))
                    : minHeightPx;
            android.view.ViewGroup.LayoutParams lp = bars[i].getLayoutParams();
            lp.height = heightPx;
            bars[i].setLayoutParams(lp);
            boolean peak = hasExpenses && (i + 1) == analyticsData.getPeakWeekNumber();
            bars[i].setBackgroundResource(peak ? R.drawable.bg_story_bar_active : R.drawable.bg_story_bar_inactive);
            labels[i].setTextColor(getColor(peak ? R.color.white : R.color.text_on_primary_subtle));
            labels[i].setTypeface(null, peak ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            cols[i].setContentDescription(getString(R.string.analytics_week_bar_desc, i + 1, share));
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void updateSlide2SelectedCategoryUI(AnalyticsCategoryItem item) {
        if (item == null) return;
        if (item.getIconResId() != 0) {
            binding.ivSlide2CategoryIcon.setImageResource(item.getIconResId());
        }
        binding.tvSlide2CategoryPercent.setText(item.getPercentage() + "%");
        binding.tvSlide2CategoryDetail.setText(item.getName() + " · " + item.getAmountFormatted());
        binding.pbSlide2Progress.setProgress(item.getPercentage());
    }

    private void updateStepUI() {
        binding.tvStoryStepCounter.setText(getString(
                provider != null ? R.string.analytics_step_counter : R.string.analytics_step_counter_live,
                currentStep));

        View[] segs = {binding.progressSeg1, binding.progressSeg2, binding.progressSeg3, binding.progressSeg4, binding.progressSeg5};
        for (int i = 0; i < segs.length; i++) {
            if (i < currentStep) {
                segs[i].setBackgroundResource(R.drawable.bg_story_progress_active);
            } else {
                segs[i].setBackgroundResource(R.drawable.bg_story_progress_inactive);
            }
        }

        binding.layoutSlide1.setVisibility(currentStep == 1 ? View.VISIBLE : View.GONE);
        binding.layoutSlide2.setVisibility(currentStep == 2 ? View.VISIBLE : View.GONE);
        binding.layoutSlide3.setVisibility(currentStep == 3 ? View.VISIBLE : View.GONE);
        binding.layoutSlide4.setVisibility(currentStep == 4 ? View.VISIBLE : View.GONE);
        binding.layoutSlide5.setVisibility(currentStep == 5 ? View.VISIBLE : View.GONE);

        binding.btnPrevStep.setEnabled(currentStep > 1);
        binding.btnPrevStep.setAlpha(currentStep > 1 ? 1.0f : 0.4f);

        if (currentStep == 5) {
            binding.btnNextStep.setText(R.string.btn_review);
        } else {
            binding.btnNextStep.setText(R.string.btn_next);
        }
    }

    private void setupListeners() {
        binding.btnSelectMonth.setOnClickListener(v -> openMonthPicker());

        binding.btnPrevStep.setOnClickListener(v -> {
            if (currentStep > 1) {
                currentStep--;
                updateStepUI();
            }
        });

        binding.btnNextStep.setOnClickListener(v -> {
            if (currentStep < 5) {
                currentStep++;
                updateStepUI();
            } else {
                currentStep = 1;
                updateStepUI();
            }
        });

        binding.btnSlide5Suggestion.setOnClickListener(v -> openSlide5Action());
    }

    private void openMonthPicker() {
        if (provider != null) {
            String[] months = getResources().getStringArray(R.array.analytics_demo_months);
            List<PickerSheet.Option> options = new ArrayList<>();
            for (String m : months) {
                options.add(new PickerSheet.Option(m, m, R.drawable.ic_calendar));
            }
            PickerSheet.showInstant(this, R.string.select_report_month, options, currentMonth, 0, null, chosen -> {
                loadMockAnalyticsData(chosen);
                currentStep = 1;
                updateStepUI();
            });
            return;
        }
        List<PickerSheet.Option> options = buildRecentLiveMonthOptions();
        PickerSheet.showInstant(this, R.string.select_report_month, options, currentMonth,
                R.string.transaction_change_month,
                () -> FinanceUi.month(this, currentMonth, picked -> {
                    currentStep = 1;
                    loadLiveAnalytics(picked);
                }),
                chosen -> {
                    currentStep = 1;
                    loadLiveAnalytics(chosen);
                });
    }

    private List<PickerSheet.Option> buildRecentLiveMonthOptions() {
        List<PickerSheet.Option> options = new ArrayList<>();
        Calendar cal = Calendar.getInstance(TimeZone.getTimeZone(liveTimeZone));
        for (int i = 0; i < 6; i++) {
            String ym = String.format(Locale.ROOT, "%04d-%02d", cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1);
            options.add(new PickerSheet.Option(ym, FinanceUi.monthLabel(this, ym).toString(), R.drawable.ic_calendar));
            cal.add(Calendar.MONTH, -1);
        }
        return options;
    }

    private void openSlide5Action() {
        if (provider != null || analyticsData == null) {
            startActivity(new Intent(this, BudgetListActivity.class));
            return;
        }
        if (analyticsData.isPartialData()) {
            startActivity(new Intent(this, TransactionListActivity.class));
            return;
        }
        if (analyticsData.getBudgetActionMonthlyId() != null) {
            startActivity(new Intent(this, BudgetDetailActivity.class)
                    .putExtra(BudgetDetailActivity.EXTRA_MONTHLY_ID, analyticsData.getBudgetActionMonthlyId()));
        } else if (!analyticsData.isHasBudgetData()
                && analyticsData.getCategoryBreakdown() != null
                && !analyticsData.getCategoryBreakdown().isEmpty()
                && analyticsData.getTargetMonthYyyyMm() != null) {
            startActivity(new Intent(this, MonthlyBudgetFormActivity.class)
                    .putExtra(TransactionListActivity.EXTRA_MONTH, analyticsData.getTargetMonthYyyyMm()));
        } else if (analyticsData.getCategoryBreakdown() == null || analyticsData.getCategoryBreakdown().isEmpty()) {
            startActivity(new Intent(this, TransactionListActivity.class));
        } else {
            startActivity(new Intent(this, BudgetListActivity.class));
        }
    }

    private AnalyticsAggregator.Labels liveLabels() {
        return new AnalyticsAggregator.Labels() {
            @Override public String monthDisplay(String yyyyMm) {
                return FinanceUi.monthLabel(AnalyticsActivity.this, yyyyMm).toString();
            }
            @Override public String otherCategoryName() { return getString(R.string.analytics_other_category); }
            @Override public String overviewSurplusNote() { return getString(R.string.analytics_overview_surplus); }
            @Override public String overviewDeficitNote() { return getString(R.string.analytics_overview_deficit); }
            @Override public String overviewBalancedNote() { return getString(R.string.analytics_overview_balanced); }
            @Override public String overviewZeroExpenseNote() { return getString(R.string.analytics_overview_zero_expense); }
            @Override public String noExpenseInMonth() { return getString(R.string.analytics_no_expense_in_month); }
            @Override public String budgetCategoryMonthlyFallback(String monthLabel) {
                return getString(R.string.analytics_budget_monthly_fallback, monthLabel);
            }
            @Override public String budgetRemainingExceeded(String overAmountFormatted) {
                return getString(R.string.analytics_budget_remaining_exceeded, overAmountFormatted);
            }
            @Override public String budgetUnsetLabel() { return getString(R.string.analytics_budget_unset_label); }
            @Override public String budgetUnsetNote() { return getString(R.string.analytics_budget_unset_note); }
            @Override public String budgetExceededNote(String categoryName, int percent) {
                return getString(R.string.analytics_budget_exceeded_note, categoryName, percent);
            }
            @Override public String budgetWarningNote(String categoryName, int percent) {
                return getString(R.string.analytics_budget_warning_note, categoryName, percent);
            }
            @Override public String budgetHealthyNote(String categoryName, int percent) {
                return getString(R.string.analytics_budget_healthy_note, categoryName, percent);
            }
            @Override public String tipBudgetExceeded(String categoryName, int percent) {
                return getString(R.string.analytics_tip_budget_exceeded, categoryName, percent);
            }
            @Override public String tipBudgetHealthy(String topCategoryName, int topPercent) {
                return getString(R.string.analytics_tip_budget_healthy, topCategoryName, topPercent);
            }
            @Override public String tipCreateBudget(String topCategoryName, int topPercent) {
                return getString(R.string.analytics_tip_create_budget, topCategoryName, topPercent);
            }
            @Override public String tipRecordMore() { return getString(R.string.analytics_tip_record_more); }
            @Override public String tipPartialData() { return getString(R.string.analytics_tip_partial_data); }
            @Override public String tipActionReviewCategory(String categoryName) {
                return getString(R.string.analytics_tip_action_review_category, categoryName);
            }
            @Override public String tipActionViewBudgets() { return getString(R.string.analytics_tip_action_view_budgets); }
            @Override public String tipActionCreateBudget() { return getString(R.string.analytics_tip_action_create_budget); }
            @Override public String tipActionViewHistory() { return getString(R.string.analytics_tip_action_view_history); }
        };
    }
}
