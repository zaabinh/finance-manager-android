package com.example.fintrack.app.budget.adapter;

import com.example.fintrack.app.finance.domain.BudgetUsage;
import com.example.fintrack.app.finance.domain.FinanceBook;
import com.example.fintrack.app.finance.domain.MonthlyBudget;

import android.content.Context;
import android.content.Intent;
import android.view.LayoutInflater;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.example.fintrack.R;
import com.example.fintrack.app.budget.ui.BudgetDetailActivity;
import com.example.fintrack.app.budget.ui.BudgetUi;
import com.example.fintrack.app.finance.ui.FinanceUi;
import com.example.fintrack.databinding.ItemBudgetBinding;
import java.util.List;

/** Danh sách ngân sách tháng: tháng, tổng (dẫn xuất), đã chi, còn lại và tiến độ. Dùng lại layout item_budget. */
public final class MonthlyBudgetAdapter extends RecyclerView.Adapter<MonthlyBudgetAdapter.Holder> {
    private FinanceBook book;
    private final java.util.List<MonthlyBudget> items = new java.util.ArrayList<>();

    public MonthlyBudgetAdapter(FinanceBook book, List<MonthlyBudget> items) {
        this.book = book;
        if (items != null) this.items.addAll(items);
    }

    public void update(FinanceBook book, List<MonthlyBudget> nextItems) {
        final FinanceBook oldBook = this.book;
        final List<MonthlyBudget> oldList = new java.util.ArrayList<>(this.items);
        final List<MonthlyBudget> newList = nextItems != null ? new java.util.ArrayList<>(nextItems) : new java.util.ArrayList<>();
        androidx.recyclerview.widget.DiffUtil.DiffResult diff = androidx.recyclerview.widget.DiffUtil.calculateDiff(
                new androidx.recyclerview.widget.DiffUtil.Callback() {
                    @Override public int getOldListSize() { return oldList.size(); }
                    @Override public int getNewListSize() { return newList.size(); }
                    @Override public boolean areItemsTheSame(int oldPos, int newPos) {
                        return java.util.Objects.equals(oldList.get(oldPos).id, newList.get(newPos).id);
                    }
                    @Override public boolean areContentsTheSame(int oldPos, int newPos) {
                        if (oldBook == null || book == null) return false;
                        MonthlyBudget o = oldList.get(oldPos);
                        MonthlyBudget n = newList.get(newPos);
                        BudgetUsage ou = oldBook.monthlyUsage(o);
                        BudgetUsage nu = book.monthlyUsage(n);
                        return java.util.Objects.equals(o.month, n.month)
                                && ou.spent == nu.spent
                                && oldBook.monthlyTotal(o) == book.monthlyTotal(n)
                                && oldBook.categoryBudgets(o).size() == book.categoryBudgets(n).size()
                                && o.warningThresholdPercent == n.warningThresholdPercent;
                    }
                });
        this.book = book;
        this.items.clear();
        this.items.addAll(newList);
        diff.dispatchUpdatesTo(this);
    }

    @NonNull @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        return new Holder(ItemBudgetBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        MonthlyBudget monthly = items.get(position);
        Context context = holder.itemView.getContext();
        BudgetUsage usage = book.monthlyUsage(monthly);
        long total = book.monthlyTotal(monthly);
        int count = book.categoryBudgets(monthly).size();

        ItemBudgetBinding row = holder.binding;
        row.tvBudgetCategoryName.setText(FinanceUi.monthLabel(context, monthly.month));
        String countText = context.getResources().getQuantityString(R.plurals.monthly_budget_category_count, count, count);
        row.tvBudgetPeriod.setText(context.getString(R.string.budget_type_monthly_meta, countText));
        row.tvBudgetSpent.setText(FinanceUi.money(usage.spent));
        row.tvBudgetLimit.setText("/ " + FinanceUi.money(total));
        BudgetUi.applyUsageState(context, row.tvBudgetPercentage, row.tvBudgetStatus, row.progressBudget, usage);
        row.flBudgetIconContainer.setBackgroundTintList(android.content.res.ColorStateList.valueOf(context.getColor(R.color.bg_brand_subtle)));
        row.ivBudgetCategoryIcon.setImageResource(R.drawable.ic_calendar);
        androidx.core.widget.ImageViewCompat.setImageTintList(row.ivBudgetCategoryIcon,
                android.content.res.ColorStateList.valueOf(context.getColor(R.color.color_brand_fg)));
        row.ivBudgetChevron.setVisibility(android.view.View.VISIBLE);
        holder.itemView.setOnClickListener(view -> view.getContext().startActivity(new Intent(view.getContext(), BudgetDetailActivity.class)
                .putExtra(BudgetDetailActivity.EXTRA_MONTHLY_ID, monthly.id)));
    }

    @Override public int getItemCount() { return items.size(); }

    static final class Holder extends RecyclerView.ViewHolder {
        final ItemBudgetBinding binding;
        Holder(ItemBudgetBinding binding) { super(binding.getRoot()); this.binding = binding; }
    }
}
