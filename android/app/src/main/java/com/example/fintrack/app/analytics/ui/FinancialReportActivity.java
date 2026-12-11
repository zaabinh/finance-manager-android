package com.example.fintrack.app.analytics.ui;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.NumberPicker;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.ColorUtils;
import androidx.lifecycle.ViewModelProvider;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import com.example.fintrack.R;
import com.example.fintrack.app.FintrackApplication;
import com.example.fintrack.app.analytics.remote.AnalyticsResponse;
import com.example.fintrack.app.analytics.util.AnalyticsColors;
import com.example.fintrack.app.analytics.util.AnalyticsFormat;
import com.example.fintrack.app.analytics.util.AnalyticsPeriod;
import com.example.fintrack.app.analytics.viewmodel.AnalyticsViewModel;
import com.example.fintrack.app.budget.ui.BudgetDetailActivity;
import com.example.fintrack.app.budget.ui.BudgetListActivity;
import com.example.fintrack.app.category.model.CategoryIcons;
import com.example.fintrack.app.core.network.Resource;
import com.example.fintrack.app.core.session.SessionSnapshot;
import com.example.fintrack.app.core.ui.SessionExpiry;
import com.example.fintrack.app.finance.ui.FinanceErrors;
import com.example.fintrack.app.finance.ui.FinanceUi;
import com.example.fintrack.app.transaction.ui.TransactionListActivity;
import com.example.fintrack.databinding.ActivityFinancialReportBinding;
import com.example.fintrack.databinding.ItemAnalyticsCategoryBinding;
import com.example.fintrack.databinding.ItemBudgetBinding;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class FinancialReportActivity extends AppCompatActivity {
    private static final String STATE_MONTH = "month";
    private static final String STATE_CATEGORY = "category";
    private static final String STATE_FIRST_RESUME = "firstResume";

    private ActivityFinancialReportBinding binding;
    private AnalyticsViewModel model;
    private AnalyticsResponse report;
    private SessionSnapshot origin;

    private String currentMonth, selectedCategoryId, storyMonth;
    private boolean firstResume = true;

    private Map<String, Integer> categoryColors = new HashMap<>();
    private final Map<String, View> categoryRows = new HashMap<>();

    private final ActivityResultLauncher<Intent> storyLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        if (result.getResultCode() != RESULT_OK
                                || result.getData() == null
                                || model == null) return;

                        String month = result.getData().getStringExtra(
                                FinancialStoryActivity.EXTRA_MONTH);

                        if (month == null) return;

                        selectedCategoryId = null;
                        model.load(month);
                    });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this);
        super.onCreate(savedInstanceState);

        origin = FintrackApplication.container(this).sessionStore().current();
        if (!authenticated()) return;

        binding = ActivityFinancialReportBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        FinanceUi.edgeToEdgeInsets(binding.getRoot());

        binding.toolbarFinancialReport.setNavigationOnClickListener(v -> finish());

        model = new ViewModelProvider(this,
                FintrackApplication.container(this).viewModelFactory())
                .get(AnalyticsViewModel.class);

        if (savedInstanceState != null) {
            selectedCategoryId = savedInstanceState.getString(STATE_CATEGORY);
            firstResume = savedInstanceState.getBoolean(STATE_FIRST_RESUME, false);
        }

        setupListeners();
        updateMonthControls();

        model.report().observe(this, this::renderState);

        if (model.report().getValue() == null) {
            model.load(savedInstanceState == null
                    ? null : savedInstanceState.getString(STATE_MONTH));
        }
    }

    private void setupListeners() {
        binding.toolbarFinancialReport.getMenu()
                .add(R.string.financial_report_refresh)
                .setOnMenuItemClickListener(item -> {
                    model.refresh();
                    return true;
                });

        binding.btnPreviousMonth.setOnClickListener(v -> {
            String month = model.selectedMonth();
            if (month != null) loadMonth(AnalyticsPeriod.previous(month));
        });

        binding.btnNextMonth.setOnClickListener(v -> {
            String month = model.selectedMonth();
            if (month != null) loadMonth(AnalyticsPeriod.next(month));
        });

        binding.btnSelectReportMonth.setOnClickListener(v -> showMonthPicker());
        binding.btnRetryReport.setOnClickListener(v -> model.refresh());

        binding.donutChart.setOnCategorySelectedListener(this::selectCategory);

        binding.btnViewCategoryTransactions.setOnClickListener(v -> {
            if (report != null && selectedCategoryId != null) {
                openTransactions(selectedCategoryId);
            }
        });

        binding.btnViewBudgets.setOnClickListener(v -> {
            if (report == null) return;

            startActivity(new Intent(this, BudgetListActivity.class)
                    .putExtra(BudgetListActivity.EXTRA_MONTH, report.month));
        });

        binding.btnOpenFinancialStory.setEnabled(false);

        binding.btnOpenFinancialStory.setOnClickListener(v -> {
            if (storyMonth == null) return;

            storyLauncher.launch(new Intent(this, FinancialStoryActivity.class)
                    .putExtra(FinancialStoryActivity.EXTRA_MONTH, storyMonth));
        });
    }

    private void loadMonth(String month) {
        if (month == null || currentMonth == null
                || month.compareTo(currentMonth) > 0) return;

        selectedCategoryId = null;
        model.load(month);
    }

    private void renderState(Resource<AnalyticsResponse> resource) {
        if (!authenticated()) return;

        switch (resource.getStatus()) {
            case LOADING:
                report = null;
                showState(true, false, false);
                break;

            case SUCCESS:
                report = resource.getData();
                renderReport();
                showState(false, true, false);
                break;

            case ERROR:
                report = null;
                binding.tvReportError.setText(
                        FinanceUi.error(FinanceErrors.problem(resource.getError())));
                showState(false, false, true);
                break;
        }

        updateMonthControls();
    }

    private void showState(boolean loading, boolean content, boolean error) {
        FinanceUi.visible(binding.layoutReportLoading, loading);
        FinanceUi.visible(binding.scrollFinancialReport, content);
        FinanceUi.visible(binding.layoutReportError, error);
    }

    private void renderReport() {
        currentMonth = AnalyticsPeriod.currentMonth(report.snapshotAt, report.timeZone);

        categoryColors = AnalyticsColors.resolve(report.categories);

        renderMonthlyFlow();
        renderStory();
        renderCategories();
        renderWeeklyExpense();
        renderBudgets();

        FinanceUi.visible(binding.tvReportEmpty,
                report.monthlyFlow.incomeMinor == 0
                        && report.monthlyFlow.expenseMinor == 0);
    }

    private void renderMonthlyFlow() {
        AnalyticsResponse.MonthlyFlow flow = report.monthlyFlow;
        AnalyticsResponse.Comparison comparison = report.comparison;

        binding.tvNetDifference.setText(
                AnalyticsFormat.signedMoney(flow.netDifferenceMinor));

        binding.tvReportIncome.setText(
                AnalyticsFormat.money(flow.incomeMinor));

        binding.tvReportExpense.setText(
                AnalyticsFormat.money(flow.expenseMinor));

        binding.tvIncomeChange.setText(
                AnalyticsFormat.signedPercent(
                        comparison == null ? null : comparison.incomeChangePercent));

        binding.tvExpenseChange.setText(
                AnalyticsFormat.signedPercent(
                        comparison == null ? null : comparison.expenseChangePercent));

        if (comparison == null
                || comparison.previousMonth == null
                || (comparison.incomeChangePercent == null
                && comparison.expenseChangePercent == null)) {
            binding.tvComparisonNote.setText(
                    R.string.financial_report_no_comparison);
        } else {
            binding.tvComparisonNote.setText(getString(
                    report.currentMonth
                            ? R.string.financial_report_mtd_comparison
                            : R.string.financial_report_comparison,
                    monthDisplay(comparison.previousMonth)));
        }

        if (report.currentMonth) {
            String date = AnalyticsPeriod.currentDate(
                    report.snapshotAt, report.timeZone);

            binding.tvReportPeriodNote.setText(getString(
                    R.string.financial_report_partial,
                    dateDisplay(date)));
        } else {
            binding.tvReportPeriodNote.setText(
                    R.string.financial_report_completed);
        }
    }

    private void renderStory() {
        storyMonth = AnalyticsPeriod.previous(report.month);

        binding.tvStoryMonth.setText(storyMonth == null
                ? getString(R.string.financial_report_story_unavailable)
                : getString(R.string.financial_story_month,
                storyMonth.substring(5, 7) + "/" + storyMonth.substring(0, 4)));

        binding.btnOpenFinancialStory.setEnabled(storyMonth != null);
    }

    private void renderCategories() {
        binding.containerCategoryRows.removeAllViews();
        categoryRows.clear();

        FinanceUi.visible(binding.tvCategoryEmpty, report.categories.isEmpty());

        for (AnalyticsResponse.CategoryExpense category : report.categories) {
            ItemAnalyticsCategoryBinding row = ItemAnalyticsCategoryBinding.inflate(
                    getLayoutInflater(), binding.containerCategoryRows, false);

            int color = categoryColors.getOrDefault(category.categoryId,
                    getColor(R.color.color_primary));

            row.ivCategoryIcon.setImageResource(CategoryIcons.resource(category.iconKey));
            row.ivCategoryIcon.setImageTintList(ColorStateList.valueOf(color));

            row.containerCategoryIcon.setBackground(
                    roundedBackground(ColorUtils.setAlphaComponent(color, 32)));

            row.tvCategoryName.setText(category.archived
                    ? getString(R.string.analytics_category_archived, category.name)
                    : category.name);

            row.tvCategoryPercent.setText(getString(
                    R.string.analytics_category_share,
                    AnalyticsFormat.percent(category.sharePercent)));

            row.tvCategoryAmount.setText(
                    AnalyticsFormat.money(category.amountMinor));

            View root = row.getRoot();
            root.setForeground(root.getBackground());
            root.setBackgroundColor(Color.TRANSPARENT);

            root.setOnClickListener(v -> selectCategory(
                    category.categoryId.equals(selectedCategoryId)
                            ? null : category.categoryId));

            categoryRows.put(category.categoryId, root);
            binding.containerCategoryRows.addView(root);
        }

        binding.donutChart.setData(report.categories, categoryColors);
        selectCategory(selectedCategoryId);
    }

    private void selectCategory(String categoryId) {
        selectedCategoryId = categoryRows.containsKey(categoryId)
                ? categoryId : null;

        binding.donutChart.setSelectedCategory(selectedCategoryId);

        for (Map.Entry<String, View> entry : categoryRows.entrySet()) {
            boolean selected = entry.getKey().equals(selectedCategoryId);

            entry.getValue().setSelected(selected);
            entry.getValue().setBackgroundColor(selected
                    ? getColor(R.color.bg_brand_subtle)
                    : Color.TRANSPARENT);
        }

        FinanceUi.visible(binding.btnViewCategoryTransactions,
                selectedCategoryId != null);
    }

    private void openTransactions(String categoryId) {
        startActivity(new Intent(this, TransactionListActivity.class)
                .putExtra(TransactionListActivity.EXTRA_MONTH, report.month)
                .putExtra(TransactionListActivity.EXTRA_CATEGORY_ID, categoryId));
    }

    private void renderWeeklyExpense() {
        String date = AnalyticsPeriod.currentDate(report.snapshotAt, report.timeZone);

        binding.weeklyBarChart.setData(
                report.weeks, report.peakWeekNumber, date);

        binding.tvPeakWeek.setText(R.string.financial_report_no_peak_week);

        if (report.peakWeekNumber == null) return;

        for (AnalyticsResponse.WeekExpense week : report.weeks) {
            if (week.weekNumber == report.peakWeekNumber) {
                binding.tvPeakWeek.setText(getString(
                        R.string.financial_report_peak_week,
                        week.weekNumber,
                        AnalyticsFormat.money(week.amountMinor)));
                break;
            }
        }
    }

    private void renderBudgets() {
        binding.containerBudgetRows.removeAllViews();

        FinanceUi.visible(binding.tvBudgetEmpty, report.budgets.isEmpty());

        for (AnalyticsResponse.BudgetItem budget : report.budgets) {
            ItemBudgetBinding row = ItemBudgetBinding.inflate(
                    getLayoutInflater(), binding.containerBudgetRows, false);

            int statusColor = budgetStatusColor(budget.status);

            row.ivBudgetCategoryIcon.setImageResource(
                    CategoryIcons.resource(budget.iconKey));

            int iconColor = categoryColors.getOrDefault(
                    budget.categoryId, getColor(R.color.text_secondary));

            row.ivBudgetCategoryIcon.setImageTintList(
                    ColorStateList.valueOf(iconColor));

            row.tvBudgetCategoryName.setText(budget.categoryName);
            row.tvBudgetPeriod.setText(FinanceUi.monthLabel(this, report.month));

            row.tvBudgetPercentage.setText(
                    AnalyticsFormat.percent(budget.usagePercent));

            row.tvBudgetPercentage.setTextColor(statusColor);

            row.tvBudgetSpent.setText(
                    AnalyticsFormat.money(budget.spentMinor));

            row.tvBudgetLimit.setText(
                    "/ " + AnalyticsFormat.money(budget.limitMinor));

            row.progressBudget.setIndicatorColor(statusColor);
            row.progressBudget.setProgress(
                    AnalyticsFormat.progress(budget.usagePercent));

            row.tvBudgetStatus.setText(
                    budgetStatusLabel(budget.status) + " · " + remainingLabel(budget));

            row.tvBudgetStatus.setTextColor(statusColor);

            row.getRoot().setOnClickListener(v ->
                    startActivity(new Intent(this, BudgetDetailActivity.class)
                            .putExtra(BudgetDetailActivity.EXTRA_MONTHLY_ID,
                                    budget.monthlyBudgetId)
                            .putExtra(BudgetDetailActivity.EXTRA_BUDGET_ID,
                                    budget.budgetId)
                            .putExtra(BudgetDetailActivity.EXTRA_TARGET_MONTH,
                                    report.month)
                            .putExtra(BudgetDetailActivity.EXTRA_CATEGORY_ID,
                                    budget.categoryId)));

            binding.containerBudgetRows.addView(row.getRoot());
        }
    }

    private int budgetStatusColor(String status) {
        if ("EXCEEDED".equals(status)) return getColor(R.color.status_error);
        if ("WARNING".equals(status)) return getColor(R.color.status_warning);
        if ("SAFE".equals(status)) return getColor(R.color.status_success);
        return getColor(R.color.text_secondary);
    }

    private String budgetStatusLabel(String status) {
        if ("EXCEEDED".equals(status)) {
            return getString(R.string.financial_report_budget_exceeded);
        }

        if ("WARNING".equals(status)) {
            return getString(R.string.financial_report_budget_warning);
        }

        if ("SAFE".equals(status)) {
            return getString(R.string.financial_report_budget_safe);
        }

        return getString(R.string.financial_report_budget_unknown);
    }

    private String remainingLabel(AnalyticsResponse.BudgetItem budget) {
        if (budget.remainingMinor < 0) {
            return getString(R.string.analytics_budget_exceeded_amount,
                    AnalyticsFormat.money(-budget.remainingMinor));
        }

        if (budget.remainingMinor == 0) {
            return getString(R.string.analytics_budget_limit_reached);
        }

        return getString(R.string.analytics_budget_remaining_amount,
                AnalyticsFormat.money(budget.remainingMinor));
    }

    private void updateMonthControls() {
        String selected = model.selectedMonth();

        binding.btnSelectReportMonth.setText(selected == null
                ? getString(R.string.select_report_month)
                : FinanceUi.monthLabel(this, selected));

        boolean ready = selected != null && currentMonth != null;

        binding.btnSelectReportMonth.setEnabled(ready);

        binding.btnPreviousMonth.setEnabled(ready
                && AnalyticsPeriod.previous(selected) != null);

        binding.btnNextMonth.setEnabled(ready
                && selected.compareTo(currentMonth) < 0);
    }

    private void showMonthPicker() {
        String selected = model.selectedMonth();

        if (selected == null || currentMonth == null) return;

        int maxYear = Integer.parseInt(currentMonth.substring(0, 4));
        int maxMonth = Integer.parseInt(currentMonth.substring(5, 7));

        LinearLayout container = new LinearLayout(this);
        container.setGravity(android.view.Gravity.CENTER);
        container.setPadding(dp(16), dp(16), dp(16), dp(16));

        NumberPicker month = new NumberPicker(this);
        NumberPicker year = new NumberPicker(this);

        year.setMinValue(1);
        year.setMaxValue(maxYear);
        year.setValue(Integer.parseInt(selected.substring(0, 4)));
        year.setWrapSelectorWheel(false);
        year.setContentDescription(getString(R.string.finance_year));

        month.setMinValue(1);
        month.setMaxValue(year.getValue() == maxYear ? maxMonth : 12);
        month.setValue(Integer.parseInt(selected.substring(5, 7)));
        month.setWrapSelectorWheel(false);
        month.setContentDescription(getString(R.string.budget_period_label));

        year.setOnValueChangedListener((picker, oldValue, newValue) -> {
            int limit = newValue == maxYear ? maxMonth : 12;

            if (month.getValue() > limit) month.setValue(limit);
            month.setMaxValue(limit);
        });

        container.addView(month);
        container.addView(year);

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.select_report_month)
                .setView(container)
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.picker_confirm, (dialog, which) -> {
                    year.clearFocus();
                    month.clearFocus();

                    String value = String.format(Locale.ROOT, "%04d-%02d",
                            year.getValue(), month.getValue());

                    loadMonth(value);
                })
                .show();
    }

    private GradientDrawable roundedBackground(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(12));
        return drawable;
    }

    private String monthDisplay(String month) {
        if (month == null || month.length() < 7) return month == null ? "" : month;
        return month.substring(5, 7) + "/" + month.substring(0, 4);
    }

    private String dateDisplay(String date) {
        if (date == null || date.length() < 10) return date == null ? "" : date;
        return date.substring(8, 10) + "/"
                + date.substring(5, 7) + "/"
                + date.substring(0, 4);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private boolean authenticated() {
        if (isFinishing()) return false;
        return !SessionExpiry.redirectIfEnded(this, origin);
    }

    @Override
    protected void onResume() {
        super.onResume();

        if (!authenticated() || model == null) return;

        if (!firstResume) model.refresh();
        firstResume = false;
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);

        if (model != null) {
            outState.putString(STATE_MONTH, model.selectedMonth());
            outState.putString(STATE_CATEGORY, selectedCategoryId);
        }
        outState.putBoolean(STATE_FIRST_RESUME, firstResume);
    }
}