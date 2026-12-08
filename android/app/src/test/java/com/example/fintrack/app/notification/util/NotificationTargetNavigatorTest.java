package com.example.fintrack.app.notification.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

public class NotificationTargetNavigatorTest {

    @Test
    public void distinguishesBudgetIdAndMonthlyBudgetId() {
        Map<String, Object> categoryTarget = new HashMap<>();
        categoryTarget.put("screen", "BUDGET_DETAIL");
        categoryTarget.put("budgetId", "cat-budget-1");
        categoryTarget.put("month", "2026-12");

        NotificationTargetNavigator.BudgetRoute route =
                NotificationTargetNavigator.resolveBudgetRoute(categoryTarget);
        assertNotNull(route);
        assertNull(route.monthlyBudgetId);
        assertEquals("cat-budget-1", route.budgetId);
        assertEquals("2026-12", route.month);

        Map<String, Object> monthlyTarget = new HashMap<>();
        monthlyTarget.put("screen", "BUDGET_DETAIL");
        monthlyTarget.put("monthlyBudgetId", "monthly-1");
        monthlyTarget.put("budgetId", "cat-budget-1");
        monthlyTarget.put("month", "2026-12");

        NotificationTargetNavigator.BudgetRoute both =
                NotificationTargetNavigator.resolveBudgetRoute(monthlyTarget);
        assertNotNull(both);
        assertEquals("monthly-1", both.monthlyBudgetId);
        assertEquals("cat-budget-1", both.budgetId);
        assertEquals("2026-12", both.month);
    }
}
