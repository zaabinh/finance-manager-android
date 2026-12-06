package com.example.fintrack.app.budget.ui;

import com.example.fintrack.app.finance.domain.Budget;
import com.example.fintrack.app.finance.domain.MonthlyBudget;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import com.example.fintrack.R;
import com.example.fintrack.app.budget.adapter.BudgetAdapter;
import com.example.fintrack.app.finance.ui.FinanceActivity;
import com.example.fintrack.app.finance.ui.FinanceUi;
import com.example.fintrack.databinding.ActivityBudgetListBinding;
import com.example.fintrack.app.transaction.ui.TransactionListActivity;
import java.util.Collections;
import java.util.List;

/**
 * Màn hình danh sách Ngân sách (BudgetListActivity):
 * - Phần trên: Tổng ngân sách tháng hiện tại (Monthly Budget).
 * - Phần dưới (tách biệt rõ ràng): Danh sách ngân sách theo từng danh mục (Category Budgets).
 */
public final class BudgetListActivity extends FinanceActivity {
    private ActivityBudgetListBinding binding;
    private BudgetAdapter categoryAdapter;
    public static final String EXTRA_MONTH = "month";
    private String targetMonth;

    @Override protected com.example.fintrack.app.finance.data.FinanceRepository.Scope readScope() {
        return com.example.fintrack.app.finance.data.FinanceRepository.Scope.BUDGETS;
    }

    @Override
    protected View contentView() { binding = ActivityBudgetListBinding.inflate(getLayoutInflater()); return binding.getRoot(); }

    @Override
    protected void bind(Bundle saved) {
        FinanceUi.navigation(this, R.id.navBudget);
        String requested = getIntent().getStringExtra(EXTRA_MONTH);
        if (requested != null && requested.matches("[0-9]{4}-(0[1-9]|1[0-2])")
                && requested.compareTo("0001-01") >= 0 && requested.compareTo("9998-12") <= 0) {
            targetMonth = requested;
        }
        categoryAdapter = new BudgetAdapter(null, null, null);
        binding.rvBudgets.setAdapter(categoryAdapter);
        binding.btnAddBudgetHeader.setOnClickListener(view -> add());
        binding.stateEmpty.btnStatePrimary.setOnClickListener(view -> add());
    }

    /** Thêm ngân sách danh mục (nếu đã có ngân sách tháng hiện tại) hoặc tạo ngân sách tháng mới. */
    private void add() {
        if (book != null) {
            String month = targetMonth != null ? targetMonth : book.monthAt(System.currentTimeMillis());
            MonthlyBudget current = book.monthlyBudgetFor(month);
            if (current != null) {
                startActivity(new Intent(this, BudgetFormActivity.class)
                        .putExtra(BudgetDetailActivity.EXTRA_MONTHLY_ID, current.id));
                return;
            }
        }
        Intent intent = new Intent(this, MonthlyBudgetFormActivity.class);
        if (targetMonth != null) intent.putExtra(TransactionListActivity.EXTRA_MONTH, targetMonth);
        startActivity(intent);
    }

    @Override
    protected void loading(boolean loading) { FinanceUi.visible(binding.stateLoadingList.getRoot(), loading && book == null); }

    @Override
    protected void render() {
        if (book == null) return;
        String month = targetMonth != null ? targetMonth : book.monthAt(System.currentTimeMillis());
        CharSequence monthLabel = FinanceUi.monthLabel(this, month);
        binding.tvMonthlySectionMonth.setText(monthLabel);

        // Phần trên: Tổng ngân sách tháng hiện tại
        MonthlyBudget current = book.monthlyBudgetFor(month);
        if (current == null) {
            binding.tvTotalBudgetSummary.setText(R.string.home_amount_placeholder);
            binding.tvTotalBudgetPercent.setText(R.string.budget_status_unset);
            binding.tvTotalBudgetPercent.setBackgroundResource(R.drawable.bg_badge_neutral);
            binding.tvTotalBudgetPercent.setTextColor(getColor(R.color.text_secondary));
            binding.tvSummaryTapHint.setVisibility(View.GONE);
            binding.progressTotalBudget.setProgress(0);
            binding.progressTotalBudget.setIndicatorColor(getColor(R.color.color_brand_fg));
            binding.tvTotalBudgetStatus.setText(R.string.monthly_budget_empty_body);
            binding.tvTotalBudgetStatus.setTextColor(getColor(R.color.text_secondary));
            binding.cardCurrentMonthSummary.setClickable(false);
            binding.cardCurrentMonthSummary.setOnClickListener(null);
        } else {
            com.example.fintrack.app.finance.domain.BudgetUsage usage = book.monthlyUsage(current);
            long total = book.monthlyTotal(current);
            binding.tvTotalBudgetSummary.setText(FinanceUi.money(usage.spent) + " / " + FinanceUi.money(total));
            BudgetUi.applyUsageState(this, binding.tvTotalBudgetPercent, binding.tvTotalBudgetStatus,
                    binding.progressTotalBudget, usage);
            binding.tvSummaryTapHint.setVisibility(View.VISIBLE);
            binding.cardCurrentMonthSummary.setClickable(true);
            binding.cardCurrentMonthSummary.setOnClickListener(view -> startActivity(
                    new Intent(this, BudgetDetailActivity.class)
                            .putExtra(BudgetDetailActivity.EXTRA_MONTHLY_ID, current.id)));
        }

        // Phần dưới: Ngân sách theo từng danh mục của tháng hiện tại
        List<Budget> categoryItems = current == null ? Collections.emptyList() : book.categoryBudgets(current);
        categoryAdapter.update(book, categoryItems, current == null ? null : budget ->
                startActivity(new Intent(this, BudgetFormActivity.class)
                        .putExtra(BudgetDetailActivity.EXTRA_MONTHLY_ID, current.id)
                        .putExtra(BudgetFormActivity.EXTRA_ID, budget.id)));

        if (categoryItems.isEmpty()) {
            binding.tvCategorySectionCount.setVisibility(View.GONE);
        } else {
            binding.tvCategorySectionCount.setVisibility(View.VISIBLE);
            binding.tvCategorySectionCount.setText(getResources().getQuantityString(
                    R.plurals.monthly_budget_category_count, categoryItems.size(), categoryItems.size()));
        }

        boolean isEmpty = categoryItems.isEmpty();
        if (current == null) {
            binding.stateEmpty.tvStateTitle.setText(getString(R.string.monthly_budget_empty));
            binding.stateEmpty.tvStateBody.setText(getString(R.string.monthly_budget_empty_body));
            binding.stateEmpty.btnStatePrimary.setText(getString(R.string.monthly_budget_create_title));
        } else {
            binding.stateEmpty.tvStateTitle.setText(getString(R.string.monthly_budget_categories_title));
            binding.stateEmpty.tvStateBody.setText(getString(R.string.monthly_budget_categories_empty));
            binding.stateEmpty.btnStatePrimary.setText(getString(R.string.monthly_budget_add_category));
        }

        FinanceUi.visible(binding.stateEmpty.getRoot(), isEmpty);
        FinanceUi.visible(binding.rvBudgets, !isEmpty);
    }
}
