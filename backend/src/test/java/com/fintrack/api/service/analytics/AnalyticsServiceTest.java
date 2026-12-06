package com.fintrack.api.service.analytics;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.fintrack.api.dto.response.analytics.AnalyticsResponse.*;
import com.fintrack.api.dto.response.budget.BudgetResponse;
import com.fintrack.api.dto.response.category.CategoryResponse;
import com.fintrack.api.dto.response.dashboard.DashboardResponse.MonthlyFlow;
import com.fintrack.api.exception.AppException;
import com.fintrack.api.repository.AnalyticsRepository;
import com.fintrack.api.repository.BudgetRepository;
import com.fintrack.api.repository.CategoryRepository;
import com.fintrack.api.repository.DashboardRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AnalyticsServiceTest {
    private final UUID user = UUID.randomUUID();
    private final UUID food = UUID.randomUUID();
    private final UUID shopping = UUID.randomUUID();
    private final ZoneId zone = ZoneId.of("Asia/Ho_Chi_Minh");
    private final AnalyticsRepository analytics = mock(AnalyticsRepository.class);
    private final DashboardRepository dashboard = mock(DashboardRepository.class);
    private final BudgetRepository budgets = mock(BudgetRepository.class);
    private final CategoryRepository categories = mock(CategoryRepository.class);
    private final AnalyticsService service = new AnalyticsService(analytics, dashboard, budgets, categories);

    @BeforeEach void setUp() {
        when(dashboard.profile(user)).thenReturn(new DashboardRepository.Profile(
                "An", zone, Instant.parse("2026-12-05T00:00:00Z")));
        when(dashboard.flow(any(), any(), any())).thenReturn(new MonthlyFlow(0, 0, 0));
        when(categories.list(user, "ALL", null)).thenReturn(List.of(
                category(food, "Ăn uống", false), category(shopping, "Mua sắm", true)));
        when(analytics.expenseByCategory(any(), any(), any())).thenReturn(List.of());
        when(analytics.expenseByWeek(any(), any(), any(), any())).thenReturn(List.of());
        when(budgets.dashboardActive(any(), any())).thenReturn(List.of());
    }

    @Test void defaultMonthUsesUserTimezone() {
        ZoneId newYork = ZoneId.of("America/New_York");
        when(dashboard.profile(user)).thenReturn(new DashboardRepository.Profile(
                "An", newYork, Instant.parse("2026-12-01T01:00:00Z")));

        var response = service.get(user, null);

        assertThat(response.month()).isEqualTo("2026-11");
        assertThat(response.timeZone()).isEqualTo("America/New_York");
        assertThat(response.currentMonth()).isTrue();
        verify(dashboard).flow(user,
                Instant.parse("2026-11-01T04:00:00Z"),
                Instant.parse("2026-12-01T01:00:00Z"));
    }

    @Test void calculatesMonthlyFlowAndPreviousMonthAcrossYears() {
        setSnapshot("2027-02-05T00:00:00Z");
        mockFlow("2027-01", 15_000_000, 10_000_000);
        mockFlow("2026-12", 10_000_000, 8_000_000);

        var response = service.get(user, "2027-01");

        assertThat(response.month()).isEqualTo("2027-01");
        assertThat(response.monthlyFlow().incomeMinor()).isEqualTo(15_000_000);
        assertThat(response.monthlyFlow().expenseMinor()).isEqualTo(10_000_000);
        assertThat(response.monthlyFlow().netDifferenceMinor()).isEqualTo(5_000_000);
        assertThat(response.comparison().previousMonth()).isEqualTo("2026-12");
        assertThat(response.comparison().incomeChangePercent()).isEqualByComparingTo("50.00");
        assertThat(response.comparison().expenseChangePercent()).isEqualByComparingTo("25.00");
    }

    @Test void calculatesCategorySharesIncludingArchivedCategories() {
        setSnapshot("2027-01-05T00:00:00Z");

        mockFlow("2026-12", 10_000_000, 5_000_000);

        when(analytics.expenseByCategory(
                user, start("2026-12"), end("2026-12")))
                .thenReturn(List.of(
                        new AnalyticsRepository.CategoryTotal(food, 3_000_000),
                        new AnalyticsRepository.CategoryTotal(shopping, 2_000_000)));

        var response = service.get(user, "2026-12");

        assertThat(response.categories()).hasSize(2);

        assertThat(response.categories().get(0).name())
                .isEqualTo("Ăn uống");

        assertThat(response.categories().get(0).sharePercent())
                .isEqualByComparingTo("60.00");

        assertThat(response.categories().get(1).sharePercent())
                .isEqualByComparingTo("40.00");

        assertThat(response.categories().get(1).archived())
                .isTrue();
    }

    @Test void fillsMissingWeeksAndFindsEarliestPeakOnTie() {
        setSnapshot("2027-01-05T00:00:00Z");
        mockFlow("2026-12", 0, 5_000_000);
        when(analytics.expenseByWeek(user, start("2026-12"), end("2026-12"), zone))
                .thenReturn(List.of(new AnalyticsRepository.WeekTotal(1, 2_000_000),
                        new AnalyticsRepository.WeekTotal(3, 2_000_000),
                        new AnalyticsRepository.WeekTotal(5, 1_000_000)));

        var response = service.get(user, "2026-12");

        assertThat(response.weeks()).hasSize(5);
        assertThat(response.weeks()).extracting(WeekExpense::amountMinor)
                .containsExactly(2_000_000L, 0L, 2_000_000L, 0L, 1_000_000L);
        assertThat(response.weeks().get(4).fromDate()).isEqualTo(LocalDate.of(2026, 12, 29));
        assertThat(response.weeks().get(4).toDate()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(response.weeks().get(0).sharePercent()).isEqualByComparingTo("40.00");
        assertThat(response.peakWeekNumber()).isEqualTo(1);
    }

    @Test void handlesFebruaryAndLeapYear() {
        var normal = service.get(user, "2027-02");
        var leap = service.get(user, "2028-02");

        assertThat(normal.weeks()).hasSize(4);
        assertThat(leap.weeks()).hasSize(5);
        assertThat(leap.weeks().get(4).fromDate()).isEqualTo(LocalDate.of(2028, 2, 29));
        assertThat(leap.weeks().get(4).toDate()).isEqualTo(LocalDate.of(2028, 2, 29));
    }

    @Test void handlesEmptyMonthWithoutArtificialPercentages() {
        var response = service.get(user, "2026-12");

        assertThat(response.monthlyFlow().incomeMinor()).isZero();
        assertThat(response.monthlyFlow().expenseMinor()).isZero();
        assertThat(response.monthlyFlow().netDifferenceMinor()).isZero();
        assertThat(response.categories()).isEmpty();
        assertThat(response.budgets()).isEmpty();
        assertThat(response.peakWeekNumber()).isNull();
        assertThat(response.comparison().incomeChangePercent()).isNull();
        assertThat(response.comparison().expenseChangePercent()).isNull();
        assertThat(response.weeks()).allSatisfy(week -> {
            assertThat(week.amountMinor()).isZero();
            assertThat(week.sharePercent()).isEqualByComparingTo("0.00");
        });
    }

    @Test void sortsBudgetsByUsageAndPreservesOverspending() {
        setSnapshot("2027-01-05T00:00:00Z");

        mockFlow("2026-12", 0, 5_700_000);

        when(analytics.expenseByCategory(
                user, start("2026-12"), end("2026-12")))
                .thenReturn(List.of(
                        new AnalyticsRepository.CategoryTotal(food, 3_200_000),
                        new AnalyticsRepository.CategoryTotal(shopping, 2_500_000)));

        when(budgets.dashboardActive(user, YearMonth.of(2026, 12)))
                .thenReturn(List.of(
                        budget(food, 4_000_000, 3_200_000),
                        budget(shopping, 2_000_000, 2_500_000)));

        var response = service.get(user, "2026-12");

        assertThat(response.budgets()).extracting(BudgetItem::status)
                .containsExactly("EXCEEDED", "WARNING");

        assertThat(response.budgets().get(0).categoryName())
                .isEqualTo("Mua sắm");

        assertThat(response.budgets().get(0).usagePercent())
                .isEqualByComparingTo("125.00");

        assertThat(response.budgets().get(0).remainingMinor())
                .isEqualTo(-500_000);

        assertThat(response.budgets().get(1).usagePercent())
                .isEqualByComparingTo("80.00");
    }

    @Test void rejectsInvalidMonth() {
        for (String month : List.of("", "2026-13", "2026-1", "0000-01", "2026-12-05"))
            assertThatThrownBy(() -> service.get(user, month))
                    .isInstanceOfSatisfying(AppException.class,
                            error -> assertThat(error.getStatus().value()).isEqualTo(400));
    }

    @Test void comparesCurrentMonthWithSamePeriodLastMonth() {
        setSnapshot("2026-12-05T03:30:00Z");

        Instant currentEnd = Instant.parse("2026-12-05T03:30:00Z");
        Instant previousEnd = Instant.parse("2026-11-05T03:30:00Z");

        when(dashboard.flow(user, start("2026-12"), currentEnd))
                .thenReturn(new MonthlyFlow(
                        12_000_000, 4_000_000, 8_000_000));

        when(dashboard.flow(user, start("2026-11"), previousEnd))
                .thenReturn(new MonthlyFlow(
                        10_000_000, 3_000_000, 7_000_000));

        var response = service.get(user, "2026-12");

        assertThat(response.currentMonth()).isTrue();

        assertThat(response.monthlyFlow().incomeMinor())
                .isEqualTo(12_000_000);

        assertThat(response.comparison().previousMonth())
                .isEqualTo("2026-11");

        assertThat(response.comparison().previousFlow().expenseMinor())
                .isEqualTo(3_000_000);

        assertThat(response.comparison().incomeChangePercent())
                .isEqualByComparingTo("20.00");

        assertThat(response.comparison().expenseChangePercent())
                .isEqualByComparingTo("33.33");

        verify(dashboard).flow(user, start("2026-12"), currentEnd);
        verify(dashboard).flow(user, start("2026-11"), previousEnd);
    }

    @Test void capsComparisonWhenPreviousMonthIsShorter() {
        setSnapshot("2027-03-31T03:30:00Z");

        service.get(user, "2027-03");

        verify(dashboard).flow(
                user, start("2027-02"), end("2027-02"));

        verify(dashboard).flow(
                user, start("2027-03"),
                Instant.parse("2027-03-31T03:30:00Z"));
    }

    @Test void usesSameCutoffForFlowCategoriesWeeksAndBudgets() {
        Instant snapshot = Instant.parse("2026-12-05T00:00:00Z");
        Instant monthStart = start("2026-12");

        setSnapshot(snapshot.toString());

        when(dashboard.flow(user, monthStart, snapshot))
                .thenReturn(new MonthlyFlow(
                        0, 800_000, -800_000));

        when(analytics.expenseByCategory(user, monthStart, snapshot))
                .thenReturn(List.of(
                        new AnalyticsRepository.CategoryTotal(food, 800_000)));

        when(analytics.expenseByWeek(user, monthStart, snapshot, zone))
                .thenReturn(List.of(
                        new AnalyticsRepository.WeekTotal(1, 800_000)));

        when(budgets.dashboardActive(user, YearMonth.of(2026, 12)))
                .thenReturn(List.of(
                        budget(food, 1_000_000, 1_500_000)));

        var response = service.get(user, "2026-12");

        assertThat(response.monthlyFlow().expenseMinor())
                .isEqualTo(800_000);

        assertThat(response.categories().getFirst().amountMinor())
                .isEqualTo(800_000);

        assertThat(response.weeks().getFirst().amountMinor())
                .isEqualTo(800_000);

        assertThat(response.budgets().getFirst().spentMinor())
                .isEqualTo(800_000);

        assertThat(response.budgets().getFirst().remainingMinor())
                .isEqualTo(200_000);

        assertThat(response.budgets().getFirst().usagePercent())
                .isEqualByComparingTo("80.00");

        assertThat(response.budgets().getFirst().status())
                .isEqualTo("WARNING");
    }

    @Test void returnsEmptyFlowForFutureMonth() {
        var response = service.get(user, "2027-01");

        Instant futureStart = start("2027-01");

        assertThat(response.currentMonth()).isFalse();
        assertThat(response.monthlyFlow().incomeMinor()).isZero();
        assertThat(response.monthlyFlow().expenseMinor()).isZero();
        assertThat(response.comparison()).isNull();
        assertThat(response.categories()).isEmpty();
        assertThat(response.peakWeekNumber()).isNull();

        assertThat(response.weeks()).allSatisfy(week ->
                assertThat(week.amountMinor()).isZero());

        verify(dashboard).flow(user, futureStart, futureStart);

        verify(analytics).expenseByCategory(
                user, futureStart, futureStart);

        verify(analytics).expenseByWeek(
                user, futureStart, futureStart, zone);
    }

    @Test void returnsNullComparisonForEarliestSupportedMonth() {
        var response = service.get(user, "0001-01");

        assertThat(response.month()).isEqualTo("0001-01");
        assertThat(response.comparison()).isNull();

        verify(dashboard).flow(
                user, start("0001-01"), end("0001-01"));
    }

    private void mockFlow(String month, long income, long expense) {
        when(dashboard.flow(user, start(month), end(month)))
                .thenReturn(new MonthlyFlow(income, expense, income - expense));
    }

    private Instant start(String month) {
        return YearMonth.parse(month).atDay(1).atStartOfDay(zone).toInstant();
    }

    private Instant end(String month) {
        return YearMonth.parse(month).plusMonths(1).atDay(1).atStartOfDay(zone).toInstant();
    }

    private CategoryResponse category(UUID id, String name, boolean archived) {
        return new CategoryResponse(id, name, "EXPENSE", "default", "#246B43", 0,
                archived ? Instant.EPOCH : null, Instant.EPOCH, Instant.EPOCH);
    }

    private BudgetResponse budget(UUID categoryId, long limit, long spent) {
        return BudgetResponse.of(UUID.randomUUID(), UUID.randomUUID(), categoryId,
                "2026-12", limit, spent, 80, null, Instant.EPOCH, Instant.EPOCH);
    }

    private void setSnapshot(String value) {
        when(dashboard.profile(user)).thenReturn(
                new DashboardRepository.Profile(
                        "An", zone, Instant.parse(value)));
    }
}