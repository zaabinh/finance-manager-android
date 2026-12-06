package com.example.fintrack.app.transaction.adapter;

import com.example.fintrack.app.finance.domain.Category;
import com.example.fintrack.app.finance.domain.FinanceBook;
import com.example.fintrack.app.finance.domain.Transaction;
import com.example.fintrack.app.finance.domain.TransactionType;
import com.example.fintrack.app.finance.domain.Wallet;

import android.content.Context;
import android.content.Intent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;
import com.example.fintrack.R;
import com.example.fintrack.app.finance.ui.FinanceUi;
import com.example.fintrack.app.transaction.ui.TransactionDetailActivity;
import com.example.fintrack.app.transaction.ui.TransactionFormActivity;
import com.example.fintrack.databinding.ItemTransactionBinding;
import com.example.fintrack.databinding.ViewSectionHeaderBinding;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.TimeZone;

/**
 * Adapter quản lý danh sách hiển thị các giao dịch theo nhóm ngày (Hôm nay / Hôm qua / dd/MM/yyyy) với DiffUtil.
 */
public final class TransactionAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final int VIEW_HEADER = 0;
    private static final int VIEW_ITEM = 1;

    private static final class Row {
        final String dayKey;
        final Transaction transaction;
        Row(String dayKey, Transaction transaction) {
            this.dayKey = dayKey;
            this.transaction = transaction;
        }
        boolean isHeader() { return transaction == null; }
    }

    private FinanceBook book;
    private List<Row> rows = new ArrayList<>();

    public TransactionAdapter(FinanceBook book, List<Transaction> transactions) {
        this.book = book;
        this.rows = buildRows(book, transactions);
    }

    /** Replaces rows via DiffUtil so paging and refreshes keep scroll position cleanly. */
    public void submit(FinanceBook nextBook, List<Transaction> transactions) {
        FinanceBook oldBook = this.book;
        List<Row> oldRows = this.rows;
        List<Row> nextRows = buildRows(nextBook, transactions);
        this.book = nextBook;
        this.rows = nextRows;
        DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override public int getOldListSize() { return oldRows.size(); }
            @Override public int getNewListSize() { return nextRows.size(); }
            @Override public boolean areItemsTheSame(int oldPos, int newPos) {
                Row a = oldRows.get(oldPos), b = nextRows.get(newPos);
                if (a.isHeader() != b.isHeader()) return false;
                if (a.isHeader()) return Objects.equals(a.dayKey, b.dayKey);
                return Objects.equals(a.transaction.id, b.transaction.id);
            }
            @Override public boolean areContentsTheSame(int oldPos, int newPos) {
                Row a = oldRows.get(oldPos), b = nextRows.get(newPos);
                if (a.isHeader()) return Objects.equals(a.dayKey, b.dayKey);
                Transaction txA = a.transaction, txB = b.transaction;
                if (txA.amount != txB.amount || txA.occurredAt != txB.occurredAt || txA.type != txB.type
                        || !Objects.equals(txA.payee, txB.payee)
                        || !Objects.equals(txA.categoryId, txB.categoryId)
                        || !Objects.equals(txA.walletId, txB.walletId)
                        || !Objects.equals(txA.destinationWalletId, txB.destinationWalletId)
                        || !Objects.equals(txA.status, txB.status)) {
                    return false;
                }
                if (oldBook == null || nextBook == null) return oldBook == nextBook;
                return Objects.equals(oldBook.timeZone(), nextBook.timeZone())
                        && Objects.equals(catName(oldBook, txA.categoryId), catName(nextBook, txB.categoryId))
                        && Objects.equals(walName(oldBook, txA.walletId), walName(nextBook, txB.walletId));
            }
        }).dispatchUpdatesTo(this);
    }

    private static String catName(FinanceBook b, String id) {
        Category c = b.category(id);
        return c == null ? null : c.name + ":" + c.iconKey + ":" + c.colorHex;
    }

    private static String walName(FinanceBook b, String id) {
        Wallet w = b.wallet(id);
        return w == null ? null : w.name;
    }

    private static List<Row> buildRows(FinanceBook book, List<Transaction> transactions) {
        List<Row> result = new ArrayList<>();
        if (transactions == null || transactions.isEmpty()) return result;
        TimeZone tz = TimeZone.getTimeZone(book == null ? "Asia/Ho_Chi_Minh" : book.timeZone());
        SimpleDateFormat dayFmt = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        dayFmt.setTimeZone(tz);
        String lastDay = null;
        for (Transaction tx : transactions) {
            String dayKey = dayFmt.format(new Date(tx.occurredAt));
            if (!dayKey.equals(lastDay)) {
                result.add(new Row(dayKey, null));
                lastDay = dayKey;
            }
            result.add(new Row(dayKey, tx));
        }
        return result;
    }

    private String formatDayHeader(Context context, String dayKey) {
        TimeZone tz = TimeZone.getTimeZone(book == null ? "Asia/Ho_Chi_Minh" : book.timeZone());
        SimpleDateFormat keyFmt = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        keyFmt.setTimeZone(tz);
        SimpleDateFormat displayFmt = new SimpleDateFormat("dd/MM/yyyy", Locale.ROOT);
        displayFmt.setTimeZone(tz);
        SimpleDateFormat shortFmt = new SimpleDateFormat("dd/MM", Locale.ROOT);
        shortFmt.setTimeZone(tz);
        try {
            Date date = keyFmt.parse(dayKey);
            if (date == null) return dayKey;
            Calendar now = Calendar.getInstance(tz);
            String todayKey = keyFmt.format(now.getTime());
            now.add(Calendar.DAY_OF_YEAR, -1);
            String yesterdayKey = keyFmt.format(now.getTime());
            if (dayKey.equals(todayKey)) {
                return context.getString(R.string.transaction_group_today, shortFmt.format(date));
            }
            if (dayKey.equals(yesterdayKey)) {
                return context.getString(R.string.transaction_group_yesterday, shortFmt.format(date));
            }
            return displayFmt.format(date);
        } catch (Exception e) {
            return dayKey;
        }
    }

    @Override
    public int getItemViewType(int position) {
        return rows.get(position).isHeader() ? VIEW_HEADER : VIEW_ITEM;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (type == VIEW_HEADER) {
            return new HeaderHolder(ViewSectionHeaderBinding.inflate(inflater, parent, false));
        }
        return new Holder(ItemTransactionBinding.inflate(inflater, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Row rowItem = rows.get(position);
        if (holder instanceof HeaderHolder) {
            HeaderHolder hh = (HeaderHolder) holder;
            hh.binding.tvSectionTitle.setText(formatDayHeader(hh.itemView.getContext(), rowItem.dayKey));
            hh.binding.tvSectionAction.setVisibility(View.GONE);
            return;
        }
        Holder itemHolder = (Holder) holder;
        Transaction item = rowItem.transaction;
        Category category = book.category(item.categoryId);
        Wallet wallet = book.wallet(item.walletId), destination = book.wallet(item.destinationWalletId);
        ItemTransactionBinding row = itemHolder.binding;
        row.tvTransactionTitle.setText(!item.payee.isEmpty() ? item.payee
                : category != null ? category.name : itemHolder.itemView.getContext().getString(R.string.transaction_type_transfer));
        row.tvTransactionMeta.setText((wallet == null ? "" : wallet.name)
                + (destination == null ? "" : " → " + destination.name) + " · " + FinanceUi.date(item.occurredAt, book.timeZone()));
        row.tvTransactionSign.setText(item.type == TransactionType.INCOME ? "+" : item.type == TransactionType.EXPENSE ? "−" : "");
        row.tvTransactionAmount.setText(FinanceUi.money(item.amount));
        int color = itemHolder.itemView.getContext().getColor(item.type == TransactionType.INCOME ? R.color.amount_income
                : item.type == TransactionType.EXPENSE ? R.color.amount_expense : R.color.amount_transfer);
        row.tvTransactionAmount.setTextColor(color);
        row.tvTransactionSign.setTextColor(color);
        ImageView icon = row.ivTransactionIcon;
        if (item.type == TransactionType.TRANSFER) {
            icon.setImageResource(R.drawable.ic_arrow_left_right);
            icon.setImageTintList(android.content.res.ColorStateList.valueOf(
                    itemHolder.itemView.getContext().getColor(R.color.text_secondary)));
        } else {
            com.example.fintrack.app.category.model.CategoryIcons.paint(icon, book.category(item.categoryId));
        }
        itemHolder.itemView.setOnClickListener(view -> view.getContext().startActivity(new Intent(view.getContext(), TransactionDetailActivity.class)
                .putExtra(TransactionFormActivity.EXTRA_ID, item.id)));
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    static final class HeaderHolder extends RecyclerView.ViewHolder {
        final ViewSectionHeaderBinding binding;
        HeaderHolder(ViewSectionHeaderBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final ItemTransactionBinding binding;

        Holder(ItemTransactionBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
