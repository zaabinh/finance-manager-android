package com.example.fintrack.app.analytics.remote;

import androidx.annotation.Nullable;
import java.math.BigDecimal;
import java.util.List;

public class AnalyticsResponse {
    public String month, timeZone, currencyCode, snapshotAt;
    public boolean currentMonth;
    public MonthlyFlow monthlyFlow;
    @Nullable
    public Comparison comparison;
    public List<CategoryExpense> categories;
    public List<WeekExpense> weeks;
    @Nullable
    public Integer peakWeekNumber;
    public List<BudgetItem> budgets;

    public static class MonthlyFlow {
        public long incomeMinor, expenseMinor, netDifferenceMinor;
    }

    public static class Comparison {
        public String previousMonth;
        public MonthlyFlow previousFlow;
        @Nullable
        public BigDecimal incomeChangePercent, expenseChangePercent;
    }

    public static class CategoryExpense {
        public String categoryId, name, iconKey, colorHex;
        public boolean archived;
        public long amountMinor;
        public BigDecimal sharePercent;
    }

    public static class WeekExpense {
        public int weekNumber;
        public String fromDate, toDate;
        public long amountMinor;
        public BigDecimal sharePercent;
    }

    public static class BudgetItem {
        public String budgetId, monthlyBudgetId, categoryId;
        public String categoryName, iconKey, colorHex, status;
        public long limitMinor, spentMinor, remainingMinor;
        public BigDecimal usagePercent;
        public int warningThresholdPercent;
    }
}