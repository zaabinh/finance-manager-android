package com.fintrack.api.dto.response.analytics;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record AnalyticsResponse(String month, String timeZone, String currencyCode, Instant snapshotAt,
                                boolean currentMonth, MonthlyFlow monthlyFlow, Comparison comparison,
                                List<CategoryExpense> categories, List<WeekExpense> weeks, Integer peakWeekNumber,
                                List<BudgetItem> budgets) {
    public record MonthlyFlow(long incomeMinor, long expenseMinor, long netDifferenceMinor) {}
    public record Comparison(String previousMonth, MonthlyFlow previousFlow,
                             BigDecimal incomeChangePercent, BigDecimal expenseChangePercent) {}
    public record CategoryExpense(UUID categoryId, String name, String iconKey, String colorHex,
                                  boolean archived, long amountMinor, BigDecimal sharePercent) {}
    public record WeekExpense(int weekNumber, LocalDate fromDate, LocalDate toDate,
                              long amountMinor, BigDecimal sharePercent) {}
    public record BudgetItem(UUID budgetId, UUID monthlyBudgetId, UUID categoryId, String categoryName,
                             String iconKey, String colorHex, long limitMinor, long spentMinor, long remainingMinor,
                             BigDecimal usagePercent, int warningThresholdPercent, String status) {}
}