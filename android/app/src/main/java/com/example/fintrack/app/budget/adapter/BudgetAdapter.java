package com.example.fintrack.app.budget.adapter;

import com.example.fintrack.app.finance.domain.Budget;
import com.example.fintrack.app.finance.domain.BudgetUsage;
import com.example.fintrack.app.finance.domain.Category;
import com.example.fintrack.app.finance.domain.FinanceBook;

import android.view.LayoutInflater;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;
import com.example.fintrack.R;
import com.example.fintrack.app.budget.ui.BudgetUi;
import com.example.fintrack.app.finance.ui.FinanceUi;
import com.example.fintrack.databinding.ItemBudgetBinding;
import java.util.List;
import java.util.Objects;

/**
 * Adapter quản lý danh sách hiển thị các khoản ngân sách (Budget) trong RecyclerView.
 */
public final class BudgetAdapter extends RecyclerView.Adapter<BudgetAdapter.Holder> {

    private FinanceBook book;
    private final java.util.List<Budget> budgets = new java.util.ArrayList<>();
    private java.util.function.Consumer<Budget> onClick;

    // Constructor nhận dữ liệu sổ tài chính và danh sách ngân sách danh mục (thuộc một ngân sách tháng)
    public BudgetAdapter(FinanceBook book, List<Budget> budgets, java.util.function.Consumer<Budget> onClick) {
        this.book = book;
        if (budgets != null) this.budgets.addAll(budgets);
        this.onClick = onClick;
    }

    public void update(FinanceBook nextBook, List<Budget> nextBudgets, java.util.function.Consumer<Budget> onClick) {
        FinanceBook oldBook = this.book;
        List<Budget> oldList = new java.util.ArrayList<>(this.budgets);
        List<Budget> nextList = nextBudgets == null ? java.util.Collections.emptyList() : nextBudgets;
        this.book = nextBook;
        this.onClick = onClick;
        DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override public int getOldListSize() { return oldList.size(); }
            @Override public int getNewListSize() { return nextList.size(); }
            @Override public boolean areItemsTheSame(int oldPos, int newPos) {
                return Objects.equals(oldList.get(oldPos).id, nextList.get(newPos).id);
            }
            @Override public boolean areContentsTheSame(int oldPos, int newPos) {
                Budget a = oldList.get(oldPos), b = nextList.get(newPos);
                if (a.limit != b.limit || !Objects.equals(a.categoryId, b.categoryId)
                        || !Objects.equals(a.month, b.month) || !Objects.equals(a.archivedAt, b.archivedAt)) {
                    return false;
                }
                if (oldBook == null || nextBook == null) return oldBook == nextBook;
                BudgetUsage uA = oldBook.usage(a), uB = nextBook.usage(b);
                return uA.spent == uB.spent && uA.percentage == uB.percentage;
            }
        });
        this.budgets.clear();
        this.budgets.addAll(nextList);
        diff.dispatchUpdatesTo(this);
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        // Khởi tạo layout từng item ngân sách từ file XML
        return new Holder(ItemBudgetBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        // Lấy thông tin ngân sách và tính toán mức độ sử dụng tại vị trí hiện tại
        Budget budget = budgets.get(position);
        BudgetUsage usage = book.usage(budget);

        // Hiển thị tên danh mục và khoảng thời gian của ngân sách
        Category category = book.category(budget.categoryId);
        ItemBudgetBinding row = holder.binding;
        row.tvBudgetCategoryName.setText(category == null
                ? holder.itemView.getContext().getString(R.string.transaction_category_placeholder) : category.name);
        row.tvBudgetPeriod.setText(holder.itemView.getContext().getString(
                R.string.budget_type_category_meta, FinanceUi.monthLabel(holder.itemView.getContext(), budget.month)));

        // Hiển thị số tiền đã chi tiêu so với hạn mức tổng
        row.tvBudgetSpent.setText(FinanceUi.money(usage.spent));
        row.tvBudgetLimit.setText("/ " + FinanceUi.money(budget.limit));

        // Hiển thị phần trăm, trạng thái và màu sắc thanh tiến trình
        BudgetUi.applyUsageState(holder.itemView.getContext(), row.tvBudgetPercentage, row.tvBudgetStatus, row.progressBudget, usage);

        // Icon và màu người dùng đã chọn cho danh mục
        com.example.fintrack.app.category.model.CategoryIcons.paint(row.ivBudgetCategoryIcon, category);

        // Bấm vào một ngân sách danh mục: màn hình cha quyết định (sửa hạn mức / xóa)
        row.ivBudgetChevron.setVisibility(onClick != null ? android.view.View.VISIBLE : android.view.View.GONE);
        holder.itemView.setOnClickListener(onClick == null ? null : view -> onClick.accept(budget));
        holder.itemView.setClickable(onClick != null);
    }

    @Override
    public int getItemCount() {
        return budgets.size();
    }

    /**
     * ViewHolder lưu giữ các View thành phần của một item trong danh sách
     */
    static final class Holder extends RecyclerView.ViewHolder {
        final ItemBudgetBinding binding;

        Holder(ItemBudgetBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
