package com.fintrack.api.service.analytics;

import com.fintrack.api.dto.response.analytics.AnalyticsResponse;
import com.fintrack.api.dto.response.analytics.AnalyticsResponse.*;
import com.fintrack.api.dto.response.budget.BudgetResponse;
import com.fintrack.api.dto.response.category.CategoryResponse;
import com.fintrack.api.repository.AnalyticsRepository;
import com.fintrack.api.repository.BudgetRepository;
import com.fintrack.api.repository.CategoryRepository;
import com.fintrack.api.repository.DashboardRepository;
import com.fintrack.api.service.dashboard.DashboardService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Profile("!test")
public class AnalyticsService {
    private final AnalyticsRepository analytics;
    private final DashboardRepository dashboard;
    private final BudgetRepository budgets;
    private final CategoryRepository categories;

    public AnalyticsService(AnalyticsRepository analytics, DashboardRepository dashboard,
                            BudgetRepository budgets, CategoryRepository categories) {
        this.analytics = analytics;
        this.dashboard = dashboard;
        this.budgets = budgets;
        this.categories = categories;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AnalyticsResponse get(UUID userId, String optionalMonth) {
        YearMonth month = optionalMonth == null ? null : DashboardService.queryMonth(optionalMonth);
        var profile = dashboard.profile(userId);
        ZoneId zone = profile.zone();
        YearMonth currentMonth = YearMonth.from(profile.snapshotAt().atZone(zone));
        if (month == null) month = currentMonth;

        Instant start = month.atDay(1).atStartOfDay(zone).toInstant();
        Instant end = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant();

        MonthlyFlow flow = getFlow(userId, month, zone);
        Comparison comparison = compare(userId, month, zone, flow);

        Map<UUID, CategoryResponse> categoryMap = categories.list(userId, "ALL", null).stream()
                .collect(Collectors.toMap(CategoryResponse::categoryId, item -> item));

        List<CategoryExpense> categoryExpenses = analytics.expenseByCategory(userId, start, end).stream()
                .map(item -> {
                    var category = Objects.requireNonNull(categoryMap.get(item.categoryId()));
                    return new CategoryExpense(category.categoryId(), category.name(),
                            category.iconKey(), category.colorHex(), category.archivedAt() != null,
                            item.amountMinor(), percent(item.amountMinor(), flow.expenseMinor()));
                }).toList();

        List<WeekExpense> weeks = getWeeks(userId, month, zone, start, end, flow.expenseMinor());
        Integer peakWeekNumber = null;
        long peakAmount = 0;

        for (var week : weeks) {
            if (week.amountMinor() > peakAmount) {
                peakAmount = week.amountMinor();
                peakWeekNumber = week.weekNumber();
            }
        }

        List<BudgetItem> budgetItems = budgets.dashboardActive(userId, month).stream()
                .map(item -> {
                    var category = Objects.requireNonNull(categoryMap.get(item.categoryId()));
                    return new BudgetItem(item.budgetId(), item.monthlyBudgetId(), item.categoryId(),
                            category.name(), category.iconKey(), category.colorHex(),
                            item.limitMinor(), item.spentMinor(), item.remainingMinor(),
                            item.usagePercent(), item.warningThresholdPercent(), item.status());
                })
                .sorted(Comparator.comparing(BudgetItem::usagePercent).reversed()
                        .thenComparing(BudgetItem::budgetId))
                .toList();

        return new AnalyticsResponse(month.toString(), zone.getId(), "VND", profile.snapshotAt(),
                month.equals(currentMonth), flow, comparison, categoryExpenses, weeks,
                peakWeekNumber, budgetItems);
    }

    private MonthlyFlow getFlow(UUID userId, YearMonth month, ZoneId zone) {
        var flow = dashboard.flow(userId, month.atDay(1).atStartOfDay(zone).toInstant(),
                month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant());
        return new MonthlyFlow(flow.incomeMinor(), flow.expenseMinor(), flow.netSavingsMinor());
    }

    private Comparison compare(UUID userId, YearMonth month, ZoneId zone, MonthlyFlow flow) {
        YearMonth previousMonth = month.minusMonths(1);
        if (previousMonth.getYear() < 1) return null;

        MonthlyFlow previous = getFlow(userId, previousMonth, zone);
        return new Comparison(previousMonth.toString(), previous,
                changePercent(flow.incomeMinor(), previous.incomeMinor()),
                changePercent(flow.expenseMinor(), previous.expenseMinor()));
    }

    private List<WeekExpense> getWeeks(UUID userId, YearMonth month, ZoneId zone,
                                       Instant start, Instant end, long totalExpense) {
        Map<Integer, Long> totals = analytics.expenseByWeek(userId, start, end, zone).stream()
                .collect(Collectors.toMap(AnalyticsRepository.WeekTotal::weekNumber,
                        AnalyticsRepository.WeekTotal::amountMinor));

        List<WeekExpense> weeks = new ArrayList<>();
        int days = month.lengthOfMonth();

        for (int day = 1; day <= days; day += 7) {
            int week = (day - 1) / 7 + 1;
            long amount = totals.getOrDefault(week, 0L);
            weeks.add(new WeekExpense(week, month.atDay(day),
                    month.atDay(Math.min(day + 6, days)), amount, percent(amount, totalExpense)));
        }

        return List.copyOf(weeks);
    }

    private BigDecimal percent(long amount, long total) {
        return BudgetResponse.percent(total, amount);
    }

    private BigDecimal changePercent(long current, long previous) {
        if (previous == 0) return null;
        return BigDecimal.valueOf(current).subtract(BigDecimal.valueOf(previous))
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(previous), 2, RoundingMode.HALF_UP);
    }
}