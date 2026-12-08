package com.example.fintrack.app.budget.ui;

import com.example.fintrack.app.budget.domain.BudgetFormValidator;
import com.example.fintrack.app.finance.domain.Budget;
import com.example.fintrack.app.finance.domain.FinanceBook;
import com.example.fintrack.app.finance.domain.MonthlyBudget;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;
import com.example.fintrack.R;
import com.example.fintrack.app.finance.data.FinanceAction;
import com.example.fintrack.app.finance.ui.FinanceActivity;
import com.example.fintrack.app.finance.ui.FinanceUi;
import com.example.fintrack.app.finance.ui.FinanceViewModel;
import com.example.fintrack.databinding.ActivityBudgetFormBinding;
import com.google.android.material.chip.ChipGroup;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Form Ngân sách danh mục: thêm hoặc sửa hạn mức của một danh mục trong một ngân sách tháng.
 * Tháng cố định theo ngân sách tháng cha; mỗi danh mục chỉ xuất hiện một lần trong tháng.
 */
public final class BudgetFormActivity extends FinanceActivity {
    private static final String STATE_INITIALIZED = "initialized", STATE_ID = "id", STATE_CATEGORY = "category",
            STATE_MONTH = "month";

    @Override protected com.example.fintrack.app.finance.data.FinanceRepository.Scope readScope() {
        return com.example.fintrack.app.finance.data.FinanceRepository.Scope.BUDGETS;
    }

    /** The server snapshot is the parent monthly budget with its category budgets. */
    @Override protected String detailId() { return getIntent().getStringExtra(BudgetDetailActivity.EXTRA_MONTHLY_ID); }

    public static final String EXTRA_ID = "budget_id";
    private ActivityBudgetFormBinding binding;
    // view_budget_shortfall is included without an android:id, so ViewBinding does not expose it.
    private View shortfallPanel;
    private String id, monthlyId, category, month;
    private boolean editing, initialized;

    @Override
    protected View contentView() {
        binding = ActivityBudgetFormBinding.inflate(getLayoutInflater());
        shortfallPanel = binding.getRoot().findViewById(R.id.panelShortfall);
        return binding.getRoot();
    }

    @Override
    protected void bind(Bundle saved) {
        binding.toolbarBudgetForm.setNavigationOnClickListener(view -> finish());
        com.example.fintrack.app.core.ui.MoneyInput.attach(binding.amountInputBudget.etAmount,
                binding.getRoot().<ChipGroup>findViewById(R.id.chipGroupAmountSuggestions));
        editing = getIntent().hasExtra(EXTRA_ID);
        monthlyId = getIntent().getStringExtra(BudgetDetailActivity.EXTRA_MONTHLY_ID);
        if (monthlyId == null && !editing) {
            // A category budget cannot exist without its monthly budget: start from "Tạo ngân sách tháng".
            startActivity(new Intent(this, MonthlyBudgetFormActivity.class)); finish(); return;
        }
        id = editing ? getIntent().getStringExtra(EXTRA_ID) : UUID.randomUUID().toString();
        if (saved != null) { initialized = saved.getBoolean(STATE_INITIALIZED); id = saved.getString(STATE_ID); category = saved.getString(STATE_CATEGORY); month = saved.getString(STATE_MONTH); }

        binding.toolbarBudgetForm.setTitle(editing ? R.string.budget_edit_title : R.string.budget_add_title);
        binding.amountInputBudget.tvAmountLabel.setText(getString(R.string.budget_limit_label)); binding.amountInputBudget.tvAmountSign.setVisibility(View.GONE);
        binding.btnSaveBudget.setText(getString(editing ? R.string.btn_save_changes : R.string.btn_create_budget));

        if (!editing) {
            binding.fieldBudgetCategory.setOnClickListener(view -> BudgetUi.pickExpenseCategory(this, book, usedCategories(),
                    value -> {
                        category = value;
                        BudgetUi.hideShortfall(shortfallPanel);
                        clearCategoryError();
                        render();
                    }));
        } else {
            binding.fieldBudgetCategory.setClickable(false);
            binding.fieldBudgetCategory.setAlpha(0.75f);
        }
        // The month belongs to the parent monthly budget and is not editable here.
        binding.fieldBudgetPeriod.setClickable(false);
        binding.btnSaveBudget.setOnClickListener(view -> save());
    }

    private void clearCategoryError() {
        binding.feedbackBudgetError.setVisibility(View.GONE);
        binding.fieldBudgetCategory.setBackgroundResource(R.drawable.bg_field_selector);
        binding.tvBudgetCatLabel.setTextColor(getColor(R.color.text_secondary));
    }

    private void showCategoryError(int messageRes) {
        binding.tvBudgetErrorMessage.setText(messageRes);
        binding.feedbackBudgetError.setVisibility(View.VISIBLE);
        binding.fieldBudgetCategory.setBackgroundResource(R.drawable.bg_field_selector_error);
        binding.tvBudgetCatLabel.setTextColor(getColor(R.color.status_error));
        binding.fieldBudgetCategory.requestFocus();
        binding.feedbackBudgetError.announceForAccessibility(getString(messageRes));
    }

    /** Categories already budgeted in this month, except the one being edited. */
    private Set<String> usedCategories() {
        Set<String> used = new HashSet<>();
        MonthlyBudget monthly = book == null ? null : book.monthlyBudget(monthlyId);
        if (monthly != null) for (Budget item : book.categoryBudgets(monthly)) if (!item.id.equals(id)) used.add(item.categoryId);
        return used;
    }

    @Override
    protected void render() {
        if (book == null) return;
        if (monthlyId == null && editing) {
            Budget target = book.budget(id);
            if (target != null) monthlyId = target.monthlyBudgetId;
        }
        MonthlyBudget monthly = monthlyId == null ? null : book.monthlyBudget(monthlyId);
        if (monthly == null || monthly.archivedAt != null) {
            if (!model.saveLoading()) { Toast.makeText(this, R.string.finance_not_found, Toast.LENGTH_LONG).show(); finish(); }
            return;
        }
        if (!initialized) {
            month = monthly.month;
            if (editing) {
                Budget value = book.budget(id);
                if (value == null || value.archivedAt != null) { Toast.makeText(this, R.string.finance_not_found, Toast.LENGTH_LONG).show(); finish(); return; }
                category = value.categoryId; binding.amountInputBudget.etAmount.setText(Long.toString(value.limit));
            }
            initialized = true;
        }
        binding.tvBudgetCatValue.setText(book.category(category) == null ? getString(R.string.transaction_category_placeholder) : book.category(category).name);
        binding.tvBudgetPeriodValue.setText(FinanceUi.monthLabel(this, month));
    }

    /** Xử lý kiểm tra dữ liệu và lưu ngân sách danh mục */
    private void save() {
        if (book == null || model.saveLoading() || month == null) return;

        clearCategoryError();
        BudgetFormValidator.Result result = BudgetFormValidator.category(id, monthlyId, category, month, usedCategories(),
                binding.amountInputBudget.etAmount.getText().toString());
        if (!result.valid()) {
            switch (result.error) {
                case MISSING_CATEGORY:
                    showCategoryError(R.string.error_required_category);
                    break;
                case DUPLICATE_CATEGORY:
                    showCategoryError(R.string.error_duplicate_budget);
                    break;
                default:
                    binding.amountInputBudget.tvAmountError.setText(getString(R.string.finance_amount_error));
                    binding.amountInputBudget.tvAmountError.setVisibility(View.VISIBLE);
                    binding.amountInputBudget.etAmount.requestFocus();
            }
            return;
        }
        binding.amountInputBudget.tvAmountError.setVisibility(View.GONE);
        BudgetUi.hideShortfall(shortfallPanel);
        model.change(FinanceAction.budget(result.budget, editing), true);
    }

    @Override
    protected CharSequence failure(FinanceViewModel.Command command) {
        CharSequence text = BudgetUi.failure(this, book, command, shortfallPanel);
        boolean shortfall = command.failure != null && FinanceBook.BUDGET_EXCEEDS_AVAILABLE_BALANCE.equals(command.failure.code);
        return text != null || shortfall ? text : super.failure(command);
    }

    @Override
    protected void loading(boolean loading) { FinanceUi.progress(binding.btnSaveBudget, loading); }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out); out.putString(STATE_ID, id); out.putString(STATE_CATEGORY, category); out.putString(STATE_MONTH, month); out.putBoolean(STATE_INITIALIZED, initialized);
    }
}
