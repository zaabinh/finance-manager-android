package com.example.fintrack.app.budget.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.fintrack.R;
import com.example.fintrack.app.budget.adapter.BudgetAdapter;
import com.example.fintrack.app.finance.data.FinanceRepository;
import com.example.fintrack.app.finance.domain.Budget;
import com.example.fintrack.app.finance.domain.BudgetUsage;
import com.example.fintrack.app.finance.domain.MonthlyBudget;
import com.example.fintrack.app.finance.ui.FinanceFragment;
import com.example.fintrack.app.finance.ui.FinanceUi;
import com.example.fintrack.app.main.ui.MainActivity;
import com.example.fintrack.app.transaction.ui.TransactionListActivity;
import com.example.fintrack.databinding.ActivityBudgetListBinding;

import java.util.Collections;
import java.util.List;

public final class BudgetListFragment extends FinanceFragment {
    private static final String STATE_TARGET_MONTH = "targetMonth";
    private ActivityBudgetListBinding binding;
    private BudgetAdapter categoryAdapter;
    private String targetMonth;

    @Override
    protected FinanceRepository.Scope readScope() {
        return FinanceRepository.Scope.BUDGETS;
    }

    @Override
    protected View contentView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container) {
        binding = ActivityBudgetListBinding.inflate(inflater, container, false);
        if (getActivity() instanceof MainActivity) {
            MainActivity.stripEmbeddedBottomNav(binding.getRoot());
        }
        return binding.getRoot();
    }

    @Override
    protected void bind(@Nullable Bundle saved) {
        if (!(getActivity() instanceof MainActivity)) {
            FinanceUi.navigation(requireActivity(), R.id.navBudget);
        }
        Bundle args = getArguments();
        String requested = args != null ? args.getString(BudgetListActivity.EXTRA_MONTH)
                : requireActivity().getIntent().getStringExtra(BudgetListActivity.EXTRA_MONTH);
        if (requested != null && requested.matches("[0-9]{4}-(0[1-9]|1[0-2])")
                && requested.compareTo("0001-01") >= 0 && requested.compareTo("9998-12") <= 0) {
            targetMonth = requested;
        }
        if (saved != null) {
            targetMonth = saved.getString(STATE_TARGET_MONTH, targetMonth);
        }
        categoryAdapter = new BudgetAdapter(null, null, null);
        binding.rvBudgets.setAdapter(categoryAdapter);
        binding.btnAddBudgetHeader.setOnClickListener(view -> add());
        binding.stateEmpty.btnStatePrimary.setOnClickListener(view -> add());
        binding.tvMonthlySectionMonth.setOnClickListener(view -> {
            String currentMonth = targetMonth != null ? targetMonth
                    : book != null ? book.monthAt(System.currentTimeMillis())
                    : com.example.fintrack.app.finance.domain.FinanceBook.month(System.currentTimeMillis());
            FinanceUi.month((androidx.appcompat.app.AppCompatActivity) requireActivity(), currentMonth, chosen -> {
                targetMonth = chosen;
                render();
            });
        });
    }

    private void add() {
        if (book != null) {
            String month = targetMonth != null ? targetMonth : book.monthAt(System.currentTimeMillis());
            MonthlyBudget current = book.monthlyBudgetFor(month);
            if (current != null) {
                startActivity(new Intent(requireContext(), BudgetFormActivity.class)
                        .putExtra(BudgetDetailActivity.EXTRA_MONTHLY_ID, current.id));
                return;
            }
        }
        Intent intent = new Intent(requireContext(), MonthlyBudgetFormActivity.class);
        if (targetMonth != null) intent.putExtra(TransactionListActivity.EXTRA_MONTH, targetMonth);
        startActivity(intent);
    }

    @Override
    protected void loading(boolean loading) {
        if (binding == null) return;
        FinanceUi.visible(binding.stateLoadingList.getRoot(), loading && book == null);
    }

    @Override
    protected void render() {
        if (book == null || binding == null) return;
        String month = targetMonth != null ? targetMonth : book.monthAt(System.currentTimeMillis());
        CharSequence monthLabel = FinanceUi.monthLabel(requireContext(), month);
        binding.tvMonthlySectionMonth.setText(monthLabel);

        MonthlyBudget current = book.monthlyBudgetFor(month);
        if (current == null) {
            binding.tvTotalBudgetSummary.setText(R.string.home_amount_placeholder);
            binding.tvTotalBudgetPercent.setText(R.string.budget_status_unset);
            binding.tvTotalBudgetPercent.setBackgroundResource(R.drawable.bg_badge_neutral);
            binding.tvTotalBudgetPercent.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary));
            binding.tvSummaryTapHint.setVisibility(View.GONE);
            binding.progressTotalBudget.setProgress(0);
            binding.progressTotalBudget.setIndicatorColor(ContextCompat.getColor(requireContext(), R.color.color_brand_fg));
            binding.tvTotalBudgetStatus.setText(R.string.monthly_budget_empty_body);
            binding.tvTotalBudgetStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary));
            binding.cardCurrentMonthSummary.setClickable(false);
            binding.cardCurrentMonthSummary.setOnClickListener(null);
        } else {
            BudgetUsage usage = book.monthlyUsage(current);
            long total = book.monthlyTotal(current);
            binding.tvTotalBudgetSummary.setText(FinanceUi.money(usage.spent) + " / " + FinanceUi.money(total));
            BudgetUi.applyUsageState(requireContext(), binding.tvTotalBudgetPercent, binding.tvTotalBudgetStatus,
                    binding.progressTotalBudget, usage);
            binding.tvSummaryTapHint.setVisibility(View.VISIBLE);
            binding.cardCurrentMonthSummary.setClickable(true);
            binding.cardCurrentMonthSummary.setOnClickListener(view -> startActivity(
                    new Intent(requireContext(), BudgetDetailActivity.class)
                            .putExtra(BudgetDetailActivity.EXTRA_MONTHLY_ID, current.id)));
        }

        List<Budget> categoryItems = current == null ? Collections.emptyList() : book.categoryBudgets(current);
        categoryAdapter.update(book, categoryItems, current == null ? null : budget ->
                startActivity(new Intent(requireContext(), BudgetFormActivity.class)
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

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (targetMonth != null) outState.putString(STATE_TARGET_MONTH, targetMonth);
    }

    @Override
    public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }
}
