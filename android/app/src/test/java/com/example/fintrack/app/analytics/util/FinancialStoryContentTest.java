package com.example.fintrack.app.analytics.util;

import com.example.fintrack.R;
import com.example.fintrack.app.analytics.remote.AnalyticsResponse;
import com.example.fintrack.app.analytics.remote.AnalyticsResponse.*;
import com.example.fintrack.app.analytics.util.FinancialStoryContent.Chapter;
import com.example.fintrack.app.analytics.util.FinancialStoryContent.Kind;
import com.example.fintrack.app.analytics.util.FinancialStoryContent.Tone;

import org.junit.Test;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class FinancialStoryContentTest {

    @Test
    public void emptyMonthHasNoChapters() {
        AnalyticsResponse report = report(0, 0);

        assertTrue(build(report).isEmpty());
    }

    @Test
    public void incomeOnlyMonthHasBasicChapters() {
        AnalyticsResponse report = report(10_000_000, 0);

        List<Chapter> chapters = build(report);

        assertEquals(4, chapters.size());

        assertEquals(Kind.INTRO, chapters.get(0).kind);
        assertEquals(Kind.CASH_FLOW, chapters.get(1).kind);
        assertEquals(Kind.ADVICE, chapters.get(2).kind);
        assertEquals(Kind.ENDING, chapters.get(3).kind);

        assertEquals(Tone.POSITIVE, chapters.get(1).tone);
    }

    @Test
    public void selectsLargestExpenseCategory() {
        AnalyticsResponse report = report(10_000_000, 5_000_000);

        report.categories.add(
                category("Đi lại", 1_500_000, "30"));

        report.categories.add(
                category("Ăn uống", 3_500_000, "70"));

        Chapter chapter = chapter(report, Kind.CATEGORY);

        assertEquals("Ăn uống", chapter.title);
        assertEquals("70%", chapter.highlight);
        assertEquals(Tone.DISCOVERY, chapter.tone);
    }

    @Test
    public void hidesMomentBelowThreshold() {
        AnalyticsResponse report = report(10_000_000, 5_000_000);

        addMoment(report, 1_999_500, "39.99");

        assertFalse(hasChapter(report, Kind.MOMENT));
    }

    @Test
    public void showsMomentAtThreshold() {
        AnalyticsResponse report = report(10_000_000, 5_000_000);

        addMoment(report, 2_000_000, "40");

        Chapter chapter = chapter(report, Kind.MOMENT);

        assertEquals(Integer.valueOf(2), chapter.weekNumber);
        assertEquals("40%", chapter.highlight);
        assertEquals(Tone.MOMENT, chapter.tone);
    }

    @Test
    public void prioritizesExceededBudget() {
        AnalyticsResponse report = report(10_000_000, 5_000_000);

        report.budgets.add(
                budget("Ăn uống", 2_000_000, 1_000_000, "SAFE"));

        report.budgets.add(
                budget("Đi lại", 1_000_000, 800_000, "WARNING"));

        report.budgets.add(
                budget("Mua sắm", 2_000_000, 2_400_000, "EXCEEDED"));

        Chapter chapter = chapter(report, Kind.BUDGET);

        assertEquals(
                resource(R.string.story_v2_budget_exceeded, "Mua sắm"),
                chapter.title);

        assertEquals("120%", chapter.highlight);
        assertEquals(Tone.CAUTION, chapter.tone);
    }

    @Test
    public void selectsHighestUsageWithinSameBudgetStatus() {
        AnalyticsResponse report = report(10_000_000, 5_000_000);

        report.budgets.add(
                budget("Ăn uống", 1_000_000, 1_100_000, "EXCEEDED"));

        report.budgets.add(
                budget("Mua sắm", 1_000_000, 1_400_000, "EXCEEDED"));

        Chapter chapter = chapter(report, Kind.BUDGET);

        assertEquals(
                resource(R.string.story_v2_budget_exceeded, "Mua sắm"),
                chapter.title);

        assertEquals("140%", chapter.highlight);
    }

    @Test
    public void handlesMissingComparison() {
        AnalyticsResponse report = report(10_000_000, 5_000_000);

        report.comparison = null;

        Chapter chapter = chapter(report, Kind.CASH_FLOW);

        assertEquals("", chapter.note);
        assertEquals("+5.000.000 đ", chapter.highlight);
    }

    @Test
    public void describesGrowingSurplus() {
        AnalyticsResponse report = report(10_000_000, 5_000_000);

        previous(report, 8_000_000, 5_000_000);

        Chapter chapter = chapter(report, Kind.CASH_FLOW);

        assertEquals(
                resource(R.string.story_v2_flow_surplus_growing,
                        "+3.000.000 đ"),
                chapter.note);
    }

    @Test
    public void describesRecoveryFromDeficit() {
        AnalyticsResponse report = report(10_000_000, 5_000_000);

        previous(report, 4_000_000, 6_000_000);

        Chapter chapter = chapter(report, Kind.CASH_FLOW);

        assertEquals(
                resource(R.string.story_v2_flow_recovered,
                        "-2.000.000 đ"),
                chapter.note);
    }

    @Test
    public void advicePrioritizesDeficitAndExceededBudget() {
        AnalyticsResponse report = report(5_000_000, 8_000_000);

        report.budgets.add(
                budget("Mua sắm", 2_000_000, 3_000_000, "EXCEEDED"));

        addMoment(report, 4_000_000, "50");

        assertAdvice(
                report,
                Tone.CAUTION,
                R.string.story_v2_advice_deficit_budget_title,
                "Mua sắm");
    }

    @Test
    public void adviceCreatesPlanWhenDeficitHasNoBudget() {
        AnalyticsResponse report = report(5_000_000, 8_000_000);

        assertAdvice(
                report,
                Tone.CAUTION,
                R.string.story_v2_advice_deficit_plan_title);
    }

    @Test
    public void adviceHandlesDeficitWithSafeBudget() {
        AnalyticsResponse report = report(5_000_000, 8_000_000);

        addSafeBudget(report);

        assertAdvice(
                report,
                Tone.CAUTION,
                R.string.story_v2_advice_deficit_title);
    }

    @Test
    public void adviceProtectsSurplusWhenBudgetExceeded() {
        AnalyticsResponse report = report(10_000_000, 5_000_000);

        report.budgets.add(
                budget("Mua sắm", 2_000_000, 2_500_000, "EXCEEDED"));

        assertAdvice(
                report,
                Tone.WARNING,
                R.string.story_v2_advice_protect_title);
    }

    @Test
    public void adviceHandlesReachedBudgetLimit() {
        AnalyticsResponse report = report(10_000_000, 5_000_000);

        report.budgets.add(
                budget("Ăn uống", 2_000_000, 2_000_000, "EXCEEDED"));

        assertAdvice(
                report,
                Tone.WARNING,
                R.string.story_v2_advice_budget_title);
    }

    @Test
    public void adviceHandlesBudgetWarning() {
        AnalyticsResponse report = report(10_000_000, 5_000_000);

        report.budgets.add(
                budget("Ăn uống", 2_000_000, 1_600_000, "WARNING"));

        assertAdvice(
                report,
                Tone.WARNING,
                R.string.story_v2_advice_warning_title);
    }

    @Test
    public void adviceHandlesShrinkingSurplus() {
        AnalyticsResponse report = report(10_000_000, 8_000_000);

        previous(report, 12_000_000, 7_000_000);

        addSafeBudget(report);

        assertAdvice(
                report,
                Tone.WARNING,
                R.string.story_v2_advice_shrinking_title);
    }

    @Test
    public void adviceHandlesConcentratedSpending() {
        AnalyticsResponse report = report(10_000_000, 5_000_000);

        addSafeBudget(report);
        addMoment(report, 2_500_000, "50");

        assertAdvice(
                report,
                Tone.MOMENT,
                R.string.story_v2_advice_moment_title);
    }

    @Test
    public void adviceEncouragesBudgetPlanning() {
        AnalyticsResponse report = report(10_000_000, 5_000_000);

        assertAdvice(
                report,
                Tone.DISCOVERY,
                R.string.story_v2_advice_plan_title);
    }

    @Test
    public void adviceEncouragesMaintainingSurplus() {
        AnalyticsResponse report = report(10_000_000, 5_000_000);

        addSafeBudget(report);

        assertAdvice(
                report,
                Tone.POSITIVE,
                R.string.story_v2_advice_surplus_title);
    }

    @Test
    public void adviceHandlesBalancedCashFlow() {
        AnalyticsResponse report = report(5_000_000, 5_000_000);

        addSafeBudget(report);

        assertAdvice(
                report,
                Tone.NEUTRAL,
                R.string.story_v2_advice_balance_title);
    }

    private static AnalyticsResponse report(long income, long expense) {
        AnalyticsResponse report = new AnalyticsResponse();

        report.month = "2026-11";
        report.timeZone = "Asia/Ho_Chi_Minh";
        report.currencyCode = "VND";
        report.snapshotAt = "2026-12-06T09:00:00Z";
        report.currentMonth = false;

        report.monthlyFlow = flow(income, expense);
        report.categories = new ArrayList<>();
        report.weeks = new ArrayList<>();
        report.budgets = new ArrayList<>();

        return report;
    }

    private static MonthlyFlow flow(long income, long expense) {
        MonthlyFlow flow = new MonthlyFlow();

        flow.incomeMinor = income;
        flow.expenseMinor = expense;
        flow.netDifferenceMinor = income - expense;

        return flow;
    }

    private static void previous(
            AnalyticsResponse report, long income, long expense) {

        report.comparison = new Comparison();

        report.comparison.previousMonth = "2026-10";
        report.comparison.previousFlow = flow(income, expense);
    }

    private static CategoryExpense category(
            String name, long amount, String share) {

        CategoryExpense category = new CategoryExpense();

        category.categoryId = name;
        category.name = name;
        category.iconKey = "coffee";
        category.amountMinor = amount;
        category.sharePercent = new BigDecimal(share);

        return category;
    }

    private static void addMoment(
            AnalyticsResponse report, long amount, String share) {

        WeekExpense week = new WeekExpense();

        week.weekNumber = 2;
        week.fromDate = "2026-11-08";
        week.toDate = "2026-11-14";
        week.amountMinor = amount;
        week.sharePercent = new BigDecimal(share);

        report.weeks.add(week);
        report.peakWeekNumber = 2;
    }

    private static BudgetItem budget(
            String name, long limit, long spent, String status) {

        BudgetItem budget = new BudgetItem();

        budget.budgetId = name;
        budget.monthlyBudgetId = "monthly-budget";
        budget.categoryId = name;
        budget.categoryName = name;
        budget.iconKey = "coffee";

        budget.limitMinor = limit;
        budget.spentMinor = spent;
        budget.remainingMinor = limit - spent;
        budget.warningThresholdPercent = 80;
        budget.status = status;

        budget.usagePercent = BigDecimal.valueOf(spent)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(limit),
                        2, RoundingMode.HALF_UP);

        return budget;
    }

    private static void addSafeBudget(AnalyticsResponse report) {
        report.budgets.add(
                budget("Ăn uống", 2_000_000, 1_000_000, "SAFE"));
    }

    private static List<Chapter> build(AnalyticsResponse report) {
        return FinancialStoryContent.buildWithStrings(
                FinancialStoryContentTest::resource,
                report);
    }

    private static boolean hasChapter(
            AnalyticsResponse report, Kind kind) {

        for (Chapter chapter : build(report)) {
            if (chapter.kind == kind) return true;
        }

        return false;
    }

    private static Chapter chapter(
            AnalyticsResponse report, Kind kind) {

        for (Chapter chapter : build(report)) {
            if (chapter.kind == kind) return chapter;
        }

        throw new AssertionError("Missing chapter: " + kind);
    }

    private static void assertAdvice(
            AnalyticsResponse report,
            Tone tone,
            int title,
            Object... args) {

        Chapter advice = chapter(report, Kind.ADVICE);

        assertEquals(tone, advice.tone);
        assertEquals(resource(title, args), advice.title);
    }

    private static String resource(int id, Object... args) {
        return id + ":" + Arrays.toString(args);
    }
}