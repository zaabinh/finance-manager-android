package com.example.fintrack.app.analytics.util;

import android.content.Context;

import com.example.fintrack.R;
import com.example.fintrack.app.analytics.remote.AnalyticsResponse;
import com.example.fintrack.app.category.model.CategoryIcons;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

public final class FinancialStoryContent {
    private FinancialStoryContent() { }
    @FunctionalInterface
    interface StoryStrings {
        String getString(int resourceId, Object... args);
    }

    private static final BigDecimal MOMENT_THRESHOLD = BigDecimal.valueOf(40);
    private static final BigDecimal FULL_PERCENT = BigDecimal.valueOf(100);

    public enum Kind {
        INTRO, CASH_FLOW, CATEGORY, MOMENT, BUDGET, ADVICE, ENDING
    }

    public enum Tone {
        BRAND, POSITIVE, NEUTRAL, DISCOVERY, MOMENT, WARNING, CAUTION
    }

    public static final class Chapter {
        public final Kind kind;
        public final Tone tone;
        public final int icon;
        public final String title, highlight, body, note;
        public final BigDecimal percentage;
        public final Integer weekNumber;

        public Chapter(Kind kind, Tone tone, int icon,
                       String title, String highlight, String body, String note,
                       BigDecimal percentage, Integer weekNumber) {
            this.kind = kind;
            this.tone = tone;
            this.icon = icon;
            this.title = title;
            this.highlight = highlight;
            this.body = body;
            this.note = note;
            this.percentage = percentage;
            this.weekNumber = weekNumber;
        }
    }

    public static List<Chapter> build(
            Context context, AnalyticsResponse report) {

        return buildWithStrings(
                (id, args) -> args.length == 0
                        ? context.getString(id)
                        : context.getString(id, args),
                report);
    }

    static List<Chapter> buildWithStrings(
            StoryStrings context, AnalyticsResponse report) {
        List<Chapter> chapters = new ArrayList<>();

        boolean hasFlow = report.monthlyFlow.incomeMinor > 0
                || report.monthlyFlow.expenseMinor > 0;

        if (!hasFlow) return chapters;

        AnalyticsResponse.CategoryExpense top = topCategory(report);
        AnalyticsResponse.WeekExpense peak = peakWeek(report);
        AnalyticsResponse.BudgetItem budget = priorityBudget(report);

        boolean hasMoment = peak != null
                && peak.amountMinor > 0
                && peak.sharePercent != null
                && peak.sharePercent.compareTo(MOMENT_THRESHOLD) >= 0;

        chapters.add(buildIntro(context, report));
        chapters.add(buildCashFlow(context, report));

        if (top != null && top.sharePercent != null) {
            chapters.add(buildCategory(context, top));
        }

        if (hasMoment) {
            chapters.add(buildMoment(context, peak));
        }

        if (budget != null) {
            chapters.add(buildBudget(context, budget));
        }

        chapters.add(buildAdvice(context, report, budget, hasMoment));
        chapters.add(buildEnding(context));

        return chapters;
    }

    private static Chapter buildIntro(StoryStrings context, AnalyticsResponse report) {
        int month = Integer.parseInt(report.month.substring(5, 7));

        return new Chapter(
                Kind.INTRO,
                Tone.BRAND,
                R.drawable.ic_sparkles,
                context.getString(R.string.story_v2_intro_title, month),
                context.getString(R.string.story_v2_intro_highlight),
                context.getString(R.string.story_v2_intro_body),
                "",
                null,
                null
        );
    }

    private static Chapter buildCashFlow(StoryStrings context, AnalyticsResponse report) {
        long current = report.monthlyFlow.netDifferenceMinor;

        int title;
        int body;
        Tone tone;

        if (current > 0) {
            title = R.string.story_v2_flow_positive_title;
            body = R.string.story_v2_flow_positive_body;
            tone = Tone.POSITIVE;
        } else if (current < 0) {
            title = R.string.story_v2_flow_negative_title;
            body = R.string.story_v2_flow_negative_body;
            tone = Tone.CAUTION;
        } else {
            title = R.string.story_v2_flow_balanced_title;
            body = R.string.story_v2_flow_balanced_body;
            tone = Tone.NEUTRAL;
        }

        return new Chapter(
                Kind.CASH_FLOW,
                tone,
                R.drawable.ic_wallet,
                context.getString(title),
                AnalyticsFormat.signedMoney(current),
                context.getString(body),
                describeFlowChange(context, report),
                null,
                null
        );
    }

    private static String describeFlowChange(
            StoryStrings context, AnalyticsResponse report) {

        if (report.comparison == null
                || report.comparison.previousFlow == null) {
            return "";
        }

        AnalyticsResponse.MonthlyFlow previousFlow =
                report.comparison.previousFlow;

        if (previousFlow.incomeMinor == 0
                && previousFlow.expenseMinor == 0) {
            return "";
        }

        long current = report.monthlyFlow.netDifferenceMinor;
        long previous = previousFlow.netDifferenceMinor;

        int message;

        if (current == previous) {
            message = R.string.story_v2_flow_unchanged;
        } else if (previous > 0 && current < 0) {
            message = R.string.story_v2_flow_to_deficit;
        } else if (previous < 0 && current > 0) {
            message = R.string.story_v2_flow_recovered;
        } else if (current == 0) {
            message = R.string.story_v2_flow_to_balance;
        } else if (previous == 0) {
            message = current > 0
                    ? R.string.story_v2_flow_new_surplus
                    : R.string.story_v2_flow_new_deficit;
        } else if (current > 0) {
            message = current > previous
                    ? R.string.story_v2_flow_surplus_growing
                    : R.string.story_v2_flow_surplus_shrinking;
        } else {
            message = current > previous
                    ? R.string.story_v2_flow_deficit_improving
                    : R.string.story_v2_flow_deficit_worsening;
        }

        return context.getString(message,
                AnalyticsFormat.signedMoney(previous));
    }

    private static Chapter buildCategory(
            StoryStrings context, AnalyticsResponse.CategoryExpense category) {

        return new Chapter(
                Kind.CATEGORY,
                Tone.DISCOVERY,
                CategoryIcons.resource(category.iconKey),
                category.name,
                AnalyticsFormat.percent(category.sharePercent),
                context.getString(R.string.story_v2_category_body),
                "",
                category.sharePercent,
                null
        );
    }

    private static Chapter buildMoment(
            StoryStrings context, AnalyticsResponse.WeekExpense week) {

        return new Chapter(
                Kind.MOMENT,
                Tone.MOMENT,
                R.drawable.ic_calendar,
                context.getString(R.string.story_v2_moment_title,
                        week.weekNumber),
                AnalyticsFormat.percent(week.sharePercent),
                context.getString(R.string.story_v2_moment_body),
                context.getString(R.string.story_v2_moment_dates,
                        shortDate(week.fromDate), shortDate(week.toDate)),
                week.sharePercent,
                week.weekNumber
        );
    }

    private static Chapter buildBudget(
            StoryStrings context, AnalyticsResponse.BudgetItem budget) {

        BigDecimal used = budget.usagePercent;

        BigDecimal remaining = FULL_PERCENT.subtract(used)
                .max(BigDecimal.ZERO);

        BigDecimal exceeded = used.subtract(FULL_PERCENT)
                .max(BigDecimal.ZERO);

        String title;
        String note;
        Tone tone;

        if (budget.remainingMinor < 0) {
            tone = Tone.CAUTION;

            title = context.getString(
                    R.string.story_v2_budget_exceeded, budget.categoryName);

            note = exceeded.signum() > 0
                    ? context.getString(R.string.story_v2_budget_over,
                    AnalyticsFormat.percent(exceeded))
                    : context.getString(R.string.story_v2_budget_over_small);

        } else if (budget.remainingMinor == 0) {
            tone = Tone.WARNING;

            title = context.getString(
                    R.string.story_v2_budget_reached, budget.categoryName);

            note = context.getString(R.string.story_v2_budget_used_all);

        } else if ("WARNING".equals(budget.status)) {
            tone = Tone.WARNING;

            title = context.getString(
                    R.string.story_v2_budget_warning, budget.categoryName);

            note = remaining.signum() > 0
                    ? context.getString(R.string.story_v2_budget_left,
                    AnalyticsFormat.percent(remaining))
                    : context.getString(R.string.story_v2_budget_left_small);

        } else {
            tone = Tone.POSITIVE;

            title = context.getString(
                    R.string.story_v2_budget_safe, budget.categoryName);

            note = context.getString(
                    R.string.story_v2_budget_left,
                    AnalyticsFormat.percent(remaining));
        }

        return new Chapter(
                Kind.BUDGET,
                tone,
                CategoryIcons.resource(budget.iconKey),
                title,
                AnalyticsFormat.percent(used),
                context.getString(R.string.story_v2_budget_used),
                note,
                used,
                null
        );
    }

    private static Chapter buildAdvice(
            StoryStrings context, AnalyticsResponse report,
            AnalyticsResponse.BudgetItem budget, boolean hasMoment) {

        long net = report.monthlyFlow.netDifferenceMinor;

        boolean exceeded = budget != null && budget.remainingMinor < 0;
        boolean reached = budget != null && budget.remainingMinor == 0;
        boolean warning = budget != null && "WARNING".equals(budget.status);
        boolean noBudget = report.budgets.isEmpty();

        boolean shrinkingSurplus = report.comparison != null
                && report.comparison.previousFlow != null
                && net > 0
                && net < report.comparison.previousFlow.netDifferenceMinor;

        String title;
        String body;
        int icon;
        Tone tone;

        if (net < 0 && exceeded) {
            title = context.getString(
                    R.string.story_v2_advice_deficit_budget_title,
                    budget.categoryName);
            body = context.getString(
                    R.string.story_v2_advice_deficit_budget_body,
                    budget.categoryName);
            icon = CategoryIcons.resource(budget.iconKey);
            tone = Tone.CAUTION;

        } else if (net < 0 && noBudget) {
            title = context.getString(R.string.story_v2_advice_deficit_plan_title);
            body = context.getString(R.string.story_v2_advice_deficit_plan_body);
            icon = R.drawable.ic_target;
            tone = Tone.CAUTION;

        } else if (net < 0) {
            title = context.getString(R.string.story_v2_advice_deficit_title);
            body = context.getString(R.string.story_v2_advice_deficit_body);
            icon = R.drawable.ic_wallet;
            tone = Tone.CAUTION;

        } else if (net > 0 && exceeded) {
            title = context.getString(R.string.story_v2_advice_protect_title);
            body = context.getString(
                    R.string.story_v2_advice_protect_body,
                    budget.categoryName);
            icon = CategoryIcons.resource(budget.iconKey);
            tone = Tone.WARNING;

        } else if (exceeded || reached) {
            title = context.getString(R.string.story_v2_advice_budget_title);
            body = context.getString(
                    R.string.story_v2_advice_budget_body,
                    budget.categoryName);
            icon = R.drawable.ic_target;
            tone = Tone.WARNING;

        } else if (warning) {
            title = context.getString(R.string.story_v2_advice_warning_title);
            body = context.getString(
                    R.string.story_v2_advice_warning_body,
                    budget.categoryName);
            icon = R.drawable.ic_target;
            tone = Tone.WARNING;

        } else if (shrinkingSurplus) {
            title = context.getString(R.string.story_v2_advice_shrinking_title);
            body = context.getString(R.string.story_v2_advice_shrinking_body);
            icon = R.drawable.ic_wallet;
            tone = Tone.WARNING;

        } else if (hasMoment) {
            title = context.getString(R.string.story_v2_advice_moment_title);
            body = context.getString(R.string.story_v2_advice_moment_body);
            icon = R.drawable.ic_calendar;
            tone = Tone.MOMENT;

        } else if (noBudget) {
            title = context.getString(R.string.story_v2_advice_plan_title);
            body = context.getString(R.string.story_v2_advice_plan_body);
            icon = R.drawable.ic_target;
            tone = Tone.DISCOVERY;

        } else if (net > 0) {
            title = context.getString(R.string.story_v2_advice_surplus_title);
            body = context.getString(R.string.story_v2_advice_surplus_body);
            icon = R.drawable.ic_sparkles;
            tone = Tone.POSITIVE;

        } else {
            title = context.getString(R.string.story_v2_advice_balance_title);
            body = context.getString(R.string.story_v2_advice_balance_body);
            icon = R.drawable.ic_wallet;
            tone = Tone.NEUTRAL;
        }

        return new Chapter(
                Kind.ADVICE,
                tone,
                icon,
                title,
                "",
                body,
                "",
                null,
                null
        );
    }

    private static Chapter buildEnding(StoryStrings context) {
        return new Chapter(
                Kind.ENDING,
                Tone.BRAND,
                R.drawable.ic_sparkles,
                context.getString(R.string.story_v2_ending_title),
                "",
                context.getString(R.string.story_v2_ending_body),
                context.getString(R.string.financial_story_closing),
                null,
                null
        );
    }

    private static AnalyticsResponse.CategoryExpense topCategory(
            AnalyticsResponse report) {

        AnalyticsResponse.CategoryExpense result = null;

        for (AnalyticsResponse.CategoryExpense category : report.categories) {
            if (category.amountMinor <= 0) continue;

            if (result == null || category.amountMinor > result.amountMinor) {
                result = category;
            }
        }

        return result;
    }

    private static AnalyticsResponse.WeekExpense peakWeek(
            AnalyticsResponse report) {

        if (report.peakWeekNumber == null) return null;

        for (AnalyticsResponse.WeekExpense week : report.weeks) {
            if (report.peakWeekNumber.equals(week.weekNumber)) {
                return week;
            }
        }

        return null;
    }

    private static AnalyticsResponse.BudgetItem priorityBudget(
            AnalyticsResponse report) {

        AnalyticsResponse.BudgetItem result = null;

        for (AnalyticsResponse.BudgetItem budget : report.budgets) {
            if (budget.usagePercent == null
                    || budget.usagePercent.signum() < 0
                    || priority(budget.status) == 0) {
                continue;
            }

            if (result == null
                    || priority(budget.status) > priority(result.status)
                    || (priority(budget.status) == priority(result.status)
                    && budget.usagePercent.compareTo(result.usagePercent) > 0)) {
                result = budget;
            }
        }

        return result;
    }

    private static int priority(String status) {
        if ("EXCEEDED".equals(status)) return 3;
        if ("WARNING".equals(status)) return 2;
        if ("SAFE".equals(status)) return 1;

        return 0;
    }

    private static String shortDate(String date) {
        if (date == null || date.length() < 10) return "";

        return date.substring(8, 10) + "/" + date.substring(5, 7);
    }
}