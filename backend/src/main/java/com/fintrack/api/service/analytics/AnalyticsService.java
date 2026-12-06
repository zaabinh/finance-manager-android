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
import java.time.ZonedDateTime;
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
        YearMonth month = optionalMonth == null
                ? null : DashboardService.queryMonth(optionalMonth);

        var profile = dashboard.profile(userId);
        ZoneId zone = profile.zone();
        ZonedDateTime snapshot = profile.snapshotAt().atZone(zone);
        YearMonth currentMonth = YearMonth.from(snapshot);

        if (month == null) month = currentMonth;

        Instant start = month.atDay(1).atStartOfDay(zone).toInstant();
        Instant monthEnd = month.plusMonths(1).atDay(1)
                .atStartOfDay(zone).toInstant();

        Instant end = cutoff(start, monthEnd, profile.snapshotAt());

        MonthlyFlow flow = getFlow(userId, start, end);

        Comparison comparison = month.isAfter(currentMonth)
                ? null : compare(userId, month, snapshot, flow);

        Map<UUID, CategoryResponse> categoryMap =
                categories.list(userId, "ALL", null).stream()
                        .collect(Collectors.toMap(CategoryResponse::categoryId, item -> item));

        List<CategoryExpense> categoryExpenses =
                analytics.expenseByCategory(userId, start, end).stream()
                        .map(item -> {
                            var category = Objects.requireNonNull(
                                    categoryMap.get(item.categoryId()));

                            return new CategoryExpense(
                                    category.categoryId(), category.name(),
                                    category.iconKey(), category.colorHex(),
                                    category.archivedAt() != null,
                                    item.amountMinor(),
                                    percent(item.amountMinor(), flow.expenseMinor()));
                        }).toList();

        Map<UUID, Long> expenseByCategory = categoryExpenses.stream()
                .collect(Collectors.toMap(
                        CategoryExpense::categoryId,
                        CategoryExpense::amountMinor));

        List<WeekExpense> weeks = getWeeks(
                userId, month, zone, start, end, flow.expenseMinor());

        Integer peakWeekNumber = null;
        long peakAmount = 0;

        for (var week : weeks) {
            if (week.amountMinor() > peakAmount) {
                peakAmount = week.amountMinor();
                peakWeekNumber = week.weekNumber();
            }
        }

        List<BudgetItem> budgetItems =
                budgets.dashboardActive(userId, month).stream()
                        .map(item -> {
                            var category = Objects.requireNonNull(
                                    categoryMap.get(item.categoryId()));

                            long spent = expenseByCategory.getOrDefault(
                                    item.categoryId(), 0L);

                            long limit = item.limitMinor();
                            int threshold = item.warningThresholdPercent();

                            return new BudgetItem(
                                    item.budgetId(), item.monthlyBudgetId(),
                                    item.categoryId(), category.name(),
                                    category.iconKey(), category.colorHex(),
                                    limit, spent, Math.subtractExact(limit, spent),
                                    BudgetResponse.percent(limit, spent),
                                    threshold,
                                    BudgetResponse.status(limit, spent, threshold));
                        })
                        .sorted(Comparator.comparing(BudgetItem::usagePercent)
                                .reversed()
                                .thenComparing(BudgetItem::budgetId))
                        .toList();

        return new AnalyticsResponse(
                month.toString(), zone.getId(), "VND", profile.snapshotAt(),
                month.equals(currentMonth), flow, comparison,
                categoryExpenses, weeks, peakWeekNumber, budgetItems);
    }

    private MonthlyFlow getFlow(UUID userId, Instant start, Instant end) {
        var flow = dashboard.flow(userId, start, end);

        return new MonthlyFlow(
                flow.incomeMinor(),
                flow.expenseMinor(),
                flow.netSavingsMinor());
    }

    private Comparison compare(UUID userId, YearMonth month,
                               ZonedDateTime snapshot, MonthlyFlow flow) {
        YearMonth previousMonth = month.minusMonths(1);

        if (previousMonth.getYear() < 1) return null;

        ZoneId zone = snapshot.getZone();

        Instant start = previousMonth.atDay(1)
                .atStartOfDay(zone).toInstant();

        Instant end = month.atDay(1)
                .atStartOfDay(zone).toInstant();

        if (month.equals(YearMonth.from(snapshot))) {
            int day = snapshot.getDayOfMonth();

            if (day <= previousMonth.lengthOfMonth()) {
                end = previousMonth.atDay(day)
                        .atTime(snapshot.toLocalTime())
                        .atZone(zone)
                        .toInstant();
            }
        }

        MonthlyFlow previous = getFlow(userId, start, end);

        return new Comparison(
                previousMonth.toString(),
                previous,
                changePercent(flow.incomeMinor(), previous.incomeMinor()),
                changePercent(flow.expenseMinor(), previous.expenseMinor()));
    }

    private Instant cutoff(Instant start, Instant end, Instant snapshot) {
        if (snapshot.isBefore(start)) return start;
        if (snapshot.isBefore(end)) return snapshot;
        return end;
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