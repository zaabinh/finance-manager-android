package com.example.fintrack.app.analytics.domain;

import com.example.fintrack.R;
import com.example.fintrack.app.analytics.model.AnalyticsCategoryItem;
import com.example.fintrack.app.analytics.model.AnalyticsData;
import com.example.fintrack.app.category.model.CategoryIcons;
import com.example.fintrack.app.finance.domain.Budget;
import com.example.fintrack.app.finance.domain.BudgetUsage;
import com.example.fintrack.app.finance.domain.Category;
import com.example.fintrack.app.finance.domain.FinanceBook;
import com.example.fintrack.app.finance.domain.MonthlyBudget;
import com.example.fintrack.app.finance.domain.Transaction;
import com.example.fintrack.app.finance.domain.TransactionType;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * Pure domain aggregator computing monthly analytics stories from real transactions and budgets.
 * Transfers and VOIDED transactions are excluded from income/expense aggregates.
 */
public final class AnalyticsAggregator {

    private static final String OTHER_CATEGORY_KEY = "_other";

    public interface Labels {
        String monthDisplay(String yyyyMm);
        String otherCategoryName();
        String overviewSurplusNote();
        String overviewDeficitNote();
        String overviewBalancedNote();
        String overviewZeroExpenseNote();
        String noExpenseInMonth();
        String budgetCategoryMonthlyFallback(String monthLabel);
        String budgetRemainingExceeded(String overAmountFormatted);
        String budgetUnsetLabel();
        String budgetUnsetNote();
        String budgetExceededNote(String categoryName, int percent);
        String budgetWarningNote(String categoryName, int percent);
        String budgetHealthyNote(String categoryName, int percent);
        String tipBudgetExceeded(String categoryName, int percent);
        String tipBudgetHealthy(String topCategoryName, int topPercent);
        String tipCreateBudget(String topCategoryName, int topPercent);
        String tipRecordMore();
        String tipPartialData();
        String tipActionReviewCategory(String categoryName);
        String tipActionViewBudgets();
        String tipActionCreateBudget();
        String tipActionViewHistory();
    }

    private AnalyticsAggregator() { }

    public static AnalyticsData build(FinanceBook book, List<Transaction> monthTransactions,
                                      String yyyyMm, boolean partialData, Labels labels) {
        FinanceBook.validateMonth(yyyyMm);
        String monthLabel = labels.monthDisplay(yyyyMm);
        TimeZone zone = TimeZone.getTimeZone(book != null && book.timeZone() != null
                ? book.timeZone() : FinanceBook.ZONE.getID());

        BigInteger income = BigInteger.ZERO;
        BigInteger expense = BigInteger.ZERO;
        Map<String, BigInteger> categorySpend = new LinkedHashMap<>();
        BigInteger[] weekSpend = {BigInteger.ZERO, BigInteger.ZERO, BigInteger.ZERO, BigInteger.ZERO};

        Calendar cal = Calendar.getInstance(zone);
        if (monthTransactions != null) {
            for (Transaction tx : monthTransactions) {
                if (tx == null || "VOIDED".equals(tx.status)) continue;
                if (tx.type == TransactionType.TRANSFER) continue;
                BigInteger amount = BigInteger.valueOf(tx.amount);
                if (tx.type == TransactionType.INCOME) {
                    income = income.add(amount);
                } else if (tx.type == TransactionType.EXPENSE) {
                    expense = expense.add(amount);
                    String catKey = (tx.categoryId == null || tx.categoryId.trim().isEmpty())
                            ? OTHER_CATEGORY_KEY : tx.categoryId;
                    BigInteger prev = categorySpend.get(catKey);
                    categorySpend.put(catKey, prev == null ? amount : prev.add(amount));

                    cal.setTimeInMillis(tx.occurredAt);
                    int day = cal.get(Calendar.DAY_OF_MONTH);
                    int weekIdx = day <= 7 ? 0 : day <= 14 ? 1 : day <= 21 ? 2 : 3;
                    weekSpend[weekIdx] = weekSpend[weekIdx].add(amount);
                }
            }
        }

        MonthlyBudget monthly = book == null ? null : book.monthlyBudgetFor(yyyyMm);
        List<Budget> categoryBudgets = (book != null && monthly != null)
                ? book.categoryBudgets(monthly)
                : (book != null ? book.budgets(yyyyMm) : java.util.Collections.emptyList());
        boolean hasBudgetData = monthly != null || !categoryBudgets.isEmpty();
        boolean hasAnyTx = income.signum() > 0 || expense.signum() > 0;

        AnalyticsData data = new AnalyticsData();
        data.setTargetMonthYyyyMm(yyyyMm);
        data.setMonthName(monthLabel);
        data.setPartialData(partialData);
        data.setHasBudgetData(hasBudgetData);
        data.setHasData(hasAnyTx || hasBudgetData);

        // Slide 1: Overview
        BigInteger net = income.subtract(expense);
        String sign = net.signum() > 0 ? "+" : net.signum() < 0 ? "−" : "";
        data.setNetDifference(sign + money(net.abs()));
        data.setTotalIncome(money(income));
        data.setTotalExpense(money(expense));
        if (expense.signum() == 0 && income.signum() > 0) {
            data.setOverviewNote(labels.overviewZeroExpenseNote());
        } else if (net.signum() > 0) {
            data.setOverviewNote(labels.overviewSurplusNote());
        } else if (net.signum() < 0) {
            data.setOverviewNote(labels.overviewDeficitNote());
        } else {
            data.setOverviewNote(labels.overviewBalancedNote());
        }

        // Slide 2: Expense categories
        List<AnalyticsCategoryItem> items = new ArrayList<>();
        String topCatName = null;
        int topCatPercent = 0;
        if (expense.signum() > 0) {
            List<Map.Entry<String, BigInteger>> sorted = new ArrayList<>(categorySpend.entrySet());
            sorted.sort(Comparator.<Map.Entry<String, BigInteger>, BigInteger>comparing(Map.Entry::getValue).reversed()
                    .thenComparing(e -> resolveCategoryName(book, e.getKey(), labels)));
            double totalExpD = expense.doubleValue();
            for (Map.Entry<String, BigInteger> entry : sorted) {
                Category c = (book != null && !OTHER_CATEGORY_KEY.equals(entry.getKey()))
                        ? book.category(entry.getKey()) : null;
                String name = resolveCategoryName(book, entry.getKey(), labels);
                int icon = c != null ? CategoryIcons.resource(c.iconKey) : R.drawable.ic_category;
                int pct = totalExpD <= 0d ? 0 : (int) Math.round((entry.getValue().doubleValue() * 100d) / totalExpD);
                if (pct == 0 && entry.getValue().signum() > 0) pct = 1;
                items.add(new AnalyticsCategoryItem(entry.getKey(), name, pct, money(entry.getValue()), icon));
            }
            if (!items.isEmpty()) {
                topCatName = items.get(0).getName();
                topCatPercent = items.get(0).getPercentage();
            }
        }
        data.setCategoryBreakdown(items);

        // Slide 3: Weekly spending shares
        int[] shares = new int[4];
        int peakWeek = 1;
        BigInteger peakAmount = BigInteger.ZERO;
        if (expense.signum() > 0) {
            double totalExpD = expense.doubleValue();
            for (int i = 0; i < 4; i++) {
                shares[i] = (int) Math.round((weekSpend[i].doubleValue() * 100d) / totalExpD);
                if (weekSpend[i].compareTo(peakAmount) > 0) {
                    peakAmount = weekSpend[i];
                    peakWeek = i + 1;
                }
            }
        }
        data.setWeeklyShares(shares);
        data.setPeakWeekNumber(peakWeek);
        data.setPeakWeekAmount(expense.signum() > 0 ? money(peakAmount) : labels.noExpenseInMonth());
        data.setPeakWeekSharePercentage(shares[peakWeek - 1]);

        // Slide 4 & 5: Budgets + factual next action
        Budget worstBudget = null;
        long worstSpent = 0;
        int worstPercent = -1;
        for (Budget b : categoryBudgets) {
            long bSpent = resolveBudgetSpent(b, categorySpend);
            int pct = b.limit <= 0 ? 0 : (int) Math.round((bSpent * 100d) / b.limit);
            if (worstBudget == null || pct > worstPercent || (pct == worstPercent && bSpent > worstSpent)) {
                worstBudget = b;
                worstSpent = bSpent;
                worstPercent = pct;
            }
        }

        if (worstBudget != null) {
            Category c = book != null ? book.category(worstBudget.categoryId) : null;
            String catName = c != null ? c.name : labels.otherCategoryName();
            long remaining = worstBudget.limit - worstSpent;
            boolean exceeded = worstSpent > worstBudget.limit;
            boolean warning = !exceeded && worstPercent >= worstBudget.warningThresholdPercent;

            data.setBudgetCategoryName(catName);
            data.setBudgetUsedPercentage(Math.max(0, worstPercent));
            data.setBudgetExceeded(exceeded);
            data.setBudgetSpentFormatted(money(BigInteger.valueOf(worstSpent)));
            data.setBudgetRemainingFormatted(remaining < 0
                    ? labels.budgetRemainingExceeded(money(BigInteger.valueOf(-remaining)))
                    : money(BigInteger.valueOf(remaining)));
            data.setBudgetActionMonthlyId(monthly != null ? monthly.id : worstBudget.monthlyBudgetId);
            if (exceeded) {
                data.setBudgetNote(labels.budgetExceededNote(catName, worstPercent));
                data.setTipMessage(labels.tipBudgetExceeded(catName, worstPercent));
                data.setTipSuggestionAction(labels.tipActionReviewCategory(catName));
            } else if (warning) {
                data.setBudgetNote(labels.budgetWarningNote(catName, worstPercent));
                data.setTipMessage(labels.tipBudgetExceeded(catName, worstPercent));
                data.setTipSuggestionAction(labels.tipActionReviewCategory(catName));
            } else {
                data.setBudgetNote(labels.budgetHealthyNote(catName, worstPercent));
                if (topCatName != null) {
                    data.setTipMessage(labels.tipBudgetHealthy(topCatName, topCatPercent));
                    data.setTipSuggestionAction(labels.tipActionViewBudgets());
                } else {
                    data.setTipMessage(labels.tipRecordMore());
                    data.setTipSuggestionAction(labels.tipActionViewHistory());
                }
            }
        } else if (monthly != null) {
            long total = book.monthlyTotal(monthly);
            long spent = monthly.serverSpentMinor != null ? monthly.serverSpentMinor
                    : (expense.compareTo(BigInteger.valueOf(Long.MAX_VALUE)) > 0 ? Long.MAX_VALUE : expense.longValue());
            BudgetUsage usage = new BudgetUsage(spent, total, monthly.warningThresholdPercent);
            int pct = parsePercentInt(usage.percentage);
            boolean exceeded = spent > total;
            String catName = labels.budgetCategoryMonthlyFallback(monthLabel);

            data.setBudgetCategoryName(catName);
            data.setBudgetUsedPercentage(pct);
            data.setBudgetExceeded(exceeded);
            data.setBudgetSpentFormatted(money(BigInteger.valueOf(spent)));
            data.setBudgetRemainingFormatted(total - spent < 0
                    ? labels.budgetRemainingExceeded(money(BigInteger.valueOf(spent - total)))
                    : money(BigInteger.valueOf(total - spent)));
            data.setBudgetActionMonthlyId(monthly.id);
            data.setBudgetNote(exceeded
                    ? labels.budgetExceededNote(monthLabel, pct)
                    : usage.warning
                    ? labels.budgetWarningNote(monthLabel, pct)
                    : labels.budgetHealthyNote(monthLabel, pct));
            data.setTipMessage(exceeded
                    ? labels.tipBudgetExceeded(monthLabel, pct)
                    : topCatName != null
                    ? labels.tipBudgetHealthy(topCatName, topCatPercent)
                    : labels.tipRecordMore());
            data.setTipSuggestionAction(labels.tipActionViewBudgets());
        } else {
            data.setBudgetCategoryName(labels.budgetUnsetLabel());
            data.setBudgetUsedPercentage(0);
            data.setBudgetExceeded(false);
            data.setBudgetSpentFormatted(money(expense));
            data.setBudgetRemainingFormatted("—");
            data.setBudgetNote(labels.budgetUnsetNote());
            if (topCatName != null) {
                data.setTipMessage(labels.tipCreateBudget(topCatName, topCatPercent));
                data.setTipSuggestionAction(labels.tipActionCreateBudget());
            } else {
                data.setTipMessage(labels.tipRecordMore());
                data.setTipSuggestionAction(labels.tipActionViewHistory());
            }
        }

        if (partialData) {
            data.setTipMessage(labels.tipPartialData());
            data.setTipSuggestionAction(labels.tipActionViewHistory());
        }

        return data;
    }

    private static int parsePercentInt(String percentage) {
        if (percentage == null) return 0;
        try {
            long val = Long.parseLong(percentage.trim());
            return val > Integer.MAX_VALUE ? Integer.MAX_VALUE : val < 0 ? 0 : (int) val;
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static long resolveBudgetSpent(Budget budget, Map<String, BigInteger> categorySpend) {
        if (budget.serverSpentMinor != null) return budget.serverSpentMinor;
        BigInteger computed = categorySpend.get(budget.categoryId);
        if (computed == null) return 0L;
        return computed.compareTo(BigInteger.valueOf(Long.MAX_VALUE)) > 0 ? Long.MAX_VALUE : computed.longValue();
    }

    private static String resolveCategoryName(FinanceBook book, String key, Labels labels) {
        if (book != null && !OTHER_CATEGORY_KEY.equals(key)) {
            Category c = book.category(key);
            if (c != null && c.name != null && !c.name.trim().isEmpty()) {
                return c.name;
            }
        }
        return labels.otherCategoryName();
    }

    public static String money(BigInteger amount) {
        if (amount == null) return "0 đ";
        return String.format(Locale.ROOT, "%,d đ", amount).replace(',', '.');
    }
}
