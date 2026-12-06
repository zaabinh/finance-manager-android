package com.example.fintrack.app.analytics.domain;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.fintrack.app.analytics.model.AnalyticsData;
import com.example.fintrack.app.finance.domain.Budget;
import com.example.fintrack.app.finance.domain.Category;
import com.example.fintrack.app.finance.domain.FinanceBook;
import com.example.fintrack.app.finance.domain.FinanceSnapshot;
import com.example.fintrack.app.finance.domain.MonthlyBudget;
import com.example.fintrack.app.finance.domain.Transaction;
import com.example.fintrack.app.finance.domain.TransactionType;
import com.example.fintrack.app.finance.domain.Wallet;
import com.example.fintrack.app.finance.domain.WalletType;

import org.junit.Test;

import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.TimeZone;

public class AnalyticsAggregatorTest {

    private static final AnalyticsAggregator.Labels LABELS = new AnalyticsAggregator.Labels() {
        @Override public String monthDisplay(String yyyyMm) { return yyyyMm; }
        @Override public String otherCategoryName() { return "Khác"; }
        @Override public String overviewSurplusNote() { return "surplus"; }
        @Override public String overviewDeficitNote() { return "deficit"; }
        @Override public String overviewBalancedNote() { return "balanced"; }
        @Override public String overviewZeroExpenseNote() { return "zero_expense"; }
        @Override public String noExpenseInMonth() { return "no_expense"; }
        @Override public String budgetCategoryMonthlyFallback(String m) { return m; }
        @Override public String budgetRemainingExceeded(String amt) { return "over:" + amt; }
        @Override public String budgetUnsetLabel() { return "unset"; }
        @Override public String budgetUnsetNote() { return "unset_note"; }
        @Override public String budgetExceededNote(String c, int p) { return c + ":" + p; }
        @Override public String budgetWarningNote(String c, int p) { return c + ":" + p; }
        @Override public String budgetHealthyNote(String c, int p) { return c + ":" + p; }
        @Override public String tipBudgetExceeded(String c, int p) { return "tip:" + c; }
        @Override public String tipBudgetHealthy(String c, int p) { return "tip_ok:" + c; }
        @Override public String tipCreateBudget(String c, int p) { return "tip_new:" + c; }
        @Override public String tipRecordMore() { return "tip_more"; }
        @Override public String tipPartialData() { return "tip_partial"; }
        @Override public String tipActionReviewCategory(String c) { return "review:" + c; }
        @Override public String tipActionViewBudgets() { return "budgets"; }
        @Override public String tipActionCreateBudget() { return "create_budget"; }
        @Override public String tipActionViewHistory() { return "history"; }
    };

    private static long utcDayMillis(int year, int month1Based, int day) {
        Calendar cal = Calendar.getInstance(TimeZone.getTimeZone("Asia/Ho_Chi_Minh"));
        cal.clear();
        cal.set(year, month1Based - 1, day, 12, 0, 0);
        return cal.getTimeInMillis();
    }

    @Test
    public void aggregatesMonthlyFlowWeeklySharesAndWorstBudgetExcludingTransfersAndVoided() {
        FinanceSnapshot.Builder builder = new FinanceSnapshot.Builder();
        builder.timeZone = "Asia/Ho_Chi_Minh";
        builder.serverSnapshot = true;
        builder.wallets.add(new Wallet("w1", "Tiền mặt", 10_000_000L, WalletType.CASH, null, true, 0, 10_000_000L));
        builder.wallets.add(new Wallet("w2", "Ngân hàng", 20_000_000L, WalletType.BANK, null, true, 1, 20_000_000L));
        builder.categories.add(new Category("food", "Ăn uống", TransactionType.EXPENSE, null, "coffee", "#B73E36", 0));
        builder.categories.add(new Category("shop", "Mua sắm", TransactionType.EXPENSE, null, "shopping_bag", "#2E68B5", 1));
        builder.categories.add(new Category("sal", "Lương", TransactionType.INCOME, null, "briefcase", "#287B47", 0));
        MonthlyBudget mb = new MonthlyBudget("mb1", "2026-10", null, 2_000_000L, 1_500_000L, 80);
        builder.monthlyBudgets.add(mb);
        builder.budgets.add(new Budget("b1", "food", "2026-10", 1_000_000L, 1_200_000L, 80, null, "mb1"));
        builder.budgets.add(new Budget("b2", "shop", "2026-10", 1_000_000L, 300_000L, 80, null, "mb1"));
        FinanceBook book = new FinanceBook(builder);

        List<Transaction> txs = Arrays.asList(
                new Transaction("t1", TransactionType.INCOME, 5_000_000L, "sal", "w2", null, utcDayMillis(2026, 10, 2), "Salary", ""),
                new Transaction("t2", TransactionType.EXPENSE, 1_200_000L, "food", "w1", null, utcDayMillis(2026, 10, 16), "Lunch", ""),
                new Transaction("t3", TransactionType.EXPENSE, 300_000L, "shop", "w1", null, utcDayMillis(2026, 10, 4), "Book", ""),
                // Must be ignored (transfer & voided)
                new Transaction("t4", TransactionType.TRANSFER, 2_000_000L, null, "w2", "w1", utcDayMillis(2026, 10, 10), "Topup", ""),
                new Transaction("t5", TransactionType.EXPENSE, 9_000_000L, "food", "w1", null, utcDayMillis(2026, 10, 25), "Void", "", "VOIDED", "2026-10-25T12:00:00Z", null)
        );

        AnalyticsData data = AnalyticsAggregator.build(book, txs, "2026-10", false, LABELS);

        assertTrue(data.isHasData());
        assertTrue(data.isHasBudgetData());
        assertEquals("+3.500.000 đ", data.getNetDifference());
        assertEquals("5.000.000 đ", data.getTotalIncome());
        assertEquals("1.500.000 đ", data.getTotalExpense());
        assertEquals("surplus", data.getOverviewNote());

        assertEquals(2, data.getCategoryBreakdown().size());
        assertEquals("Ăn uống", data.getCategoryBreakdown().get(0).getName());
        assertEquals(80, data.getCategoryBreakdown().get(0).getPercentage());

        // Week 1 = day 4 (300k = 20%), Week 3 = day 16 (1.2M = 80%)
        assertArrayEquals(new int[]{20, 0, 80, 0}, data.getWeeklyShares());
        assertEquals(3, data.getPeakWeekNumber());
        assertEquals("1.200.000 đ", data.getPeakWeekAmount());
        assertEquals(80, data.getPeakWeekSharePercentage());

        assertEquals("Ăn uống", data.getBudgetCategoryName());
        assertEquals(120, data.getBudgetUsedPercentage());
        assertTrue(data.isBudgetExceeded());
        assertEquals("over:200.000 đ", data.getBudgetRemainingFormatted());
        assertEquals("mb1", data.getBudgetActionMonthlyId());
    }

    @Test
    public void emptyMonthMarksHasDataFalseAndZeroesWeeklyShares() {
        FinanceBook book = new FinanceBook(FinanceBook.empty());
        AnalyticsData data = AnalyticsAggregator.build(book, Collections.emptyList(), "2026-10", false, LABELS);

        assertFalse(data.isHasData());
        assertFalse(data.isHasBudgetData());
        assertArrayEquals(new int[]{0, 0, 0, 0}, data.getWeeklyShares());
        assertEquals(0, data.getCategoryBreakdown().size());
        assertEquals("unset", data.getBudgetCategoryName());
    }

    @Test
    public void partialDataDoesNotGenerateBudgetOrTopCategoryTip() {
        FinanceSnapshot.Builder builder = new FinanceSnapshot.Builder();
        builder.timeZone = "Asia/Ho_Chi_Minh";
        builder.categories.add(new Category("food", "Ăn uống", TransactionType.EXPENSE, null, "coffee", "#B73E36", 0));
        FinanceBook book = new FinanceBook(builder);
        List<Transaction> txs = Collections.singletonList(
                new Transaction("t1", TransactionType.EXPENSE, 500_000L, "food", "w1", null, utcDayMillis(2026, 10, 5), "Lunch", "")
        );

        AnalyticsData data = AnalyticsAggregator.build(book, txs, "2026-10", true, LABELS);

        assertTrue(data.isPartialData());
        assertEquals("tip_partial", data.getTipMessage());
        assertEquals("history", data.getTipSuggestionAction());
    }
}
