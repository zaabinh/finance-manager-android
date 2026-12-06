package com.example.fintrack.app.home.domain;

import com.example.fintrack.app.finance.domain.Budget;
import com.example.fintrack.app.finance.domain.BudgetUsage;
import com.example.fintrack.app.finance.domain.Category;
import com.example.fintrack.app.finance.domain.FinanceBook;
import com.example.fintrack.app.finance.domain.MonthlyBudget;
import com.example.fintrack.app.finance.domain.Transaction;
import com.example.fintrack.app.finance.domain.TransactionType;
import com.example.fintrack.app.finance.domain.Wallet;
import com.example.fintrack.app.home.remote.DashboardResponse;
import com.example.fintrack.app.transaction.remote.TransactionResponse;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** What Home renders, in integer VND. Plain Java: the server aggregate and the local ledger both map to this one shape. */
public final class HomeSummary {
    private static final int MAX_RECENT = 5;

    public static final class RecentItem {
        public final String id, walletName, categoryName, iconKey, colorHex;
        public final TransactionType type;
        public final long amountMinor, occurredAt;

        public RecentItem(String id, TransactionType type, long amountMinor, long occurredAt,
                          String walletName, String categoryName, String iconKey, String colorHex) {
            this.id = id;
            this.type = type;
            this.amountMinor = amountMinor;
            this.occurredAt = occurredAt;
            this.walletName = walletName == null ? "" : walletName;
            this.categoryName = categoryName == null ? "" : categoryName;
            this.iconKey = iconKey;
            this.colorHex = colorHex;
        }
    }

    public final long totalAssets, available, savings, budgetLimit, budgetSpent;
    public final int budgetPercent;
    public final boolean budgetExceeded;
    public final boolean hasMonthlyFlow;
    public final long monthlyIncome, monthlyExpense;
    public final int budgetWarningCount, budgetExceededCount;
    public final String timeZone;
    public final List<RecentItem> recentTransactions;

    public HomeSummary(long totalAssets, long available, long savings, long budgetLimit, long budgetSpent,
                       int budgetPercent, boolean budgetExceeded) {
        this(totalAssets, available, savings, budgetLimit, budgetSpent, budgetPercent, budgetExceeded,
                false, 0, 0, 0, 0, "Asia/Ho_Chi_Minh", Collections.emptyList());
    }

    public HomeSummary(long totalAssets, long available, long savings, long budgetLimit, long budgetSpent,
                       int budgetPercent, boolean budgetExceeded, boolean hasMonthlyFlow,
                       long monthlyIncome, long monthlyExpense, int budgetWarningCount, int budgetExceededCount,
                       String timeZone, List<RecentItem> recentTransactions) {
        this.totalAssets = totalAssets;
        this.available = available;
        this.savings = savings;
        this.budgetLimit = budgetLimit;
        this.budgetSpent = budgetSpent;
        this.budgetPercent = budgetPercent;
        this.budgetExceeded = budgetExceeded;
        this.hasMonthlyFlow = hasMonthlyFlow;
        this.monthlyIncome = monthlyIncome;
        this.monthlyExpense = monthlyExpense;
        this.budgetWarningCount = budgetWarningCount;
        this.budgetExceededCount = budgetExceededCount;
        this.timeZone = timeZone == null || timeZone.trim().isEmpty() ? "Asia/Ho_Chi_Minh" : timeZone;
        this.recentTransactions = recentTransactions == null
                ? Collections.emptyList()
                : Collections.unmodifiableList(new ArrayList<>(recentTransactions));
    }

    /** Server aggregates are authoritative and shown as sent; any category over its limit counts as exceeded. */
    public static HomeSummary fromDashboard(DashboardResponse body) {
        DashboardResponse.Budget budget = body.budget;
        boolean hasFlow = body.monthlyFlow != null;
        long income = hasFlow ? body.monthlyFlow.incomeMinor : 0;
        long expense = hasFlow ? body.monthlyFlow.expenseMinor : 0;
        List<RecentItem> recent = new ArrayList<>();
        if (body.recentTransactions != null) {
            for (DashboardResponse.RecentTransaction tx : body.recentTransactions) {
                if (tx == null || tx.transactionId == null) continue;
                TransactionType txType = TransactionType.EXPENSE;
                if ("INCOME".equals(tx.transactionType)) txType = TransactionType.INCOME;
                else if ("TRANSFER".equals(tx.transactionType)) txType = TransactionType.TRANSFER;
                long occurred = 0;
                if (tx.occurredAt != null) {
                    try { occurred = TransactionResponse.parseTimestamp(tx.occurredAt); }
                    catch (Exception ignored) { }
                }
                recent.add(new RecentItem(
                        tx.transactionId,
                        txType,
                        tx.amountMinor,
                        occurred,
                        tx.wallet != null ? tx.wallet.name : "",
                        tx.category != null ? tx.category.name : "",
                        tx.category != null ? tx.category.iconKey : null,
                        tx.category != null ? tx.category.colorHex : null
                ));
                if (recent.size() >= MAX_RECENT) break;
            }
        }
        return new HomeSummary(
                body.assets.totalMinor, body.assets.availableMinor, body.assets.savingsMinor,
                budget.limitMinor, budget.spentMinor, budget.progressPercent,
                "EXCEEDED".equals(budget.worstStatus) || (budget.limitMinor > 0 && budget.spentMinor >= budget.limitMinor),
                hasFlow, income, expense, budget.warningCount, budget.exceededCount,
                body.timeZone, recent);
    }

    /** Mock flavor: derived from the ledger; savings are excluded from available. Throws ArithmeticException on overflow. */
    public static HomeSummary fromBook(FinanceBook book, long nowMillis) {
        String month = book.monthAt(nowMillis);
        MonthlyBudget budget = book.monthlyBudgetFor(month);
        long total = book.assets(false), savings = book.assets(true);
        long spent = budget == null ? book.budgetSpent(month) : book.monthlySpent(budget);
        long limit = budget == null ? 0 : book.monthlyTotal(budget);
        int percent = limit <= 0 ? 0 : BigInteger.valueOf(spent).multiply(BigInteger.valueOf(100))
                .divide(BigInteger.valueOf(limit)).min(BigInteger.valueOf(100)).intValue();
        int warningCount = 0;
        int exceededCount = 0;
        if (budget != null) {
            for (Budget item : book.categoryBudgets(budget)) {
                BudgetUsage usage = book.usage(item);
                if (usage.exceeded) exceededCount++;
                else if (usage.warning) warningCount++;
            }
        }
        long monthIncome = book.total(TransactionType.INCOME, month);
        long monthExpense = book.total(TransactionType.EXPENSE, month);
        List<Transaction> posted = new ArrayList<>();
        for (Transaction tx : book.snapshot().transactions) {
            if ("POSTED".equals(tx.status) && tx.type != TransactionType.TRANSFER
                    && month.equals(book.monthAt(tx.occurredAt))) {
                posted.add(tx);
            }
        }
        posted.sort(Comparator.comparingLong((Transaction tx) -> tx.occurredAt).reversed());
        List<RecentItem> recent = new ArrayList<>();
        for (int i = 0; i < Math.min(MAX_RECENT, posted.size()); i++) {
            Transaction tx = posted.get(i);
            Wallet w = book.wallet(tx.walletId);
            Category c = book.category(tx.categoryId);
            recent.add(new RecentItem(
                    tx.id,
                    tx.type,
                    tx.amount,
                    tx.occurredAt,
                    w != null ? w.name : "",
                    c != null ? c.name : "",
                    c != null ? c.iconKey : null,
                    c != null ? c.colorHex : null
            ));
        }
        return new HomeSummary(
                total, Math.subtractExact(total, savings), savings, limit, spent, percent,
                limit > 0 && spent >= limit,
                true, monthIncome, monthExpense, warningCount, exceededCount,
                book.timeZone(), recent);
    }

    public boolean hasBudget() { return budgetLimit > 0; }

    /** Money left under the limit; negative when over. */
    public long budgetRemaining() { return Math.subtractExact(budgetLimit, budgetSpent); }
}
