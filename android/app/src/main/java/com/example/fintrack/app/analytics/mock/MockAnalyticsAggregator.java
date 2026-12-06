package com.example.fintrack.app.analytics.mock;

import com.example.fintrack.app.analytics.remote.AnalyticsResponse;
import com.example.fintrack.app.analytics.remote.AnalyticsResponse.*;
import com.example.fintrack.app.analytics.util.AnalyticsPeriod;
import com.example.fintrack.app.finance.domain.Budget;
import com.example.fintrack.app.finance.domain.BudgetUsage;
import com.example.fintrack.app.finance.domain.Category;
import com.example.fintrack.app.finance.domain.FinanceBook;
import com.example.fintrack.app.finance.domain.MonthlyBudget;
import com.example.fintrack.app.finance.domain.Transaction;
import com.example.fintrack.app.finance.domain.TransactionType;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Comparator;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TimeZone;

public final class MockAnalyticsAggregator {

    private MockAnalyticsAggregator() { }

    public static AnalyticsResponse build(
            FinanceBook book, String optionalMonth, long snapshotAt) {

        TimeZone zone = TimeZone.getTimeZone(book.timeZone());

        Calendar snapshot = calendar(zone);
        snapshot.setTimeInMillis(snapshotAt);

        String currentMonth = monthOf(snapshot);
        String month = optionalMonth == null ? currentMonth : optionalMonth;

        FinanceBook.validateMonth(month);

        Calendar start = monthStart(month, zone);
        Calendar end = (Calendar) start.clone();
        end.add(Calendar.MONTH, 1);

        long from = start.getTimeInMillis();
        long to = Math.max(from,
                Math.min(end.getTimeInMillis(), snapshotAt));

        Totals totals = aggregate(book, from, to, zone);

        AnalyticsResponse response = new AnalyticsResponse();

        response.month = month;
        response.timeZone = zone.getID();
        response.currencyCode = "VND";
        response.snapshotAt = formatSnapshot(snapshotAt);
        response.currentMonth = month.equals(currentMonth);
        response.monthlyFlow = totals.flow;

        response.comparison = comparison(
                book, month, currentMonth, snapshot, totals.flow, zone);

        response.categories = categories(book, totals);
        response.weeks = weeks(month, start, totals);
        response.peakWeekNumber = peakWeek(response.weeks);
        response.budgets = budgets(book, month, totals);

        return response;
    }

    private static Totals aggregate(
            FinanceBook book, long from, long to, TimeZone zone) {

        Totals totals = new Totals();
        Calendar date = calendar(zone);

        for (Transaction item : book.transactions()) {

            if (!"POSTED".equals(item.status)
                    || item.voidedAt != null
                    || item.occurredAt < from
                    || item.occurredAt >= to) {
                continue;
            }

            if (item.type == TransactionType.INCOME) {
                totals.flow.incomeMinor = Math.addExact(
                        totals.flow.incomeMinor, item.amount);

            } else if (item.type == TransactionType.EXPENSE) {

                totals.flow.expenseMinor = Math.addExact(
                        totals.flow.expenseMinor, item.amount);

                totals.categoryTotals.merge(
                        item.categoryId, item.amount, Math::addExact);

                date.setTimeInMillis(item.occurredAt);

                int week = (date.get(Calendar.DAY_OF_MONTH) - 1) / 7;

                totals.weekTotals[week] = Math.addExact(
                        totals.weekTotals[week], item.amount);
            }
        }

        totals.flow.netDifferenceMinor = Math.subtractExact(
                totals.flow.incomeMinor,
                totals.flow.expenseMinor);

        return totals;
    }

    private static Comparison comparison(
            FinanceBook book,
            String month,
            String currentMonth,
            Calendar snapshot,
            MonthlyFlow flow,
            TimeZone zone) {

        if (month.compareTo(currentMonth) > 0) return null;

        String previousMonth = AnalyticsPeriod.previous(month);

        if (previousMonth == null) return null;

        Calendar start = monthStart(previousMonth, zone);
        Calendar end = (Calendar) start.clone();
        end.add(Calendar.MONTH, 1);

        if (month.equals(currentMonth)) {

            int day = snapshot.get(Calendar.DAY_OF_MONTH);
            int maxDay = start.getActualMaximum(Calendar.DAY_OF_MONTH);

            if (day <= maxDay) {

                end = (Calendar) start.clone();

                end.set(Calendar.DAY_OF_MONTH, day);
                end.set(Calendar.HOUR_OF_DAY,
                        snapshot.get(Calendar.HOUR_OF_DAY));
                end.set(Calendar.MINUTE,
                        snapshot.get(Calendar.MINUTE));
                end.set(Calendar.SECOND,
                        snapshot.get(Calendar.SECOND));
                end.set(Calendar.MILLISECOND,
                        snapshot.get(Calendar.MILLISECOND));
            }
        }

        MonthlyFlow previous = aggregate(
                book,
                start.getTimeInMillis(),
                end.getTimeInMillis(),
                zone).flow;

        Comparison result = new Comparison();

        result.previousMonth = previousMonth;
        result.previousFlow = previous;

        result.incomeChangePercent = changePercent(
                flow.incomeMinor, previous.incomeMinor);

        result.expenseChangePercent = changePercent(
                flow.expenseMinor, previous.expenseMinor);

        return result;
    }

    private static List<CategoryExpense> categories(
            FinanceBook book, Totals totals) {

        List<CategoryExpense> result = new ArrayList<>();

        for (Map.Entry<String, Long> entry
                : totals.categoryTotals.entrySet()) {

            Category category = Objects.requireNonNull(
                    book.category(entry.getKey()));

            CategoryExpense item = new CategoryExpense();

            item.categoryId = category.id;
            item.name = category.name;
            item.iconKey = category.iconKey;
            item.colorHex = category.colorHex;
            item.archived = category.archivedAt != null;
            item.amountMinor = entry.getValue();

            item.sharePercent = percent(
                    item.amountMinor, totals.flow.expenseMinor);

            result.add(item);
        }

        result.sort(
                Comparator.comparingLong(
                                (CategoryExpense item) -> item.amountMinor)
                        .reversed()
                        .thenComparing(item -> item.categoryId));

        return result;
    }

    private static List<WeekExpense> weeks(
            String month, Calendar start, Totals totals) {

        List<WeekExpense> result = new ArrayList<>();

        int days = start.getActualMaximum(Calendar.DAY_OF_MONTH);

        for (int day = 1; day <= days; day += 7) {

            int week = (day - 1) / 7;

            WeekExpense item = new WeekExpense();

            item.weekNumber = week + 1;
            item.fromDate = dateOf(month, day);
            item.toDate = dateOf(month, Math.min(day + 6, days));
            item.amountMinor = totals.weekTotals[week];

            item.sharePercent = percent(
                    item.amountMinor, totals.flow.expenseMinor);

            result.add(item);
        }

        return result;
    }

    private static Integer peakWeek(List<WeekExpense> weeks) {

        Integer result = null;
        long max = 0;

        for (WeekExpense item : weeks) {
            if (item.amountMinor > max) {
                max = item.amountMinor;
                result = item.weekNumber;
            }
        }

        return result;
    }

    private static List<BudgetItem> budgets(
            FinanceBook book, String month, Totals totals) {

        List<BudgetItem> result = new ArrayList<>();

        MonthlyBudget monthly = book.monthlyBudgetFor(month);

        if (monthly == null) return result;

        for (Budget budget : book.categoryBudgets(monthly)) {

            Category category = Objects.requireNonNull(
                    book.category(budget.categoryId));

            long spent = totals.categoryTotals.getOrDefault(
                    budget.categoryId, 0L);

            BudgetUsage usage = new BudgetUsage(
                    spent, budget.limit, budget.warningThresholdPercent);

            BudgetItem item = new BudgetItem();

            item.budgetId = budget.id;
            item.monthlyBudgetId = monthly.id;
            item.categoryId = category.id;
            item.categoryName = category.name;
            item.iconKey = category.iconKey;
            item.colorHex = category.colorHex;

            item.limitMinor = budget.limit;
            item.spentMinor = spent;
            item.remainingMinor = usage.remaining;
            item.usagePercent = percent(spent, budget.limit);
            item.warningThresholdPercent = budget.warningThresholdPercent;

            item.status = usage.exceeded
                    ? "EXCEEDED"
                    : usage.warning ? "WARNING" : "SAFE";

            result.add(item);
        }

        result.sort(
                Comparator.comparing(
                                (BudgetItem item) -> item.usagePercent)
                        .reversed()
                        .thenComparing(item -> item.budgetId));

        return result;
    }

    private static BigDecimal percent(long amount, long total) {

        if (total == 0) {
            return BigDecimal.valueOf(amount > 0 ? 100 : 0)
                    .setScale(2);
        }

        return BigDecimal.valueOf(amount)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(total),
                        2, RoundingMode.HALF_UP);
    }

    private static BigDecimal changePercent(
            long current, long previous) {

        if (previous == 0) return null;

        return BigDecimal.valueOf(current)
                .subtract(BigDecimal.valueOf(previous))
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(previous),
                        2, RoundingMode.HALF_UP);
    }

    private static Calendar calendar(TimeZone zone) {

        GregorianCalendar result =
                new GregorianCalendar(zone, Locale.ROOT);

        result.setGregorianChange(new Date(Long.MIN_VALUE));

        return result;
    }

    private static Calendar monthStart(
            String month, TimeZone zone) {

        Calendar result = calendar(zone);

        result.clear();

        result.set(
                Integer.parseInt(month.substring(0, 4)),
                Integer.parseInt(month.substring(5, 7)) - 1,
                1, 0, 0, 0);

        return result;
    }

    private static String monthOf(Calendar date) {

        return String.format(Locale.ROOT, "%04d-%02d",
                date.get(Calendar.YEAR),
                date.get(Calendar.MONTH) + 1);
    }

    private static String dateOf(String month, int day) {

        return String.format(Locale.ROOT, "%s-%02d", month, day);
    }

    private static String formatSnapshot(long snapshotAt) {

        SimpleDateFormat format = new SimpleDateFormat(
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT);

        format.setTimeZone(TimeZone.getTimeZone("UTC"));

        return format.format(new Date(snapshotAt));
    }

    private static final class Totals {

        final MonthlyFlow flow = new MonthlyFlow();

        final Map<String, Long> categoryTotals = new HashMap<>();

        final long[] weekTotals = new long[5];
    }
}